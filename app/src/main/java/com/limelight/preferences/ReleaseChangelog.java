package com.limelight.preferences;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ReleaseChangelog {
    private static final Pattern HEADING = Pattern.compile("^## (v\\S+).*$");
    private static final Pattern VERSION = Pattern.compile("[vV]?(\\d+(?:\\.\\d+)*)");
    private final Map<String, String> notes = new LinkedHashMap<>();

    void read(InputStream input) throws IOException {
        Map<String, String> sections = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String tag = null;
            StringBuilder body = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                Matcher heading = HEADING.matcher(line);
                if (heading.matches()) {
                    save(sections, tag, body);
                    tag = heading.group(1);
                    body.setLength(0);
                } else if (line.startsWith("- ")) {
                    body.append(line).append('\n');
                }
            }
            save(sections, tag, body);
        }
        notes.putAll(sections);
    }

    private static void save(Map<String, String> target, String tag, StringBuilder body) {
        if (tag != null && body.length() > 0) target.put(tag, body.toString().trim());
    }

    void putReleaseNotes(String tag, String body) {
        if (!body.isEmpty()) notes.put(tag, body);
    }

    List<Map.Entry<String, String>> entries(String installed, String latest, boolean older) {
        List<Map.Entry<String, String>> result = new ArrayList<>();
        for (Map.Entry<String, String> entry : notes.entrySet()) {
            String tag = entry.getKey();
            if (!VERSION.matcher(tag).matches()) {
                if (older) result.add(entry);
            } else if (compare(tag, latest) <= 0 && (compare(tag, installed) < 0) == older) {
                result.add(entry);
            }
        }
        result.sort((left, right) -> {
            boolean leftCurrent = VERSION.matcher(left.getKey()).matches();
            boolean rightCurrent = VERSION.matcher(right.getKey()).matches();
            if (leftCurrent && rightCurrent) return compare(right.getKey(), left.getKey());
            return Boolean.compare(rightCurrent, leftCurrent);
        });
        return result;
    }

    static int compare(String left, String right) {
        String[] leftParts = versionParts(left);
        String[] rightParts = versionParts(right);
        for (int i = 0; i < Math.max(leftParts.length, rightParts.length); i++) {
            int leftPart = i < leftParts.length ? Integer.parseInt(leftParts[i]) : 0;
            int rightPart = i < rightParts.length ? Integer.parseInt(rightParts[i]) : 0;
            if (leftPart != rightPart) return Integer.compare(leftPart, rightPart);
        }
        return 0;
    }

    private static String[] versionParts(String version) {
        Matcher match = VERSION.matcher(version == null ? "" : version);
        if (!match.matches()) throw new IllegalArgumentException("Unsupported release version: " + version);
        return match.group(1).split("\\.");
    }
}
