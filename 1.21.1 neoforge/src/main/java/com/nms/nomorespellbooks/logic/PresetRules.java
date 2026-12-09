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
}
