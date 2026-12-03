package com.nms.nomorespellbooks.logic;

/**
 * Pure logic for how much of a learned spell was paid for with a scroll, so unlearning refunds ink
 * only for that part. Being taught is free; without this a teach-then-unlearn loop would create ink.
 *
 * <p>The stored entry is the paid level, kept only while it is below the learned level: {@code null}
 * means fully paid. That makes every spell learned before teaching existed fully paid with no
 * migration. No Minecraft dependencies.</p>
 */
public final class PaidLevels {
    private PaidLevels() {}

    /** The paid level of a spell learned up to {@code learnedCap}, given its stored entry. */
    public static int paid(Integer entry, int learnedCap) {
        return entry == null ? learnedCap : entry;
    }

    /** The entry to store after being taught, which raised the cap from {@code capBefore} to {@code capAfter}. */
    public static Integer afterTaught(Integer entry, int capBefore, int capAfter) {
        int p = paid(entry, capBefore);
        return p < capAfter ? p : null;
    }

    /** The entry to store after learning {@code level} by a paid route (a scroll, or an op command). */
    public static Integer afterPaidLearn(Integer entry, int capBefore, int level, int capAfter) {
        int p = Math.max(paid(entry, capBefore), level);
        return p < capAfter ? p : null;
    }
}
