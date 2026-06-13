package com.nms.nomorespellbooks.data;

import com.mojang.serialization.Codec;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class InstalledSpells {
    public static final Codec<InstalledSpells> CODEC =
        InstalledEntry.CODEC.listOf().xmap(InstalledSpells::new, s -> s.entries);

    private final List<InstalledEntry> entries;

    public InstalledSpells() { this.entries = new ArrayList<>(); }
    public InstalledSpells(List<InstalledEntry> entries) { this.entries = new ArrayList<>(entries); }

    public List<InstalledEntry> entries() { return List.copyOf(entries); }

    public Optional<InstalledEntry> find(ResourceLocation id) {
        return entries.stream().filter(e -> e.spellId().equals(id)).findFirst();
    }

    /** Insert or replace the entry for this spell (one entry per spell). */
    public void put(ResourceLocation id, int level) {
        entries.removeIf(e -> e.spellId().equals(id));
        entries.add(new InstalledEntry(id, level));
    }

    public void remove(ResourceLocation id) { entries.removeIf(e -> e.spellId().equals(id)); }

    public InstalledSpells copy() { return new InstalledSpells(entries); }
}
