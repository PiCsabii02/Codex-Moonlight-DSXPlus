package com.limelight.binding.audio;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.audiofx.AudioEffect;
import android.os.Build;
import android.os.SystemClock;

import com.limelight.LimeLog;
import com.limelight.binding.input.DualSenseBluetoothOutput;
import com.limelight.nvstream.av.audio.AudioRenderer;
import com.limelight.nvstream.jni.MoonBridge;

public class AndroidAudioRenderer implements AudioRenderer {

    private static final int TV_AUDIO_BUFFER_MS = 60;
    private static final int TV_WRITE_TIMEOUT_MS = 20;
    private static final int AUDIO_STALL_TIMEOUT_MS = 250;
    private static final int TRACK_RETRY_INTERVAL_MS = 1000;
    private static final int AUDIO_LOG_INTERVAL_MS = 10000;

    private final Context context;
    private final boolean enableAudioFx;
    private final boolean tvAudio;
    private final DualSenseBluetoothOutput dualSenseOutput;
    private volatile boolean audioHapticsEnabled;
    private volatile boolean rumbleToHapticsEnabled;
    private final double audioHapticsGain;

    private volatile AudioTrack track;
    private volatile boolean stopping;
    private int channelConfig;
    private int bytesPerPacket;
    private int channelCount;
    private int sourceSampleRate;
    private long stalledWriteSinceMs;
    private long nextTrackRetryMs;
    private long nextAudioLogMs;
    private int lastUnderrunCount;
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
        this.tvAudio = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK) ==
                Configuration.UI_MODE_TYPE_TELEVISION ||
                context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);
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
        stopping = false;
        stalledWriteSinceMs = 0;
        nextTrackRetryMs = 0;
        nextAudioLogMs = 0;
        lastUnderrunCount = 0;
        channelCount = audioConfiguration.channelCount;
        sourceSampleRate = sampleRate;
        lowPassAlpha = 1.0 - Math.exp(-2.0 * Math.PI * 1200.0 / sampleRate);
        highPassAlpha = Math.exp(-2.0 * Math.PI * 70.0 / sampleRate);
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

        bytesPerPacket = channelCount * samplesPerFrame * Short.BYTES;
        track = openPlaybackTrack(tvAudio);
        if (track == null) {
            // Couldn't create any audio track for playback
            return -2;
        }

        if (dualSenseOutput != null) {
            dualSenseOutput.setAudioHapticsEnabled(audioHapticsEnabled || rumbleToHapticsEnabled);
        }

        return 0;
    }

    private AudioTrack openPlaybackTrack(boolean buffered) {
        int smallBuffer = bytesPerPacket * 2;
        int minBuffer = AudioTrack.getMinBufferSize(sourceSampleRate, channelConfig,
                AudioFormat.ENCODING_PCM_16BIT);
        int standardBuffer = Math.max(minBuffer, smallBuffer);
        int bufferedSize = Math.max(standardBuffer,
                sourceSampleRate * TV_AUDIO_BUFFER_MS / 1000 * channelCount * Short.BYTES);
        boolean lowLatencySupported = !enableAudioFx &&
                AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC) == sourceSampleRate;

        // Prefer a standard, larger buffer on TV. If it is rejected, try the platform minimum.
        // Elsewhere, keep the existing small/large, low-latency/standard preferences.
        int[] sizes = buffered ? new int[] { bufferedSize, standardBuffer } :
                new int[] { smallBuffer, standardBuffer, smallBuffer, standardBuffer };
        for (int i = 0; i < sizes.length; i++) {
            boolean lowLatency = !buffered && i < 2;
            if (lowLatency && !lowLatencySupported) continue;
            if (buffered && i > 0 && sizes[i] == sizes[0]) break;

            int bufferSize = ((sizes[i] + bytesPerPacket - 1) / bytesPerPacket) * bytesPerPacket;
            AudioTrack candidate = null;
            try {
                candidate = createAudioTrack(channelConfig, sourceSampleRate, bufferSize, lowLatency);
                candidate.play();
                LimeLog.info("Audio track configuration: " + bufferSize + " bytes, low latency=" + lowLatency);
                return candidate;
            } catch (RuntimeException e) {
                LimeLog.warning("Unable to start AudioTrack: " + e);
                if (candidate != null) candidate.release();
            }
        }
        return null;
    }

    @Override
    public void playDecodedAudio(short[] audioData) {
        if (stopping) return;
        AudioTrack current = track;
        if (current == null) {
            recoverPlayback("audio output is unavailable");
            return;
        }

        long pendingAudioMs = MoonBridge.getPendingAudioDuration();
        if (dualSenseOutput != null) dualSenseOutput.updateHapticPlaybackBacklog(pendingAudioMs);
        // Bound the native packet backlog separately from the AudioTrack buffer.
        if (pendingAudioMs >= (tvAudio ? TV_AUDIO_BUFFER_MS : 40)) {
            logAudioIssue("Dropping stale audio, pending: " + pendingAudioMs + " ms");
            return;
        }

        boolean boundedWrite = tvAudio && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M;
        long deadlineMs = SystemClock.uptimeMillis() + TV_WRITE_TIMEOUT_MS;
        int written = 0;
        int result = 0;
        do {
            result = boundedWrite ? current.write(audioData, written, audioData.length - written,
                    AudioTrack.WRITE_NON_BLOCKING) : current.write(audioData, 0, audioData.length);
            if (result < 0) break;
            written += result;
            if (boundedWrite && result == 0 && !stopping) SystemClock.sleep(1);
        } while (boundedWrite && written < audioData.length && !stopping &&
                SystemClock.uptimeMillis() < deadlineMs);

        if (stopping) return;
        if (written > 0) {
            stalledWriteSinceMs = 0;
            if (audioHapticsEnabled || rumbleToHapticsEnabled) processAudioHaptics(audioData, written);
        }

        if (result == AudioTrack.ERROR_DEAD_OBJECT || result == AudioTrack.ERROR_INVALID_OPERATION) {
            recoverPlayback("AudioTrack write error " + result);
            return;
        } else if (result < 0) {
            logAudioIssue("AudioTrack write error " + result);
        } else if (boundedWrite && written == 0) {
            long nowMs = SystemClock.uptimeMillis();
            if (stalledWriteSinceMs == 0) stalledWriteSinceMs = nowMs;
            if (nowMs - stalledWriteSinceMs >= AUDIO_STALL_TIMEOUT_MS) {
                recoverPlayback("AudioTrack stopped accepting samples");
                return;
            }
        }

        if (tvAudio && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            int underruns = current.getUnderrunCount();
            if (underruns > lastUnderrunCount && SystemClock.uptimeMillis() >= nextAudioLogMs) {
                logAudioIssue("AudioTrack underruns: " + underruns + ", pending: " + pendingAudioMs + " ms");
                lastUnderrunCount = underruns;
            }
        }
    }

    private void logAudioIssue(String message) {
        long nowMs = SystemClock.uptimeMillis();
        if (nowMs >= nextAudioLogMs) {
            LimeLog.warning(message);
            nextAudioLogMs = nowMs + AUDIO_LOG_INTERVAL_MS;
        }
    }

    private synchronized void recoverPlayback(String reason) {
        long nowMs = SystemClock.uptimeMillis();
        if (stopping || nowMs < nextTrackRetryMs) return;

        LimeLog.warning("Recreating audio output: " + reason);
        nextTrackRetryMs = nowMs + TRACK_RETRY_INTERVAL_MS;
        AudioTrack old = track;
        track = null;
        if (old != null) {
            sendAudioEffectSession(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, old);
            old.release();
        }
        stalledWriteSinceMs = 0;
        lastUnderrunCount = 0;
        track = openPlaybackTrack(true);
        sendAudioEffectSession(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, track);
    }

    private void processAudioHaptics(short[] audioData, int writtenSamples) {
        if (sourceSampleRate <= 0 || channelCount <= 0) return;
        int frames = writtenSamples / channelCount;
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
        sendAudioEffectSession(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, track);
    }

    private void sendAudioEffectSession(String action, AudioTrack audioTrack) {
        if (enableAudioFx && audioTrack != null) {
            Intent i = new Intent(action);
            i.putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioTrack.getAudioSessionId());
            i.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.getPackageName());
            i.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_GAME);
            context.sendBroadcast(i);
        }
    }

    @Override
    public synchronized void stop() {
        if (stopping) return;
        stopping = true;
        AudioTrack current = track;
        if (current == null) return;

        // The native stream joins the audio decoder after stop() and before cleanup().
        // Pausing here wakes a decoder still blocked in AudioTrack.write().
        try {
            current.pause();
        } catch (IllegalStateException e) {
            LimeLog.warning("Unable to pause AudioTrack during shutdown: " + e);
        }
        sendAudioEffectSession(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, current);
    }

    @Override
    public void cleanup() {
        if (dualSenseOutput != null) dualSenseOutput.setAudioHapticsEnabled(false);
        AudioTrack current = track;
        track = null;
        if (current == null) return;
        try {
            current.flush();
        } finally {
            current.release();
        }
    }
}
