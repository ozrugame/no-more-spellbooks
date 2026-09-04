package com.nms.nomorespellbooks.data;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Teaching offers waiting for an answer. Server side only and deliberately not persisted: an offer
 * is a live handshake between two online players, so anything still pending at shutdown is stale.
 * Keyed by the learner, who may only have one offer waiting at a time.
 */
public final class TeachOffers {
    private TeachOffers() {}

    /** How long an unanswered offer stands: 30 seconds. */
    public static final int TTL_TICKS = 600;

    /** @param expiresAtGameTime level game time after which the offer is dead. */
    public record Offer(UUID teacher, ResourceLocation spellId, int level, long expiresAtGameTime) {}

    private static final Map<UUID, Offer> PENDING = new ConcurrentHashMap<>();

    public static void put(UUID learner, Offer offer) { PENDING.put(learner, offer); }

    /** The learner's live offer, or null when there is none or it has lapsed (lapsed ones are dropped). */
    @Nullable
    public static Offer get(UUID learner, long gameTime) {
        Offer offer = PENDING.get(learner);
        if (offer == null) return null;
        if (gameTime > offer.expiresAtGameTime()) {
            PENDING.remove(learner, offer);
            return null;
        }
        return offer;
    }

    public static boolean hasPending(UUID learner, long gameTime) {
        return get(learner, gameTime) != null;
    }

    /** Read and remove the learner's live offer. */
    @Nullable
    public static Offer take(UUID learner, long gameTime) {
        Offer offer = get(learner, gameTime);
        if (offer != null) PENDING.remove(learner, offer);
        return offer;
    }

    /** Drop every offer this player is either side of; called on logout. */
    public static void forget(UUID player) {
        PENDING.remove(player);
        PENDING.entrySet().removeIf(e -> e.getValue().teacher().equals(player));
    }
}
