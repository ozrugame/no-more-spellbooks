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

    /**
     * Insert or replace the entry for this spell (one entry per spell). When the spell is already
     * installed its existing list position is preserved (a level change must not reorder the list);
     * a brand-new spell is appended at the end.
     */
    public void put(ResourceLocation id, int level) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).spellId().equals(id)) {
                entries.set(i, new InstalledEntry(id, level));
                return;
            }
        }
        entries.add(new InstalledEntry(id, level));
    }

    public void remove(ResourceLocation id) { entries.removeIf(e -> e.spellId().equals(id)); }

    /** Uninstall every spell from the loadout. */
    public void clear() { entries.clear(); }

    /**
     * Reorders the installed entries to match the given list of spell ids. Ids not currently
     * installed are ignored; any installed entry missing from {@code order} is kept and appended
     * at the end (defensive against a stale client order).
     */
    public void reorder(List<ResourceLocation> order) {
        List<InstalledEntry> reordered = new ArrayList<>();
        for (ResourceLocation id : order) {
            find(id).ifPresent(e -> {
                if (reordered.stream().noneMatch(x -> x.spellId().equals(id))) reordered.add(e);
            });
        }
        for (InstalledEntry e : entries) {
            if (reordered.stream().noneMatch(x -> x.spellId().equals(e.spellId()))) reordered.add(e);
        }
        entries.clear();
        entries.addAll(reordered);
    }

    public InstalledSpells copy() { return new InstalledSpells(entries); }
}
