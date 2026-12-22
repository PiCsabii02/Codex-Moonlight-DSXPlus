package com.limelight.binding.audio;

import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.audiofx.AudioEffect;
import android.os.Build;

import com.limelight.LimeLog;
import com.limelight.binding.input.DualSenseBluetoothOutput;
import com.limelight.nvstream.av.audio.AudioRenderer;
import com.limelight.nvstream.jni.MoonBridge;

public class AndroidAudioRenderer implements AudioRenderer {

    private final Context context;
    private final boolean enableAudioFx;
    private final DualSenseBluetoothOutput dualSenseOutput;
    private volatile boolean audioHapticsEnabled;
    private volatile boolean rumbleToHapticsEnabled;
    private final double audioHapticsGain;

    private AudioTrack track;
    private int channelCount;
    private int sourceSampleRate;
    private double resamplePhase;
    private double lowPassLeft, lowPassRight, highPassLeft, highPassRight, previousLowPassLeft, previousLowPassRight;
    private double lowPassAlpha, highPassAlpha;
    private final byte[] hapticsFrame = new byte[64];
    private int hapticsFramePosition;

    public AndroidAudioRenderer(Context context, boolean enableAudioFx) {
        this(context, enableAudioFx, null, false, 0, false);
    }

    public AndroidAudioRenderer(Context context, boolean enableAudioFx, DualSenseBluetoothOutput dualSenseOutput,
                                boolean audioHapticsEnabled, int audioHapticsGainPercent,
                                boolean rumbleToHapticsEnabled) {
        this.context = context;
        this.enableAudioFx = enableAudioFx;
        this.dualSenseOutput = dualSenseOutput;
        this.audioHapticsEnabled = audioHapticsEnabled && dualSenseOutput != null;
        this.rumbleToHapticsEnabled = rumbleToHapticsEnabled && dualSenseOutput != null;
        this.audioHapticsGain = Math.max(0, Math.min(100, audioHapticsGainPercent)) / 100.0;
    }

    public void setHapticModesEnabled(boolean audioEnabled, boolean rumbleEnabled) {
        audioHapticsEnabled = audioEnabled && dualSenseOutput != null;
        rumbleToHapticsEnabled = rumbleEnabled && dualSenseOutput != null;
        if (dualSenseOutput != null) {
            dualSenseOutput.setRumbleToHapticsEnabled(rumbleToHapticsEnabled);
            dualSenseOutput.setAudioHapticsEnabled(audioHapticsEnabled || rumbleToHapticsEnabled);
        }
    }

    public void setHapticBufferingMode(int mode) {
        if (dualSenseOutput != null) dualSenseOutput.setHapticBufferingMode(mode);
    }

    private AudioTrack createAudioTrack(int channelConfig, int sampleRate, int bufferSize, boolean lowLatency) {
        AudioAttributes.Builder attributesBuilder = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME);
        AudioFormat format = new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(channelConfig)
                .build();

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            // Use FLAG_LOW_LATENCY on L through N
            if (lowLatency) {
                attributesBuilder.setFlags(AudioAttributes.FLAG_LOW_LATENCY);
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioTrack.Builder trackBuilder = new AudioTrack.Builder()
                    .setAudioFormat(format)
                    .setAudioAttributes(attributesBuilder.build())
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(bufferSize);

            // Use PERFORMANCE_MODE_LOW_LATENCY on O and later
            if (lowLatency) {
                trackBuilder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY);
            }

            return trackBuilder.build();
        }
        else {
            return new AudioTrack(attributesBuilder.build(),
                    format,
                    bufferSize,
                    AudioTrack.MODE_STREAM,
                    AudioManager.AUDIO_SESSION_ID_GENERATE);
        }
    }

    @Override
    public int setup(MoonBridge.AudioConfiguration audioConfiguration, int sampleRate, int samplesPerFrame) {
        channelCount = audioConfiguration.channelCount;
        sourceSampleRate = sampleRate;
        lowPassAlpha = 1.0 - Math.exp(-2.0 * Math.PI * 1200.0 / sampleRate);
        highPassAlpha = Math.exp(-2.0 * Math.PI * 70.0 / sampleRate);
        int channelConfig;
        int bytesPerFrame;

        switch (audioConfiguration.channelCount)
        {
            case 2:
                channelConfig = AudioFormat.CHANNEL_OUT_STEREO;
                break;
            case 4:
                channelConfig = AudioFormat.CHANNEL_OUT_QUAD;
                break;
            case 6:
                channelConfig = AudioFormat.CHANNEL_OUT_5POINT1;
                break;
            case 8:
                // AudioFormat.CHANNEL_OUT_7POINT1_SURROUND isn't available until Android 6.0,
                // yet the CHANNEL_OUT_SIDE_LEFT and CHANNEL_OUT_SIDE_RIGHT constants were added
                // in 5.0, so just hardcode the constant so we can work on Lollipop.
                channelConfig = 0x000018fc; // AudioFormat.CHANNEL_OUT_7POINT1_SURROUND
                break;
            default:
                LimeLog.severe("Decoder returned unhandled channel count");
                return -1;
        }

        LimeLog.info("Audio channel config: "+String.format("0x%X", channelConfig));

        bytesPerFrame = audioConfiguration.channelCount * samplesPerFrame * 2;

        // We're not supposed to request less than the minimum
        // buffer size for our buffer, but it appears that we can
        // do this on many devices and it lowers audio latency.
        // We'll try the small buffer size first and if it fails,
        // use the recommended larger buffer size.

        for (int i = 0; i < 4; i++) {
            boolean lowLatency;
            int bufferSize;

            // We will try:
            // 1) Small buffer, low latency mode
            // 2) Large buffer, low latency mode
            // 3) Small buffer, standard mode
            // 4) Large buffer, standard mode

            switch (i) {
                case 0:
                case 1:
                    lowLatency = true;
                    break;
                case 2:
                case 3:
                    lowLatency = false;
                    break;
                default:
                    // Unreachable
                    throw new IllegalStateException();
            }

            switch (i) {
                case 0:
                case 2:
                    bufferSize = bytesPerFrame * 2;
                    break;

                case 1:
                case 3:
                    // Try the larger buffer size
                    bufferSize = Math.max(AudioTrack.getMinBufferSize(sampleRate,
                            channelConfig,
                            AudioFormat.ENCODING_PCM_16BIT),
                            bytesPerFrame * 2);

                    // Round to next frame
                    bufferSize = (((bufferSize + (bytesPerFrame - 1)) / bytesPerFrame) * bytesPerFrame);
                    break;
                default:
                    // Unreachable
                    throw new IllegalStateException();
            }

            // Skip low latency options if hardware sample rate doesn't match the content
            if (AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC) != sampleRate && lowLatency) {
                continue;
            }

            // Skip low latency options when using audio effects, since low latency mode
            // precludes the use of the audio effect pipeline (as of Android 13).
            if (enableAudioFx && lowLatency) {
                continue;
            }

            try {
                track = createAudioTrack(channelConfig, sampleRate, bufferSize, lowLatency);
                track.play();

                // Successfully created working AudioTrack. We're done here.
                LimeLog.info("Audio track configuration: "+bufferSize+" "+lowLatency);
                break;
            } catch (Exception e) {
                // Try to release the AudioTrack if we got far enough
                e.printStackTrace();
                try {
                    if (track != null) {
                        track.release();
                        track = null;
                    }
                } catch (Exception ignored) {}
            }
        }

        if (track == null) {
            // Couldn't create any audio track for playback
            return -2;
        }

        if (dualSenseOutput != null) {
            dualSenseOutput.setAudioHapticsEnabled(audioHapticsEnabled || rumbleToHapticsEnabled);
        }

        return 0;
    }

    @Override
    public void playDecodedAudio(short[] audioData) {
        long pendingAudioMs = MoonBridge.getPendingAudioDuration();
        if (dualSenseOutput != null) dualSenseOutput.updateHapticPlaybackBacklog(pendingAudioMs);
        // Only queue up to 40 ms of pending audio data in addition to what AudioTrack is buffering for us.
        if (pendingAudioMs < 40) {
            // Keep the haptic timeline aligned with audio that will actually be played. We drop this
            // decoded audio chunk below when the playback queue is backed up, so discard its haptics too.
            if (audioHapticsEnabled || rumbleToHapticsEnabled) processAudioHaptics(audioData);
            // This will block until the write is completed. That can cause a backlog
            // of pending audio data, so we do the above check to be able to bound
            // latency at 40 ms in that situation.
            track.write(audioData, 0, audioData.length);
        }
        else {
            LimeLog.info("Too much pending audio data: " + MoonBridge.getPendingAudioDuration() +" ms");
        }
    }

    private void processAudioHaptics(short[] audioData) {
        if (sourceSampleRate <= 0 || channelCount <= 0) return;
        int frames = audioData.length / channelCount;
        double outputStep = 3000.0 / sourceSampleRate;
        for (int i = 0; i < frames; i++) {
            double left = audioHapticsEnabled ? audioData[i * channelCount] / 32768.0 : 0.0;
            double right = audioHapticsEnabled && channelCount > 1 ?
                    audioData[i * channelCount + 1] / 32768.0 : left;

            lowPassLeft += lowPassAlpha * (left - lowPassLeft);
            lowPassRight += lowPassAlpha * (right - lowPassRight);
            highPassLeft = highPassAlpha * (highPassLeft + lowPassLeft - previousLowPassLeft);
            highPassRight = highPassAlpha * (highPassRight + lowPassRight - previousLowPassRight);
            previousLowPassLeft = lowPassLeft;
            previousLowPassRight = lowPassRight;

            resamplePhase += outputStep;
            while (resamplePhase >= 1.0) {
                hapticsFrame[hapticsFramePosition++] = toHapticSample(audioHapticsEnabled ?
                        highPassLeft * audioHapticsGain : 0.0);
                hapticsFrame[hapticsFramePosition++] = toHapticSample(audioHapticsEnabled ?
                        highPassRight * audioHapticsGain : 0.0);
                resamplePhase -= 1.0;
                if (hapticsFramePosition == hapticsFrame.length) {
                    if (rumbleToHapticsEnabled) dualSenseOutput.mixRumbleToHaptics(hapticsFrame);
                    dualSenseOutput.sendAudioHapticsFrame(hapticsFrame);
                    hapticsFramePosition = 0;
                }
            }
        }
    }

    private static byte toHapticSample(double sample) {
        int value = (int) Math.round(sample * 127.0);
        return (byte) Math.max(-127, Math.min(127, value));
    }

    @Override
    public void start() {
        if (enableAudioFx) {
            // Open an audio effect control session to allow equalizers to apply audio effects
            Intent i = new Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
            i.putExtra(AudioEffect.EXTRA_AUDIO_SESSION, track.getAudioSessionId());
            i.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.getPackageName());
            i.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_GAME);
            context.sendBroadcast(i);
        }
    }

    @Override
    public void stop() {
        if (enableAudioFx) {
            // Close our audio effect control session when we're stopping
            Intent i = new Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
            i.putExtra(AudioEffect.EXTRA_AUDIO_SESSION, track.getAudioSessionId());
            i.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.getPackageName());
            context.sendBroadcast(i);
        }
    }

    @Override
    public void cleanup() {
        if (dualSenseOutput != null) dualSenseOutput.setAudioHapticsEnabled(false);
        // Immediately drop all pending data
        track.pause();
        track.flush();

        track.release();
    }
}
