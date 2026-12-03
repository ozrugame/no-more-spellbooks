package com.nms.nomorespellbooks.logic;

/**
 * Pure decision logic for teaching a spell to another player. No Minecraft dependencies, so the
 * rules are unit-testable; {@code NmsServerHandler} looks the players up and delegates here.
 */
public final class TeachRules {
    private TeachRules() {}

    /**
     * The level actually taught: the teacher's request clamped to the spell's own bounds and to
     * what the teacher knows. A cap below the spell's minimum level wins, mirroring
     * {@link InstallRules#clampLevel}.
     */
    public static int clampTeachLevel(int requested, int spellMin, int spellMax, int teacherCap) {
        int hi = Math.min(spellMax, teacherCap);
        int lo = Math.max(1, spellMin);
        if (lo > hi) return hi; // degenerate; cap wins
        return Math.max(lo, Math.min(requested, hi));
    }

    /**
     * Whether this teaching is allowed at all: the teacher must know the spell at least this well
     * and the learner must actually gain something from it.
     */
    public static boolean canTeach(int teacherCap, int learnerCap, int level) {
        return level >= 1 && teacherCap >= level && level > learnerCap;
    }

    /**
     * Whether the pair are close enough, in squared blocks so the caller never needs a {@code sqrt}.
     * A range of 0 or less means unlimited.
     */
    public static boolean inRange(double distanceSq, int range) {
        if (range <= 0) return true;
        return distanceSq <= (double) range * (double) range;
    }

    /**
     * Whether a pair's most recent decline is still within its cooldown window, so a teacher cannot
     * re-offer to the same learner immediately after being turned down.
     *
     * @param now              current game time.
     * @param declinedAtTime   game time the decline was recorded.
     * @param cooldownTicks    how long the cooldown lasts.
     */
    public static boolean isDeclineCoolingDown(long now, long declinedAtTime, int cooldownTicks) {
        return now - declinedAtTime < cooldownTicks;
    }

    /** {@code keep} if it is still among {@code shown}, else the first shown one (a codex tab hidden mid-refresh). */
    public static <T> T keepIfShown(T keep, T[] shown) {
        for (T t : shown) if (t == keep) return keep;
        return shown[0];
    }
}
