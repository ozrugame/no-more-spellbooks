package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Per spell, the level a scroll actually paid for, kept only while it is below the learned level.
 * No entry means fully paid, so every spell learned before teaching existed needs no migration.
 * See {@link com.nms.nomorespellbooks.logic.PaidLevels} for the rules.
 */
public final class UnpaidLevels {
    public static final Codec<UnpaidLevels> CODEC =
        Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).xmap(UnpaidLevels::new, s -> s.paid);

    private final Map<ResourceLocation, Integer> paid;

    public UnpaidLevels() { this.paid = new HashMap<>(); }
    public UnpaidLevels(Map<ResourceLocation, Integer> paid) { this.paid = new HashMap<>(paid); }

    /** The paid level when it is below the learned level, or null when the spell is fully paid. */
    @Nullable
    public Integer get(ResourceLocation id) { return paid.get(id); }

    /** Store an entry; null removes it (fully paid). */
    public void set(ResourceLocation id, @Nullable Integer level) {
        if (level == null) paid.remove(id); else paid.put(id, level);
    }

    public void clear() { paid.clear(); }
}
