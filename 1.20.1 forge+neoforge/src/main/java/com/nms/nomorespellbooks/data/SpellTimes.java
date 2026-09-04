package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-spell learn-time table: how long a spell takes to research, and how much longer each extra
 * level takes. Loaded from the world's datapacks (see {@link SpellTimesReload}), so it is world data
 * rather than mod config and can be shipped with a modpack or a save.
 *
 * <p>A spell absent from the table — which is every spell until a pack says otherwise, including
 * spells added by Iron's addons — uses the {@code nmsSpellLearnTimeTicks} /
 * {@code nmsSpellLearnTimeTicksPerLevel} game rules as its base and per-level cost. A field left out
 * of an entry falls back the same way, so a pack can override just the base and inherit the
 * per-level ramp.</p>
 *
 * <p>Total cost for level {@code n} is {@code base + perLevel * (n - 1)}: level 1 costs the base.</p>
 */
public final class SpellTimes {

    /** {@code -1} marks a field the pack left out, i.e. "use the game-rule fallback". */
    public static final int INHERIT = -1;

    public record Entry(int baseTicks, int ticksPerLevel) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("base_ticks", INHERIT).forGetter(Entry::baseTicks),
            Codec.INT.optionalFieldOf("ticks_per_level", INHERIT).forGetter(Entry::ticksPerLevel)
        ).apply(i, Entry::new));

        public static final Entry INHERIT_ALL = new Entry(INHERIT, INHERIT);
    }

    /**
     * One datapack file: {@code { "values": { "<spell id>": { "base_ticks": …, "ticks_per_level": … } } }}.
     * Several files may each contribute entries; later packs win per spell id.
     */
    public static final Codec<SpellTimes> CODEC =
        Codec.unboundedMap(ResourceLocation.CODEC, Entry.CODEC)
            .optionalFieldOf("values", Map.of())
            .codec()
            .xmap(SpellTimes::new, t -> t.values);

    public static final SpellTimes EMPTY = new SpellTimes(Map.of());

    private final Map<ResourceLocation, Entry> values;

    public SpellTimes(Map<ResourceLocation, Entry> values) {
        this.values = Map.copyOf(values);
    }

    public Map<ResourceLocation, Entry> view() { return values; }

    /** This table's entries overlaid with {@code other}'s (other wins on a shared spell id). */
    public SpellTimes merged(SpellTimes other) {
        Map<ResourceLocation, Entry> out = new HashMap<>(this.values);
        out.putAll(other.values);
        return new SpellTimes(out);
    }

    public Entry entry(ResourceLocation spellId) {
        return values.getOrDefault(spellId, Entry.INHERIT_ALL);
    }

    /**
     * Ticks of research needed to learn {@code spellId} at {@code level}, with the two game-rule
     * values standing in for anything the table leaves unspecified. Never negative.
     */
    public int learnTicks(ResourceLocation spellId, int level, int fallbackBase, int fallbackPerLevel) {
        Entry e = entry(spellId);
        int base = e.baseTicks() == INHERIT ? fallbackBase : e.baseTicks();
        int per = e.ticksPerLevel() == INHERIT ? fallbackPerLevel : e.ticksPerLevel();
        int levels = Math.max(1, level) - 1;
        return Math.max(0, Math.max(0, base) + Math.max(0, per) * levels);
    }
}
