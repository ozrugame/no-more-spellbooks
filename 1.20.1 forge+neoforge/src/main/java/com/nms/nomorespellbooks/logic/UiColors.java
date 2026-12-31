package com.nms.nomorespellbooks.logic;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** The colours resource packs supply, keyed {@code section.name}; ARGB. */
public final class UiColors {
    private final Map<String, Integer> values;
    private final Set<String> asked = new HashSet<>();

    public UiColors(Map<String, Integer> values) { this.values = values; }

    /** {@code #RRGGBB} (opaque) or {@code #AARRGGBB}, or null when it is neither. */
    public static Integer parse(String s) {
        if (s == null || !s.matches("#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})")) return null;
        int v = Integer.parseUnsignedInt(s.substring(1), 16);
        return s.length() == 7 ? 0xFF000000 | v : v;
    }

    public int get(String key, int fallback) {
        asked.add(key);
        return values.getOrDefault(key, fallback);
    }

    /** Supplied keys that no {@link #get} asked for: misspelt, or not a colour the UI has. */
    public Set<String> unknown() {
        Set<String> out = new TreeSet<>(values.keySet());
        out.removeAll(asked);
        return out;
    }
}
