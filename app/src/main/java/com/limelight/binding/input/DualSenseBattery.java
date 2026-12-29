package com.limelight.binding.input;

import android.hardware.BatteryState;
import android.os.Build;
import android.view.InputDevice;

import java.util.ArrayList;
import java.util.List;

public final class DualSenseBattery {
    private DualSenseBattery() {}

    public static final class Level {
        public final int controllerNumber;
        public final int percent;

        private Level(int controllerNumber, int percent) {
            this.controllerNumber = controllerNumber;
            this.percent = percent;
        }
    }

    // InputDevice battery queries can block on the system input service.
    public static List<Level> readLevels() {
        List<Level> levels = new ArrayList<>();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return levels;

        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (!DualSenseBluetoothOutput.isDualSenseInput(device) ||
                    !device.supportsSource(InputDevice.SOURCE_JOYSTICK)) continue;

            BatteryState state = device.getBatteryState();
            if (!state.isPresent()) continue;
            float capacity = state.getCapacity();
            if (capacity >= 0 && capacity <= 1) {
                levels.add(new Level(device.getControllerNumber(), Math.round(capacity * 100)));
            }
        }
        return levels;
    }
}
