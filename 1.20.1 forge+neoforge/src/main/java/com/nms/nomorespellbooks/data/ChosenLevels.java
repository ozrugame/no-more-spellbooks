package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * The level the player picked for each learned spell. Used when installing and kept when the spell
 * is uninstalled, so reinstalling restores it; removed when the spell is unlearned. No entry means
 * the effective cap (see {@link com.nms.nomorespellbooks.logic.InstallRules#installLevel}).
 */
public final class ChosenLevels {
    public static final Codec<ChosenLevels> CODEC =
        Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).xmap(ChosenLevels::new, c -> c.levels);

    private final Map<ResourceLocation, Integer> levels;

    public ChosenLevels() { this.levels = new HashMap<>(); }
    public ChosenLevels(Map<ResourceLocation, Integer> levels) { this.levels = new HashMap<>(levels); }

    @Nullable
    public Integer get(ResourceLocation id) { return levels.get(id); }

    public void set(ResourceLocation id, int level) { levels.put(id, level); }

    public void remove(ResourceLocation id) { levels.remove(id); }

    public void clear() { levels.clear(); }

    public Map<ResourceLocation, Integer> view() { return Map.copyOf(levels); }
}
