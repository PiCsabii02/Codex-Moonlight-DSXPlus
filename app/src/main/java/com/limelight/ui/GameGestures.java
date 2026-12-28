package com.limelight.ui;

import android.view.InputDevice;

public interface GameGestures {
    void toggleKeyboard();
    boolean useOptionsForQuickMenu(InputDevice device);
    void openQuickMenuFromController();
}
