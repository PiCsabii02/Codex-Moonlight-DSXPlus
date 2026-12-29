package com.limelight.ui;

import android.content.Context;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;

/** A focusable disclosure row with a short summary and inline controls. */
public final class QuickMenuSection extends LinearLayout {
    private final LinearLayout header;
    private final TextView title;
    private final TextView summary;
    private final ImageView chevron;
    private final LinearLayout controls;

    public QuickMenuSection(Context context, int label, boolean expanded, Runnable onToggle) {
        super(context);
        setOrientation(VERTICAL);

        header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPaddingRelative(dp(12), dp(6), dp(10), dp(6));
        header.setMinimumHeight(dp(48));
        header.setBackgroundResource(R.drawable.quick_menu_control_background);
        header.setFocusable(true);
        header.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view, info);
                info.setClassName(Button.class.getName());
            }
        });
        addView(header, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        title = new TextView(context);
        title.setText(label);
        title.setTextAppearance(context, android.R.style.TextAppearance_Material_Body2);
        title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(title, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));

        summary = new TextView(context);
        summary.setTextAppearance(context, android.R.style.TextAppearance_Material_Body1);
        summary.setGravity(Gravity.END);
        summary.setMaxWidth(dp(104));
        summary.setMaxLines(2);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        summary.setPaddingRelative(dp(8), 0, dp(8), 0);
        summary.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(summary, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_quick_menu_chevron);
        chevron.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(chevron, new LayoutParams(dp(20), dp(20)));

        controls = new LinearLayout(context);
        controls.setOrientation(VERTICAL);
        controls.setPaddingRelative(dp(8), dp(4), dp(8), dp(4));
        addView(controls, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        setExpanded(expanded);
        setSummary(null);
        header.setOnClickListener(v -> {
            setExpanded(!isExpanded());
            onToggle.run();
        });
    }

    public LinearLayout getControls() {
        return controls;
    }

    public boolean isExpanded() {
        return controls.getVisibility() == VISIBLE;
    }

    public void setSummary(CharSequence text) {
        summary.setText(text);
        summary.setVisibility(TextUtils.isEmpty(text) ? GONE : VISIBLE);
        updateAccessibility();
    }

    private void setExpanded(boolean expanded) {
        controls.setVisibility(expanded ? VISIBLE : GONE);
        chevron.setRotation(expanded ? 180 : 0);
        updateAccessibility();
    }

    private void updateAccessibility() {
        CharSequence label = TextUtils.isEmpty(summary.getText()) ? title.getText() :
                TextUtils.concat(title.getText(), ", ", summary.getText());
        CharSequence state = getResources().getText(isExpanded() ? R.string.quick_menu_expanded : R.string.quick_menu_collapsed);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            header.setContentDescription(label);
            header.setStateDescription(state);
        } else {
            header.setContentDescription(TextUtils.concat(label, ", ", state));
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
