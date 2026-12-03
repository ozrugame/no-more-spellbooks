package com.nms.nomorespellbooks.logic;

/** Pure decision logic for learning and installing spells. No Minecraft dependencies. */
public final class InstallRules {
    private InstallRules() {}

    /** Highest level a player may install for a spell, given the spell's own bounds and learned cap. */
    public static int effectiveCap(int spellMax, int learnedCap) {
        return Math.min(spellMax, learnedCap);
    }

    /** Clamp a requested install level to [spellMin, min(spellMax, learnedCap)]. */
    public static int clampLevel(int requested, int spellMin, int spellMax, int learnedCap) {
        int hi = effectiveCap(spellMax, learnedCap);
        int lo = Math.max(1, spellMin);
        if (lo > hi) return hi; // degenerate; cap wins
        return Math.max(lo, Math.min(requested, hi));
    }

    /**
     * Level to install a spell at: the player's saved chosen level clamped into range, or the
     * effective cap when they never chose one ({@code chosen == null}).
     */
    public static int installLevel(Integer chosen, int spellMin, int spellMax, int learnedCap) {
        return clampLevel(chosen == null ? Integer.MAX_VALUE : chosen, spellMin, spellMax, learnedCap);
    }

    /** A spell can be installed only if it has been learned at level >= 1. */
    public static boolean canInstall(int learnedCap) {
        return learnedCap >= 1;
    }

    /** New learned cap after seeing a scroll of the given level. */
    public static int mergeLearned(int currentLearned, int scrollLevel) {
        return Math.max(currentLearned, scrollLevel);
    }

    /** A scroll is worth learning only if it grants a strictly higher level than already learned. */
    public static boolean isScrollLearnable(int currentLearned, int scrollLevel) {
        return scrollLevel > currentLearned;
    }

    /**
     * A scroll may be learned only when the spell is unlocked (see
     * {@code IronsSpellsBridge.isLockedFor}) and it beats what the player already knows.
     */
    public static boolean isLearnable(boolean locked, int currentLearned, int scrollLevel) {
        return !locked && isScrollLearnable(currentLearned, scrollLevel);
    }

    /**
     * Whether installing this spell keeps the loadout within its cap. A spell already installed always
     * fits (changing its level must never be blocked), and {@code max <= 0} means unlimited.
     */
    public static boolean fitsInstallCap(int max, int installedCount, boolean alreadyInstalled) {
        return alreadyInstalled || max <= 0 || installedCount < max;
    }
}
