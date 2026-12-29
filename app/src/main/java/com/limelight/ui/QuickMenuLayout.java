package com.limelight.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class QuickMenuLayout {
    public static final String BLACKOUT = "screen";
    public static final String MONITOR = "monitor_switch";
    public static final String ZOOM = "zoom";
    public static final String TRIGGER = "trigger_tuning";

    private QuickMenuLayout() {}

    public static Map<String, List<String>> sections(List<String> order, Set<String> visible) {
        Map<String, List<String>> sections = new LinkedHashMap<>();
        for (String item : new LinkedHashSet<>(order)) {
            if (BLACKOUT.equals(item) || MONITOR.equals(item)) continue;
            String section = switch (item) {
                case "magnifier", "zoom_controls", "pinch_zoom", "zoom_mouse" -> ZOOM;
                case "triggers", "trigger_threshold", "trigger_strength" -> TRIGGER;
                default -> item;
            };
            List<String> controls = sections.computeIfAbsent(section, key -> new ArrayList<>());
            if (visible.contains(item)) controls.add(item);
        }
        sections.values().removeIf(List::isEmpty);
        return sections;
    }
}
