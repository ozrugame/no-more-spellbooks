package com.nms.nomorespellbooks.logic;

/** Pure logic for the ink refunded when a spell is unlearned. No Minecraft dependencies. */
public final class InkRefund {
    private InkRefund() {}

    /**
     * The spell level whose rarity decides the refunded ink tier: half the level the spell was
     * learned at, rounded down, never below 1.
     */
    public static int halfLevel(int learnedLevel) {
        return Math.max(1, learnedLevel / 2);
    }
}
