package com.limelight.preferences;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import com.limelight.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class QuickStreamSettings {
    private static final int BITRATE_MIN = 500;
    private static final int BITRATE_MAX = 150_000;
    private static final int BITRATE_STEP = 500;

    private final Context context;
    private final SharedPreferences prefs;

    public QuickStreamSettings(Context context, SharedPreferences prefs) {
        this.context = context;
        this.prefs = prefs;
    }

    public void show(Runnable returnToQuickMenu, Runnable reconnect) {
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(16 * context.getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding, padding, padding);

        TextView hint = new TextView(context);
        hint.setText(R.string.quick_stream_settings_next_connection);
        content.addView(hint);

        CheckBox portraitStream = new CheckBox(context);
        portraitStream.setText(R.string.title_portrait_stream);
        portraitStream.setChecked(prefs.getBoolean(PreferenceConfiguration.PORTRAIT_STREAM_PREF_STRING, false));
        if (PreferenceConfiguration.supportsPortraitStream(context)) {
            content.addView(portraitStream);
        }

        String currentResolution = prefs.getString(PreferenceConfiguration.RESOLUTION_PREF_STRING,
                PreferenceConfiguration.DEFAULT_RESOLUTION);
        List<String> resolutions = getOptions(R.array.resolution_values);
        List<String> resolutionLabels = getOptions(R.array.resolution_names);
        if (!resolutions.contains(currentResolution)) {
            // Keep a native resolution chosen in the main settings selectable.
            resolutions.add(currentResolution);
            resolutionLabels.add(currentResolution.replace('x', '×'));
        }
        Spinner resolution = addChoices(content, R.string.title_resolution_list,
                resolutionLabels, resolutions.indexOf(currentResolution));

        List<String> pacingValues = getOptions(R.array.video_frame_pacing_values);
        List<String> pacingLabels = getOptions(R.array.video_frame_pacing_names);
        int pacingSelection = pacingValues.indexOf(prefs.getString(
                PreferenceConfiguration.FRAME_PACING_PREF_STRING, PreferenceConfiguration.DEFAULT_FRAME_PACING));
        Spinner pacing = addChoices(content, R.string.title_frame_pacing, pacingLabels, Math.max(0, pacingSelection));

        int savedBitrate = PreferenceConfiguration.getConfiguredBitrate(context);
        int initialBitrate = Math.max(BITRATE_MIN, Math.min(BITRATE_MAX, savedBitrate));
        boolean[] bitrateEdited = {false};
        TextView bitrateLabel = new TextView(context);
        bitrateLabel.setText(formatBitrate(initialBitrate));
        content.addView(bitrateLabel);
        SeekBar bitrate = new SeekBar(context);
        bitrate.setContentDescription(context.getString(R.string.title_seekbar_bitrate));
        bitrate.setMax((BITRATE_MAX - BITRATE_MIN) / BITRATE_STEP);
        int initialProgress = Math.round((initialBitrate - BITRATE_MIN) / (float) BITRATE_STEP);
        bitrate.setProgress(initialProgress);
        bitrate.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                bitrateLabel.setText(formatBitrate(bitrateForProgress(progress)));
                if (fromUser) bitrateEdited[0] = true;
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) { }

            @Override
            public void onStopTrackingTouch(SeekBar bar) { }
        });
        content.addView(bitrate);

        ScrollView scroll = new ScrollView(context);
        scroll.addView(content);
        Runnable saveSettings = () -> {
            String selectedResolution = resolutions.get(resolution.getSelectedItemPosition());
            SharedPreferences.Editor editor = prefs.edit()
                    .putBoolean(PreferenceConfiguration.PORTRAIT_STREAM_PREF_STRING, portraitStream.isChecked())
                    .putString(PreferenceConfiguration.RESOLUTION_PREF_STRING, selectedResolution)
                    .putString(PreferenceConfiguration.FRAME_PACING_PREF_STRING,
                            pacingValues.get(pacing.getSelectedItemPosition()));
            if (bitrateEdited[0]) {
                editor.putInt(PreferenceConfiguration.BITRATE_PREF_STRING,
                        bitrateForProgress(bitrate.getProgress()));
            }
            editor.apply();
        };
        boolean[] reconnectSelected = {false};
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.quick_stream_settings_title)
                .setView(scroll)
                .setPositiveButton(R.string.quick_stream_settings_save, (d, which) -> saveSettings.run())
                .setNeutralButton(R.string.quick_stream_save_and_reconnect, (d, which) -> {
                    reconnectSelected[0] = true;
                    saveSettings.run();
                    reconnect.run();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.setOnDismissListener(d -> {
            // The reconnect action recreates Game; do not reopen the menu over it.
            if (!reconnectSelected[0]) {
                returnToQuickMenu.run();
            }
        });
        dialog.show();
    }

    private List<String> getOptions(int array) {
        return new ArrayList<>(Arrays.asList(context.getResources().getStringArray(array)));
    }

    private Spinner addChoices(LinearLayout content, int title, List<String> labels, int selected) {
        TextView label = new TextView(context);
        label.setText(title);
        content.addView(label);

        Spinner spinner = new Spinner(context);
        spinner.setId(View.generateViewId());
        label.setLabelFor(spinner.getId());
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selected);
        content.addView(spinner);
        return spinner;
    }

    private String formatBitrate(int value) {
        return context.getString(R.string.quick_stream_settings_bitrate,
                context.getString(R.string.title_seekbar_bitrate), value / 1000f,
                context.getString(R.string.suffix_seekbar_bitrate_mbps));
    }

    private static int bitrateForProgress(int progress) {
        return BITRATE_MIN + progress * BITRATE_STEP;
    }
}
