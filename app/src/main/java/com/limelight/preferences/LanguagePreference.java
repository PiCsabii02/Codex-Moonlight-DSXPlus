package com.limelight.preferences;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.preference.ListPreference;
import android.util.AttributeSet;

import com.limelight.utils.UiHelper;

public class LanguagePreference extends ListPreference {
    public LanguagePreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public LanguagePreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public LanguagePreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public LanguagePreference(Context context) {
        super(context);
    }

    @Override
    protected void onClick() {
        Context context = getContext();
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                UiHelper.showLanguagePicker((Activity) context);
                return;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        super.onClick();
    }
}
