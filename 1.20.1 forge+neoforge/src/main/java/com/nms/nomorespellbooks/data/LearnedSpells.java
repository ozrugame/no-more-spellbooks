package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class LearnedSpells {
    public static final Codec<LearnedSpells> CODEC =
        Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).xmap(LearnedSpells::new, s -> s.levels);

    private final Map<ResourceLocation, Integer> levels;

    public LearnedSpells() { this.levels = new HashMap<>(); }
    public LearnedSpells(Map<ResourceLocation, Integer> levels) { this.levels = new HashMap<>(levels); }

    public int cap(ResourceLocation id) { return levels.getOrDefault(id, 0); }
    public Map<ResourceLocation, Integer> view() { return Map.copyOf(levels); }

    /** Immutable snapshot of every currently-learned spell id. */
    public Set<ResourceLocation> ids() { return Set.copyOf(levels.keySet()); }

    /** Raise learned level to max(current, level). */
    public void learn(ResourceLocation id, int level) {
        levels.merge(id, level, Math::max);
    }

    /** Forget a single spell entirely (learned cap drops to 0). */
    public void unlearn(ResourceLocation id) { levels.remove(id); }

    /** Forget every learned spell. */
    public void clear() { levels.clear(); }

    public LearnedSpells copy() { return new LearnedSpells(levels); }
}
