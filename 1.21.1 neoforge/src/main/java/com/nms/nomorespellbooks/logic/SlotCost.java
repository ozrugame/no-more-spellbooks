package com.nms.nomorespellbooks.logic;

import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * Spell slot arithmetic. A spell's cost comes from the datapack cost table: one flat cost, or a cost
 * per level range ({@code from level -> cost}); unlisted spells and levels below the first range cost
 * 1. The budget is the player's {@code spell_slots} attribute and only applies while slots are enabled
 * in the config. Pure so it can be unit-tested.
 */
public final class SlotCost {
    private SlotCost() {}

    public static final int DEFAULT_COST = 1;

    /**
     * @param flat   the entry's single cost, or null
     * @param ranges the entry's level ranges, or null/empty; wins over {@code flat}
     */
    public static int costAt(Integer flat, NavigableMap<Integer, Integer> ranges, int level) {
        if (ranges != null && !ranges.isEmpty()) {
            Map.Entry<Integer, Integer> e = ranges.floorEntry(level);
            return e == null ? DEFAULT_COST : e.getValue();
        }
        return flat == null ? DEFAULT_COST : flat;
    }

    /** Slots a player has: the attribute value rounded down, never negative. */
    public static int budget(double attributeValue) {
        return Math.max(0, (int) Math.floor(attributeValue));
    }

    /**
     * Whether a spell costing {@code cost} can be added.
     *
     * @param used slots already taken, including a timed install still in progress
     */
    public static boolean fitsInstall(boolean enabled, int budget, int used, int cost) {
        return !enabled || used + cost <= budget;
    }

    /**
     * Whether an installed spell may move from {@code oldCost} to {@code newCost}. A change that does
     * not raise the total is always allowed, so a player over budget can still lower levels.
     */
    public static boolean fitsLevelChange(boolean enabled, int budget, int used, int oldCost, int newCost) {
        return !enabled || newCost <= oldCost || used - oldCost + newCost <= budget;
    }

    /** A flat cost from a pack file; throws for a negative cost. */
    public static int checkCost(int cost) {
        if (cost < 0) throw new IllegalArgumentException("cost must be >= 0, got " + cost);
        return cost;
    }

    /**
     * Level ranges from a pack file ({@code "fromLevel" -> cost}); throws when a key is not a whole
     * number of at least 1 or a cost is negative.
     */
    public static NavigableMap<Integer, Integer> parseRanges(Map<String, Integer> raw) {
        NavigableMap<Integer, Integer> out = new TreeMap<>();
        for (Map.Entry<String, Integer> e : raw.entrySet()) {
            int level;
            try {
                level = Integer.parseInt(e.getKey().trim());
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("level \"" + e.getKey() + "\" is not a number");
            }
            if (level < 1) throw new IllegalArgumentException("level must be >= 1, got " + level);
            out.put(level, checkCost(e.getValue()));
        }
        return out;
    }
}
