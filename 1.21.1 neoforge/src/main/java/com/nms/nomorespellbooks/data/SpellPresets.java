package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.nms.nomorespellbooks.logic.PresetRules;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A player's saved loadout presets: an ordered list of at most {@link PresetRules#MAX_PRESETS},
 * plus which one was swapped to last ({@code -1} for none). The order is the quick swap wheel's.
 */
public final class SpellPresets {

    /** One saved loadout: spells, levels and order, with a name. */
    public record Preset(String name, List<InstalledEntry> entries) {
        public Preset {
            name = PresetRules.clampName(name);
            entries = List.copyOf(entries);
        }

        public static final Codec<Preset> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(Preset::name),
            InstalledEntry.CODEC.listOf().fieldOf("entries").forGetter(Preset::entries)
        ).apply(i, Preset::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, Preset> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), Preset::name,
            InstalledEntry.STREAM_CODEC.apply(ByteBufCodecs.list()), Preset::entries,
            Preset::new);
    }

    public static final Codec<SpellPresets> CODEC = RecordCodecBuilder.create(i -> i.group(
        Preset.CODEC.listOf().optionalFieldOf("presets", List.of()).forGetter(SpellPresets::list),
        Codec.INT.optionalFieldOf("active", -1).forGetter(SpellPresets::active)
    ).apply(i, SpellPresets::new));

    private final List<Preset> presets;
    private int active;

    public SpellPresets() { this(List.of(), -1); }

    public SpellPresets(List<Preset> presets, int active) {
        // Saved data past the cap (hand-edited) keeps only the first MAX_PRESETS.
        this.presets = new ArrayList<>(presets.subList(0, Math.min(presets.size(), PresetRules.MAX_PRESETS)));
        this.active = active >= 0 && active < this.presets.size() ? active : -1;
    }

    public List<Preset> list() { return List.copyOf(presets); }

    public int size() { return presets.size(); }

    public int active() { return active; }

    public Optional<Preset> get(int index) {
        return index >= 0 && index < presets.size() ? Optional.of(presets.get(index)) : Optional.empty();
    }

    /** Appends; false when the list is full. */
    public boolean add(Preset p) {
        if (presets.size() >= PresetRules.MAX_PRESETS) return false;
        presets.add(p);
        return true;
    }

    public void set(int index, Preset p) { if (get(index).isPresent()) presets.set(index, p); }

    public void rename(int index, String name) {
        get(index).ifPresent(p -> presets.set(index, new Preset(name, p.entries())));
    }

    public void remove(int index) {
        if (get(index).isEmpty()) return;
        presets.remove(index);
        if (active == index) active = -1;
        else if (active > index) active--;
    }

    /** Moves one preset up or down; the "last swapped to" mark follows its preset. */
    public void move(int index, int delta) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < presets.size(); i++) order.add(i);
        List<Integer> moved = PresetRules.move(order, index, delta);
        List<Preset> next = new ArrayList<>();
        for (int i : moved) next.add(presets.get(i));
        presets.clear();
        presets.addAll(next);
        if (active >= 0) active = moved.indexOf(active);
    }

    public void setActive(int index) { active = get(index).isPresent() ? index : -1; }
}
