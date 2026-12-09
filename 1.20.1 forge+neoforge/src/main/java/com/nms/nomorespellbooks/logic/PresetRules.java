package com.nms.nomorespellbooks.logic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/** Rules for saved loadout presets. Pure so they can be unit-tested. */
public final class PresetRules {
    private PresetRules() {}

    public static final int MAX_PRESETS = 8;
    public static final int MAX_NAME = 24;

    public static boolean validName(String name) {
        if (name == null) return false;
        int n = name.trim().length();
        return n >= 1 && n <= MAX_NAME;
    }

    /** The name offered for a new preset when the player already has {@code existingCount}. */
    /** A saved name cut to {@link #MAX_NAME}: stored data may be hand-edited past what the server accepts. */
    public static String clampName(String name) {
        if (name == null) return "";
        return name.length() <= MAX_NAME ? name : name.substring(0, MAX_NAME);
    }

    public static String defaultName(int existingCount) {
        return "Preset " + (existingCount + 1);
    }

    /**
     * Ticks a swap takes: one install time per applied spell that is not installed already, and only
     * while both the install-timing rule and the preset-swap rule are on.
     */
    public static int swapTicks(boolean installTakesTime, boolean swapTakesTime, int installTicks,
                                List<String> appliedIds, Collection<String> installedIds) {
        if (!installTakesTime || !swapTakesTime) return 0;
        int fresh = 0;
        for (String id : appliedIds) if (!installedIds.contains(id)) fresh++;
        return Math.max(0, installTicks) * fresh;
    }

    /** Iron's selected position after a swap: kept, or the last spell of a shorter loadout. */
    public static int selectionAfterSwap(int previousIndex, int newSize) {
        if (newSize <= 0) return 0;
        return Math.max(0, Math.min(previousIndex, newSize - 1));
    }

    /** {@code list} with the item at {@code index} swapped with its neighbour {@code delta} away. */
    public static <T> List<T> move(List<T> list, int index, int delta) {
        List<T> out = new ArrayList<>(list);
        int target = index + delta;
        if (index < 0 || index >= out.size() || target < 0 || target >= out.size()) return out;
        Collections.swap(out, index, target);
        return out;
    }

    /**
     * Which of {@code count} wheel slices the pointer is in, from its offset to the wheel centre
     * (screen y grows downwards): clockwise from the top, each slice centred on its label; -1 inside
     * the dead zone or with no slices.
     */
    public static int sliceAt(double dx, double dy, int count, double deadZone) {
        if (count <= 0 || dx * dx + dy * dy < deadZone * deadZone) return -1;
        double angle = Math.atan2(dx, -dy);
        if (angle < 0) angle += Math.PI * 2;
        double width = Math.PI * 2 / count;
        return (int) Math.floor(((angle + width / 2) % (Math.PI * 2)) / width);
    }
}
