package com.nms.nomorespellbooks.logic;

/**
 * Research-cost arithmetic for the datapack learn-time table. No Minecraft dependencies, so the
 * fallback rules are unit-testable; {@code data.SpellTimes} looks the entry up and delegates here.
 */
public final class LearnTime {
    private LearnTime() {}

    /** Marks a field the datapack left out, meaning "use the game-rule fallback". */
    public static final int INHERIT = -1;

    /**
     * Ticks of research for {@code level}, resolving each {@code INHERIT} field against its
     * game-rule fallback: {@code base + perLevel * (level - 1)}. Level 1 costs the base. Never
     * negative.
     */
    public static int ticks(int base, int perLevel, int fallbackBase, int fallbackPerLevel, int level) {
        int b = base == INHERIT ? fallbackBase : base;
        int p = perLevel == INHERIT ? fallbackPerLevel : perLevel;
        int levels = Math.max(1, level) - 1;
        return Math.max(0, Math.max(0, b) + Math.max(0, p) * levels);
    }
}
