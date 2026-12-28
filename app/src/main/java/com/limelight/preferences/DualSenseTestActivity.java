package com.limelight.preferences;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.hardware.BatteryState;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.binding.input.DualSenseBluetoothOutput;
import com.limelight.binding.input.DualSenseBluetoothOutput.TestConnection;
import com.limelight.binding.input.DualSenseBluetoothOutput.TestEffect;
import com.limelight.utils.UiHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class DualSenseTestActivity extends Activity {
    private static final int REQUEST_BLUETOOTH = 1;
    private static final long STATUS_REFRESH_MS = 500;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Button> testButtons = new ArrayList<>();
    private final ScheduledExecutorService batteryWorker = Executors.newSingleThreadScheduledExecutor();
    private ScheduledFuture<?> batteryRefresh;
    private volatile String batterySummary;
    private TextView status;
    private TextView battery;
    private TextView result;
    private TextView buttonInput;
    private TextView pointerInput;
    private TextView axes;
    private Button permissionButton;
    private DualSenseBluetoothOutput output;
    private boolean resumed;

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            refreshStatus();
            handler.postDelayed(this, STATUS_REFRESH_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiHelper.setLocale(this);
        setTitle(R.string.title_dualsense_test);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(16 * getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding, padding, padding);

        addText(content, R.string.dualsense_test_intro);
        status = addText(content, R.string.dualsense_test_waiting);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        battery = addText(content, R.string.dualsense_test_battery_unavailable);

        permissionButton = new Button(this);
        permissionButton.setText(R.string.dualsense_test_grant_permission);
        permissionButton.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQUEST_BLUETOOTH);
            }
        });
        content.addView(permissionButton);

        addTestButton(content, R.string.dualsense_test_rumble, TestEffect.RUMBLE);
        addTestButton(content, R.string.dualsense_test_haptics_left, TestEffect.HAPTICS_LEFT);
        addTestButton(content, R.string.dualsense_test_haptics_right, TestEffect.HAPTICS_RIGHT);
        addTestButton(content, R.string.dualsense_test_trigger_left, TestEffect.TRIGGER_LEFT);
        addTestButton(content, R.string.dualsense_test_trigger_right, TestEffect.TRIGGER_RIGHT);

        result = addText(content, R.string.dualsense_test_idle);
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        buttonInput = addText(content, R.string.dualsense_test_no_buttons);
        pointerInput = addText(content, R.string.dualsense_test_no_pointer);
        axes = addText(content, R.string.dualsense_test_no_axes);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        setContentView(scroll);
        UiHelper.notifyNewRootView(this);
        UiHelper.applyStatusBarPadding(scroll);
    }

    private TextView addText(LinearLayout content, int textId) {
        TextView view = new TextView(this);
        view.setText(textId);
        int spacing = Math.round(6 * getResources().getDisplayMetrics().density);
        view.setPadding(0, spacing, 0, spacing);
        content.addView(view);
        return view;
    }

    private void addTestButton(LinearLayout content, int textId, TestEffect effect) {
        Button button = new Button(this);
        button.setText(textId);
        button.setEnabled(false);
        button.setOnClickListener(v -> {
            if (output != null) {
                output.playTest(effect);
                refreshStatus();
            }
        });
        testButtons.add(button);
        content.addView(button);
    }

    private boolean hasBluetoothPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        batterySummary = null;
        batteryRefresh = batteryWorker.scheduleWithFixedDelay(() -> batterySummary = readBatterySummary(),
                0, 5, TimeUnit.SECONDS);
        handler.post(refresh);
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacks(refresh);
        batteryRefresh.cancel(false);
        if (output != null) {
            output.shutdown();
            output = null;
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        batteryWorker.shutdownNow();
        super.onDestroy();
    }

    private String readBatterySummary() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return getString(R.string.dualsense_test_battery_unavailable);
        }

        List<String> levels = new ArrayList<>();
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (!DualSenseBluetoothOutput.isDualSenseInput(device) ||
                    !device.supportsSource(InputDevice.SOURCE_JOYSTICK)) continue;

            BatteryState state = device.getBatteryState();
            if (!state.isPresent()) continue;
            float capacity = state.getCapacity();
            if (capacity >= 0 && capacity <= 1) {
                levels.add(getString(R.string.dualsense_test_battery_level,
                        device.getControllerNumber(), Math.round(capacity * 100)));
            }
        }
        return levels.isEmpty() ? getString(R.string.dualsense_test_battery_unavailable) :
                TextUtils.join("\n", levels);
    }

    private void refreshStatus() {
        String summary = batterySummary;
        if (summary == null) summary = getString(R.string.dualsense_test_battery_unavailable);
        if (!TextUtils.equals(battery.getText(), summary)) battery.setText(summary);

        boolean allowed = hasBluetoothPermission();
        permissionButton.setVisibility(allowed ? View.GONE : View.VISIBLE);
        if (allowed && output == null && resumed) {
            output = DualSenseBluetoothOutput.openDiagnostics(this);
        }
        TestConnection connection = output == null ? TestConnection.WAITING : output.getTestConnection();
        int message;
        if (!allowed) {
            message = R.string.dualsense_test_permission_needed;
        } else {
            switch (connection) {
                case STREAM_ACTIVE: message = R.string.dualsense_test_stream_active; break;
                case BLUETOOTH_UNAVAILABLE: message = R.string.dualsense_test_no_bluetooth; break;
                case BLUETOOTH_OFF: message = R.string.dualsense_test_bluetooth_off; break;
                case HID_UNAVAILABLE: message = R.string.dualsense_test_hid_unavailable; break;
                case NO_CONTROLLER: message = R.string.dualsense_test_no_controller; break;
                case READY: message = R.string.dualsense_test_ready; break;
                default: message = R.string.dualsense_test_waiting;
            }
        }
        setStatusText(status, message);

        int resultMessage = R.string.dualsense_test_idle;
        if (output != null) {
            switch (output.getTestResult()) {
                case RUNNING: resultMessage = R.string.dualsense_test_running; break;
                case SUBMITTED: resultMessage = R.string.dualsense_test_submitted; break;
                case REJECTED: resultMessage = R.string.dualsense_test_rejected; break;
                default: break;
            }
        }
        setStatusText(result, resultMessage);
        for (Button button : testButtons) {
            button.setEnabled(allowed && connection == TestConnection.READY &&
                    resultMessage != R.string.dualsense_test_running);
        }
    }

    private void setStatusText(TextView view, int text) {
        String message = getString(text);
        if (!TextUtils.equals(view.getText(), message)) view.setText(message);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (buttonInput != null && event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            buttonInput.setText(getString(R.string.dualsense_test_last_button,
                    KeyEvent.keyCodeToString(event.getKeyCode())));
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        showPointerInput(event);
        InputDevice device = event.getDevice();
        if (axes != null && DualSenseBluetoothOutput.isDualSenseInput(device) &&
                event.isFromSource(InputDevice.SOURCE_JOYSTICK) && event.getAction() == MotionEvent.ACTION_MOVE) {
            axes.setText(getString(R.string.dualsense_test_axes,
                    event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y),
                    event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ),
                    triggerAxis(event, device, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE),
                    triggerAxis(event, device, MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS)));
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        showPointerInput(event);
        return super.dispatchTouchEvent(event);
    }

    private void showPointerInput(MotionEvent event) {
        if (pointerInput == null || (!event.isFromSource(InputDevice.SOURCE_MOUSE) &&
                !event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE) &&
                !event.isFromSource(InputDevice.SOURCE_TOUCHPAD))) return;

        InputDevice device = event.getDevice();
        String name = device == null ? "" : device.getName();
        String text = getString(R.string.dualsense_test_last_pointer, name, event.getSource());
        if (!TextUtils.equals(pointerInput.getText(), text)) pointerInput.setText(text);
    }

    private static float triggerAxis(MotionEvent event, InputDevice device, int preferred, int fallback) {
        return event.getAxisValue(device.getMotionRange(preferred, event.getSource()) != null ? preferred : fallback);
    }
}
