package com.limelight.binding.input;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import android.view.InputDevice;

import org.json.JSONObject;
import org.lsposed.hiddenapibypass.HiddenApiBypass;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.CRC32;

/** Sends DualSense Bluetooth output reports to a controller paired with this Android device. */
public final class DualSenseBluetoothOutput {
    private static final String TAG = "DualSenseBridge";
    private static final int HID_HOST_PROFILE = 4;
    private static final int BT_REPORT_SIZE = 78;
    private static final int MAX_GAMEPADS = 16;
    private static final int LEFT_TRIGGER_FLAG = 0x08;
    private static final int RIGHT_TRIGGER_FLAG = 0x04;
    private static final AtomicInteger STREAM_OUTPUTS = new AtomicInteger();

    public enum TestEffect { RUMBLE, HAPTICS_LEFT, HAPTICS_RIGHT, TRIGGER_LEFT, TRIGGER_RIGHT }
    public enum TestConnection { STREAM_ACTIVE, BLUETOOTH_UNAVAILABLE, BLUETOOTH_OFF, HID_UNAVAILABLE, WAITING, NO_CONTROLLER, READY }
    public enum TestResult { IDLE, RUNNING, SUBMITTED, REJECTED }

    private final boolean diagnosticOnly;
    private TestEffect testEffect;
    private BluetoothDevice testTarget;
    private boolean profileRequested;
    private TestResult testResult = TestResult.IDLE;
    private ScheduledFuture<?> testTimer;
    private BluetoothDevice testHdRouteTarget;
    private int testGeneration;

    private final Context context;
    private final BluetoothAdapter adapter;
    private final ScheduledExecutorService pulseTimer = Executors.newSingleThreadScheduledExecutor();
    private volatile boolean triggerRumbleAssistEnabled;
    private volatile boolean rumbleToHapticsEnabled;
    private volatile int triggerRumbleThreshold;
    private volatile int triggerRumbleStrength;
    private BluetoothProfile hidHost;
    private BluetoothDevice controller;
    private boolean lightbarInitialized;
    private volatile boolean closed;
    private int sequence;
    private int audioPacketCounter;
    private long lastHidErrorLogMs;
    private volatile boolean audioHapticsEnabled;
    private final BlockingQueue<byte[]> audioFrames = new ArrayBlockingQueue<>(8);
    private final Thread audioWriterThread;
    private volatile int hapticBufferingMode;
    private int adaptiveHapticQueueLimit = 4;
    private long lastHapticQueueAdjustmentMs;
    private byte[] nativeLeft = offBlock();
    private byte[] nativeRight = offBlock();
    private byte[] remoteLeft = offBlock();
    private byte[] remoteRight = offBlock();
    private boolean remoteOverride;
    private volatile int gameLowRumble;
    private volatile int gameHighRumble;
    private double rumbleLeftPhase;
    private double rumbleRightPhase;
    private final boolean[] mainRumbleActive = new boolean[MAX_GAMEPADS];
    private final int[] triggerPressState = new int[MAX_GAMEPADS];
    private boolean assistPulseLeft;
    private boolean assistPulseRight;
    private long lastAssistPulseMs;
    private ScheduledFuture<?> assistPulseExpiry;
    private int remotePulse;
    private ScheduledFuture<?> pulseExpiry;

    public DualSenseBluetoothOutput(Context context, boolean triggerRumbleAssistEnabled,
                                    boolean rumbleToHapticsEnabled, int triggerRumbleThreshold,
                                    int triggerRumbleStrength) {
        this(context, triggerRumbleAssistEnabled, rumbleToHapticsEnabled, triggerRumbleThreshold,
                triggerRumbleStrength, false);
    }

    public static DualSenseBluetoothOutput openDiagnostics(Context context) {
        return new DualSenseBluetoothOutput(context, false, false, 48, 30, true);
    }

    private DualSenseBluetoothOutput(Context context, boolean triggerRumbleAssistEnabled,
                                     boolean rumbleToHapticsEnabled, int triggerRumbleThreshold,
                                     int triggerRumbleStrength, boolean diagnosticOnly) {
        this.diagnosticOnly = diagnosticOnly;
        if (!diagnosticOnly) STREAM_OUTPUTS.incrementAndGet();
        this.context = context.getApplicationContext();
        this.triggerRumbleAssistEnabled = triggerRumbleAssistEnabled;
        this.rumbleToHapticsEnabled = rumbleToHapticsEnabled;
        this.triggerRumbleThreshold = clamp(triggerRumbleThreshold, 0, 255);
        this.triggerRumbleStrength = clamp(triggerRumbleStrength, 1, 100);
        this.adapter = BluetoothAdapter.getDefaultAdapter();
        audioWriterThread = new Thread(this::audioWriterLoop, "Moonlight-DualSense-HD-Haptics");
        audioWriterThread.setDaemon(true);
        if (!diagnosticOnly) audioWriterThread.start();
        try {
            HiddenApiBypass.addHiddenApiExemptions("Landroid/bluetooth/BluetoothHidHost;");
        } catch (Throwable ex) {
            Log.e(TAG, "Could not enable access to Android's Bluetooth HID host", ex);
        }

        if (adapter == null) {
            Log.e(TAG, "This Android device has no Bluetooth adapter");
            return;
        }
        try {
            profileRequested = adapter.getProfileProxy(this.context, new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    synchronized (DualSenseBluetoothOutput.this) {
                        if (closed) {
                            adapter.closeProfileProxy(profile, proxy);
                            return;
                        }
                        hidHost = proxy;
                        findControllerLocked();
                    }
                }

                @Override
                public void onServiceDisconnected(int profile) {
                    synchronized (DualSenseBluetoothOutput.this) {
                        hidHost = null;
                        controller = null;
                    }
                }
            }, HID_HOST_PROFILE);
        } catch (SecurityException ex) {
            Log.e(TAG, "Bluetooth permission is missing; allow Nearby devices for Moonlight", ex);
        } catch (Exception ex) {
            Log.e(TAG, "Could not open the Bluetooth HID host profile", ex);
        }
    }

    public static boolean isDualSenseInput(InputDevice device) {
        return device != null && device.getVendorId() == 0x054c &&
                (device.getProductId() == 0x0ce6 || device.getProductId() == 0x0df2);
    }

    public static boolean isDualSensePointer(InputDevice device) {
        if (isDualSenseInput(device)) return true;
        if (device != null) {
            String name = device.getName().toLowerCase(Locale.ROOT);
            if (name.contains("dualsense")) return true;
            if (!device.isVirtual() && !name.contains("wireless controller")) return false;
        }

        // Some TV builds expose the touchpad through a separate generic or virtual mouse node.
        for (int id : InputDevice.getDeviceIds()) {
            if (isDualSenseInput(InputDevice.getDevice(id))) return true;
        }
        return false;
    }

    public synchronized TestConnection getTestConnection() {
        if (STREAM_OUTPUTS.get() != 0) return TestConnection.STREAM_ACTIVE;
        if (adapter == null) return TestConnection.BLUETOOTH_UNAVAILABLE;
        if (closed || !hasConnectPermission()) return TestConnection.WAITING;
        try {
            if (!adapter.isEnabled()) return TestConnection.BLUETOOTH_OFF;
        } catch (SecurityException e) {
            return TestConnection.WAITING;
        }
        if (!profileRequested) return TestConnection.HID_UNAVAILABLE;
        if (hidHost == null) return TestConnection.WAITING;
        findControllerLocked();
        return controller == null ? TestConnection.NO_CONTROLLER : TestConnection.READY;
    }

    public synchronized TestResult getTestResult() {
        return testResult;
    }

    public synchronized void playTest(TestEffect effect) {
        if (!diagnosticOnly || getTestConnection() != TestConnection.READY) return;
        boolean hdHaptics = isHdTest(effect);
        stopTestLocked(hdHaptics);
        if (controller == null) {
            testResult = TestResult.REJECTED;
            return;
        }
        testTarget = controller;
        testEffect = effect;
        testResult = TestResult.RUNNING;
        int generation = testGeneration;

        if (hdHaptics) {
            audioHapticsEnabled = true;
            if (!testTarget.equals(testHdRouteTarget)) {
                if (!sendReportLocked(false)) {
                    finishTestLocked(false);
                    return;
                }
                testHdRouteTarget = testTarget;
            }
            int channel = effect == TestEffect.HAPTICS_LEFT ? 0 : 1;
            byte[] wave = new byte[64];
            for (int i = 0; i < 32; i++) {
                // One 93.75 Hz cycle per packet, on the selected actuator only.
                wave[2 * i + channel] = (byte) Math.round(32 * Math.sin(2 * Math.PI * i / 32));
            }
            // Give the controller time to switch its haptic route before the test pulse.
            byte[] silence = new byte[64];
            long signalStart = android.os.SystemClock.elapsedRealtime() + 45;
            long deadline = signalStart + 260;
            testTimer = pulseTimer.scheduleAtFixedRate(() -> {
                synchronized (DualSenseBluetoothOutput.this) {
                    if (generation != testGeneration) return;
                    long now = android.os.SystemClock.elapsedRealtime();
                    if (STREAM_OUTPUTS.get() != 0) {
                        finishTestLocked(false);
                    } else if (now >= deadline) {
                        finishTestLocked(true);
                    } else if (!sendAudioHapticsFrameLocked(now < signalStart ? silence : wave)) {
                        finishTestLocked(false);
                    }
                }
            }, 0, 10_666_667L, TimeUnit.NANOSECONDS);
            return;
        }

        if (effect == TestEffect.RUMBLE) {
            gameLowRumble = 75;
            gameHighRumble = 45;
        } else if (effect == TestEffect.TRIGGER_LEFT) {
            nativeLeft = triggerVibrationPulse();
        } else {
            nativeRight = triggerVibrationPulse();
        }
        if (!sendReportLocked(false)) {
            finishTestLocked(false);
            return;
        }
        int durationMs = effect == TestEffect.RUMBLE ? 260 : 650;
        testTimer = pulseTimer.schedule(() -> {
            synchronized (DualSenseBluetoothOutput.this) {
                if (generation == testGeneration) finishTestLocked(true);
            }
        }, durationMs, TimeUnit.MILLISECONDS);
    }

    private void finishTestLocked(boolean submitted) {
        boolean cleared = stopTestLocked(submitted && isHdTest(testEffect));
        testResult = submitted && cleared ? TestResult.SUBMITTED : TestResult.REJECTED;
    }

    private static boolean isHdTest(TestEffect effect) {
        return effect == TestEffect.HAPTICS_LEFT || effect == TestEffect.HAPTICS_RIGHT;
    }

    private boolean stopTestLocked(boolean keepHdRoute) {
        testGeneration++;
        if (testTimer != null) {
            testTimer.cancel(false);
            testTimer = null;
        }
        if (testEffect == null && (!audioHapticsEnabled || keepHdRoute)) return true;

        boolean audioCleared = !audioHapticsEnabled || sendAudioHapticsFrameLocked(new byte[64]);
        if (audioHapticsEnabled && keepHdRoute && audioCleared) {
            // Leave HD routing armed between pulses. Switching back to normal rumble
            // after every pulse can leave the next short test playing into a changing route.
            testTarget = null;
            testEffect = null;
            return true;
        }
        audioHapticsEnabled = false;
        testHdRouteTarget = null;
        gameLowRumble = gameHighRumble = 0;
        nativeLeft = offBlock();
        nativeRight = offBlock();
        boolean clearTriggers = testEffect == TestEffect.TRIGGER_LEFT || testEffect == TestEffect.TRIGGER_RIGHT;
        testEffect = null;
        boolean reportCleared = sendReportLocked(clearTriggers);
        testTarget = null;
        return reportCleared && audioCleared;
    }

    public synchronized boolean isReady() {
        findControllerLocked();
        return hidHost != null && controller != null;
    }

    public synchronized void setAdaptiveTriggers(short controllerNumber, byte eventFlags,
            byte typeLeft, byte typeRight, byte[] left, byte[] right) {
        if ((eventFlags & LEFT_TRIGGER_FLAG) != 0 && left != null && left.length >= 10) {
            nativeLeft = makeBlock(typeLeft, left);
        }
        if ((eventFlags & RIGHT_TRIGGER_FLAG) != 0 && right != null && right.length >= 10) {
            nativeRight = makeBlock(typeRight, right);
        }
        sendReportLocked();
    }

    public synchronized void setTriggerPressState(short controllerNumber, boolean leftPressed, boolean rightPressed) {
        int index = controllerNumber;
        if (index < 0 || index >= MAX_GAMEPADS) return;
        int state = (leftPressed ? 0x01 : 0) | (rightPressed ? 0x02 : 0);
        int newlyPressed = state & ~triggerPressState[index];
        triggerPressState[index] = state;
        if (Math.max(gameLowRumble, gameHighRumble) > 0 &&
                Math.max(gameLowRumble, gameHighRumble) >= triggerRumbleThreshold && newlyPressed != 0 &&
                startAssistPulseLocked(newlyPressed)) {
            sendReportLocked();
        }
    }

    public synchronized void setTriggerRumbleSettings(boolean enabled, int threshold, int strength) {
        triggerRumbleAssistEnabled = enabled;
        triggerRumbleThreshold = clamp(threshold, 0, 255);
        triggerRumbleStrength = clamp(strength, 1, 100);
        if (!enabled) {
            assistPulseLeft = false;
            assistPulseRight = false;
            if (assistPulseExpiry != null) assistPulseExpiry.cancel(false);
            sendReportLocked();
        }
    }

    public synchronized void setRumbleToHapticsEnabled(boolean enabled) {
        rumbleToHapticsEnabled = enabled;
    }

    /** 0=automatic, 1=high continuity, 2=balanced, 3=low latency. */
    public synchronized void setHapticBufferingMode(int mode) {
        hapticBufferingMode = clamp(mode, 0, 3);
        adaptiveHapticQueueLimit = 4;
        lastHapticQueueAdjustmentMs = System.currentTimeMillis();
    }

    /** Let adaptive mode follow playback backlog without adding stale haptic data. */
    public synchronized void updateHapticPlaybackBacklog(long pendingAudioMs) {
        if (hapticBufferingMode != 0) return;
        long now = System.currentTimeMillis();
        if (pendingAudioMs >= 40 && now - lastHapticQueueAdjustmentMs >= 200) {
            adaptiveHapticQueueLimit = Math.max(2, adaptiveHapticQueueLimit - 1);
            lastHapticQueueAdjustmentMs = now;
        } else if (pendingAudioMs < 20 && now - lastHapticQueueAdjustmentMs >= 3000) {
            adaptiveHapticQueueLimit = Math.min(8, adaptiveHapticQueueLimit + 1);
            lastHapticQueueAdjustmentMs = now;
        }
    }

    public synchronized void setRumble(short controllerNumber, short low, short high) {
        gameLowRumble = unsigned16ToByte(low);
        gameHighRumble = unsigned16ToByte(high);
        int rumbleIntensity = Math.max(gameLowRumble, gameHighRumble);
        boolean rumbleActive = rumbleIntensity > 0 && rumbleIntensity >= triggerRumbleThreshold;
        int index = controllerNumber;
        if (index >= 0 && index < MAX_GAMEPADS) {
            mainRumbleActive[index] = rumbleActive;
            if (rumbleActive && startAssistPulseLocked(triggerPressState[index])) sendReportLocked();
        }
        sendReportLocked();
    }

    private boolean startAssistPulseLocked(int triggerState) {
        if (!triggerRumbleAssistEnabled || triggerState == 0) return false;
        long now = System.currentTimeMillis();
        if (now - lastAssistPulseMs < 120) return false;
        assistPulseLeft = (triggerState & 0x01) != 0;
        assistPulseRight = (triggerState & 0x02) != 0;
        lastAssistPulseMs = now;
        if (assistPulseExpiry != null) assistPulseExpiry.cancel(false);
        assistPulseExpiry = pulseTimer.schedule(() -> {
            synchronized (DualSenseBluetoothOutput.this) {
                assistPulseLeft = false;
                assistPulseRight = false;
                sendReportLocked();
            }
        }, 90, TimeUnit.MILLISECONDS);
        if (!lightbarInitialized) sendLightbarSetupLocked();
        return true;
    }

    public synchronized void setAudioHapticsEnabled(boolean enabled) {
        if (audioHapticsEnabled == enabled) return;
        audioHapticsEnabled = enabled;
        audioFrames.clear();
        if (enabled) {
            // Select HD audio haptics before the first 0x32 PCM report. Setting
            // valid_flag0 rumble bits here routes the actuators away from audio mode.
            sendReportLocked();
            Log.i(TAG, "Enabled DualSense Bluetooth audio-haptics mode");
        }
        if (!enabled) {
            sendAudioHapticsFrameLocked(new byte[64]);
            Log.i(TAG, "Disabled DualSense Bluetooth audio-haptics mode");
        }
    }

    /** Enqueue one interleaved stereo PCM frame: 32 signed 8-bit samples per side at 3 kHz. */
    public void sendAudioHapticsFrame(byte[] frame) {
        if (!audioHapticsEnabled || closed || frame == null || frame.length != 64) return;
        byte[] copy = Arrays.copyOf(frame, frame.length);
        int queueLimit;
        switch (hapticBufferingMode) {
            case 1: queueLimit = 8; break;
            case 2: queueLimit = 4; break;
            case 3: queueLimit = 2; break;
            default: queueLimit = adaptiveHapticQueueLimit;
        }
        while (audioFrames.size() >= queueLimit) {
            audioFrames.poll(); // Prefer recent effects when output falls behind.
        }
        audioFrames.offer(copy);
    }

    /** Mix the game's ordinary low/high-frequency rumble into the HD haptic PCM frame. */
    public synchronized void mixRumbleToHaptics(byte[] frame) {
        if (!rumbleToHapticsEnabled || frame == null || frame.length != 64) return;
        int leftAmplitude = (int) Math.round(gameLowRumble * 0.30);
        int rightAmplitude = (int) Math.round(gameHighRumble * 0.30);
        if (leftAmplitude == 0 && rightAmplitude == 0) return;
        double leftStep = 2.0 * Math.PI * 160.0 / 3000.0;
        double rightStep = 2.0 * Math.PI * 230.0 / 3000.0;
        for (int i = 0; i < 32; i++) {
            int left = frame[i * 2] + (int) Math.round(Math.sin(rumbleLeftPhase) * leftAmplitude);
            int right = frame[i * 2 + 1] + (int) Math.round(Math.sin(rumbleRightPhase) * rightAmplitude);
            frame[i * 2] = (byte) Math.max(-127, Math.min(127, left));
            frame[i * 2 + 1] = (byte) Math.max(-127, Math.min(127, right));
            rumbleLeftPhase += leftStep;
            rumbleRightPhase += rightStep;
            if (rumbleLeftPhase >= 2.0 * Math.PI) rumbleLeftPhase -= 2.0 * Math.PI;
            if (rumbleRightPhase >= 2.0 * Math.PI) rumbleRightPhase -= 2.0 * Math.PI;
        }
    }

    public synchronized void setRemoteState(JSONObject state) {
        boolean stop = state.optBoolean("stop", false);
        remoteOverride = !stop;
        if (stop) {
            remoteLeft = offBlock();
            remoteRight = offBlock();
            remotePulse = 0;
            if (pulseExpiry != null) pulseExpiry.cancel(false);
            sendReportLocked();
            return;
        }

        remoteLeft = fromRemoteTrigger(state.optJSONObject("left"));
        remoteRight = fromRemoteTrigger(state.optJSONObject("right"));

        JSONObject haptics = state.optJSONObject("haptics");
        if (haptics != null && haptics.optBoolean("active", false)) {
            remotePulse = clamp(haptics.optInt("intensity", 0), 0, 255);
            int durationMs = clamp(haptics.optInt("durationMs", 0), 1, 5000);
            if (pulseExpiry != null) pulseExpiry.cancel(false);
            pulseExpiry = pulseTimer.schedule(() -> {
                synchronized (DualSenseBluetoothOutput.this) {
                    remotePulse = 0;
                    sendReportLocked();
                }
            }, durationMs, TimeUnit.MILLISECONDS);
        }
        sendReportLocked();
    }

    public synchronized void clearRemoteState() {
        remoteOverride = false;
        remoteLeft = offBlock();
        remoteRight = offBlock();
        remotePulse = 0;
        if (pulseExpiry != null) pulseExpiry.cancel(false);
        sendReportLocked();
    }

    public synchronized void shutdown() {
        if (closed) return;
        if (diagnosticOnly) {
            stopTestLocked(false);
        } else {
            if (assistPulseExpiry != null) assistPulseExpiry.cancel(false);
            clearRemoteState();
            gameLowRumble = 0;
            gameHighRumble = 0;
            nativeLeft = offBlock();
            nativeRight = offBlock();
            sendReportLocked();
        }
        closed = true;
        if (!diagnosticOnly) STREAM_OUTPUTS.decrementAndGet();
        audioFrames.clear();
        audioWriterThread.interrupt();
        pulseTimer.shutdownNow();
        if (hidHost != null && adapter != null) {
            try { adapter.closeProfileProxy(HID_HOST_PROFILE, hidHost); } catch (Exception ignored) { }
        }
        hidHost = null;
        controller = null;
    }

    private void findControllerLocked() {
        if (closed || hidHost == null || !hasConnectPermission()) return;
        try {
            List<BluetoothDevice> devices = hidHost.getConnectedDevices();
            if (devices == null) return;
            if (diagnosticOnly) {
                controller = testTarget == null ? findTestController(devices)
                        : devices.contains(testTarget) ? testTarget : null;
                return;
            }
            for (BluetoothDevice device : devices) {
                String name = device.getName();
                if (name != null && (name.toLowerCase(Locale.ROOT).contains("dualsense") ||
                        name.toLowerCase(Locale.ROOT).contains("wireless controller"))) {
                    if (controller == null || !controller.equals(device)) {
                        controller = device;
                        Log.i(TAG, "Using paired DualSense " + name + " (" + device.getAddress() + ")");
                    }
                    return;
                }
            }
            controller = null;
        } catch (SecurityException ex) {
            Log.e(TAG, "Android denied access to paired Bluetooth controllers", ex);
        } catch (Exception ex) {
            Log.e(TAG, "Could not enumerate connected HID controllers", ex);
        }
    }

    private static BluetoothDevice findTestController(List<BluetoothDevice> devices) {
        BluetoothDevice match = null;
        for (BluetoothDevice device : devices) {
            String name = device.getName();
            if (name != null && name.toLowerCase(Locale.ROOT).contains("dualsense")) {
                if (match != null) return null; // An explicit choice is needed if two pads are connected.
                match = device;
            }
        }
        if (match != null || devices.size() != 1) return match;

        // Some firmware calls a DualSense "Wireless Controller", also a DS4 name.
        // Match a generic name only if Android reports a Sony DualSense product ID.
        BluetoothDevice only = devices.get(0);
        String name = only.getName();
        if (name != null && name.equalsIgnoreCase("Wireless Controller")) {
            for (int id : InputDevice.getDeviceIds()) {
                InputDevice input = InputDevice.getDevice(id);
                if (isDualSenseInput(input) && name.equalsIgnoreCase(input.getName())) {
                    return only;
                }
            }
        }
        return null;
    }

    private boolean hasConnectPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private void sendReportLocked() {
        sendReportLocked(false);
    }

    private boolean sendReportLocked(boolean clearTestTriggers) {
        findControllerLocked();
        if (hidHost == null || controller == null || closed) return false;
        if (!lightbarInitialized) sendLightbarSetupLocked();
        byte[] report = new byte[BT_REPORT_SIZE];
        report[0] = 0x31;
        report[1] = (byte) ((sequence++ & 0x0f) << 4);
        report[2] = 0x10;
        byte[] left = remoteOverride ? remoteLeft : nativeLeft;
        byte[] right = remoteOverride ? remoteRight : nativeRight;
        boolean leftTriggerEffect = clearTestTriggers || assistPulseLeft || left[0] != 0x05;
        boolean rightTriggerEffect = clearTestTriggers || assistPulseRight || right[0] != 0x05;
        if (audioHapticsEnabled) {
            // valid_flag1: power-save control, lightbar low-pass, haptics low-pass.
            // Leave valid_flag0 at zero: compatible rumble takes the actuators out
            // of Bluetooth audio-haptics mode.
            report[3] = (byte) ((rightTriggerEffect ? 0x04 : 0) | (leftTriggerEffect ? 0x08 : 0));
            report[4] = 0x62;
        }
        else {
            report[3] = (byte) (0x03 | (rightTriggerEffect ? 0x04 : 0) |
                    (leftTriggerEffect ? 0x08 : 0));
            report[5] = (byte) Math.max(gameHighRumble, remotePulse);
            report[6] = (byte) Math.max(gameLowRumble, remotePulse);
        }
        // Take control from the controller's default blue connection animation and
        // player indicator. Keep a steady warm light until game-driven LED effects exist.
        report[4] = (byte) (report[4] | 0x14); // lightbar + player-indicator control
        report[46] = 0x02;                    // lightbar brightness
        report[47] = 0;                       // player indicator LEDs off
        report[48] = 0x60;                    // warm amber RGB
        report[49] = 0x24;
        report[50] = 0x00;

        if (assistPulseRight) right = triggerVibrationPulse();
        if (assistPulseLeft) left = triggerVibrationPulse();
        System.arraycopy(right, 0, report, 13, 11); // Bluetooth report 0x31 trigger offsets
        System.arraycopy(left, 0, report, 24, 11);

        CRC32 crc = new CRC32();
        crc.update(0xa2);
        crc.update(report, 0, BT_REPORT_SIZE - 4);
        long value = crc.getValue();
        report[74] = (byte) value;
        report[75] = (byte) (value >>> 8);
        report[76] = (byte) (value >>> 16);
        report[77] = (byte) (value >>> 24);

        return sendHidReportLocked(report, "DualSense Bluetooth output report was rejected");
    }

    private void sendLightbarSetupLocked() {
        if (hidHost == null || controller == null || closed) return;
        byte[] report = new byte[BT_REPORT_SIZE];
        report[0] = 0x31;
        report[1] = (byte) ((sequence++ & 0x0f) << 4);
        report[2] = 0x10;
        report[42] = 0x02; // enable lightbar setup control
        report[45] = 0x02; // stop the startup fade animation
        CRC32 crc = new CRC32();
        crc.update(0xa2);
        crc.update(report, 0, BT_REPORT_SIZE - 4);
        long value = crc.getValue();
        report[74] = (byte) value;
        report[75] = (byte) (value >>> 8);
        report[76] = (byte) (value >>> 16);
        report[77] = (byte) (value >>> 24);
        sendHidReportLocked(report, "DualSense Bluetooth lightbar setup report was rejected");
        lightbarInitialized = true;
    }

    private byte[] triggerVibrationPulse() {
        byte[] block = new byte[11];
        block[0] = 0x26;
        block[1] = 30; // stronger, more perceptible vibration frequency
        block[2] = (byte) clamp((int) Math.round(63.0 * triggerRumbleStrength / 100.0), 1, 63);
        block[3] = 0;  // start vibrating from the first trigger position
        return block;
    }

    private void audioWriterLoop() {
        while (!closed) {
            try {
                byte[] frame = audioFrames.take();
                synchronized (this) {
                    if (!closed && audioHapticsEnabled) sendAudioHapticsFrameLocked(frame);
                }
            } catch (InterruptedException ex) {
                if (closed) return;
            }
        }
    }

    private boolean sendAudioHapticsFrameLocked(byte[] samples) {
        findControllerLocked();
        if (hidHost == null || controller == null || closed) return false;
        byte[] report = new byte[142];
        report[0] = 0x32;
        report[1] = (byte) ((sequence++ & 0x0f) << 4);
        report[2] = (byte) 0x91; // audio-control block
        report[3] = 0x07;        // audio-control block length
        report[4] = (byte) 0xfe; // microphone closed
        report[9] = (byte) 0xff; // controller queue-depth marker
        report[10] = (byte) audioPacketCounter++;
        report[11] = (byte) 0x92; // haptics PCM block
        report[12] = 64;
        System.arraycopy(samples, 0, report, 13, 64);
        CRC32 crc = new CRC32();
        crc.update(0xa2);
        crc.update(report, 0, report.length - 4);
        long value = crc.getValue();
        report[138] = (byte) value;
        report[139] = (byte) (value >>> 8);
        report[140] = (byte) (value >>> 16);
        report[141] = (byte) (value >>> 24);
        return sendHidReportLocked(report, "DualSense Bluetooth HD haptics report was rejected");
    }

    private boolean sendHidReportLocked(byte[] report, String errorMessage) {
        try {
            // BluetoothHidHost.sendData(BluetoothDevice, String) is a hidden Android API.
            Object result = HiddenApiBypass.invoke(hidHost.getClass(), hidHost, "sendData", controller, toHex(report));
            return !Boolean.FALSE.equals(result);
        } catch (Throwable ex) {
            long now = System.currentTimeMillis();
            if (now - lastHidErrorLogMs >= 5000) {
                lastHidErrorLogMs = now;
                Log.e(TAG, errorMessage, ex);
            }
            return false;
        }
    }

    private static byte[] fromRemoteTrigger(JSONObject trigger) {
        if (trigger == null) return offBlock();
        int mode = trigger.optInt("mode", 20);
        int amplitude = clamp(trigger.optInt("amplitude", 0), 0, 8);
        int frequency = clamp(trigger.optInt("frequency", 20), 1, 255);
        int start = clamp(trigger.optInt("start", 1), 0, 9);
        int end = clamp(trigger.optInt("end", start + 1), start + 1, 9);
        byte[] block = new byte[11];
        switch (mode) {
            case 21: // DSX feedback -> DualSense continuous resistance
                block[0] = 0x21;
                block[1] = (byte) (start * 28);
                block[2] = (byte) (amplitude * 31);
                break;
            case 22: // DSX weapon -> DualSense weapon trigger
                block[0] = 0x25;
                block[1] = (byte) (start * 28);
                block[2] = (byte) (end * 28);
                block[3] = (byte) (amplitude * 31);
                break;
            case 23: // DSX vibration -> DualSense trigger vibration
                if (amplitude == 0) return offBlock();
                block[0] = 0x26;
                block[1] = (byte) frequency;
                block[2] = (byte) Math.min(63, amplitude * 8);
                block[3] = (byte) start;
                break;
            case 24: // Approximate slope resistance with a weapon section
                block[0] = 0x25;
                block[1] = (byte) (start * 28);
                block[2] = (byte) (end * 28);
                block[3] = (byte) (amplitude * 31);
                break;
            case 25: // Ten-position DSX feedback -> constant 10-zone feedback
                block[0] = 0x21;
                block[1] = (byte) 0xff;
                block[2] = 0x03;
                packZoneStrength(block, amplitude);
                break;
            case 26: // Ten-position DSX vibration -> constant trigger vibration
                if (amplitude == 0) return offBlock();
                block[0] = 0x26;
                block[1] = (byte) frequency;
                block[2] = (byte) Math.min(63, amplitude * 8);
                block[3] = (byte) start;
                break;
            default:
                return offBlock();
        }
        return block;
    }

    private static void packZoneStrength(byte[] block, int amplitude) {
        int force = clamp(amplitude - 1, 0, 7);
        int packed = 0;
        for (int zone = 0; zone < 10; zone++) packed |= force << (zone * 3);
        for (int i = 0; i < 4; i++) block[3 + i] = (byte) (packed >>> (8 * i));
    }

    private static byte[] makeBlock(byte type, byte[] parameters) {
        byte[] block = new byte[11];
        block[0] = type;
        System.arraycopy(parameters, 0, block, 1, Math.min(10, parameters.length));
        return block;
    }

    private static byte[] offBlock() {
        byte[] block = new byte[11];
        block[0] = 0x05;
        return block;
    }

    private static int unsigned16ToByte(short value) {
        return (value & 0xffff) >>> 8;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String toHex(byte[] data) {
        char[] chars = new char[data.length * 2];
        final char[] alphabet = "0123456789ABCDEF".toCharArray();
        for (int i = 0; i < data.length; i++) {
            int value = data[i] & 0xff;
            chars[i * 2] = alphabet[value >>> 4];
            chars[i * 2 + 1] = alphabet[value & 0x0f];
        }
        return new String(chars);
    }
}
