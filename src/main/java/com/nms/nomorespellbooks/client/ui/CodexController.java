package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.logic.InstallRules;
import com.nms.nomorespellbooks.network.NmsPayloads;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Render-independent codex state shared by every codex screen: the current tab, the filtered
 * row list, the network actions, and the optimistic reorder. Screens own one of these and only
 * concern themselves with drawing + input.
 */
public final class CodexController {

    public enum Tab { INSTALLED, LEARNED, LEARN }

    /** A flattened, filtered spell row ready to draw. */
    public record Row(ResourceLocation id, AbstractSpell spell, String name, String detail,
                      int level, int min, int max, int cap, int inventorySlot) {}

    private Tab tab = Tab.INSTALLED;
    private final List<Row> rows = new ArrayList<>();

    public Tab tab() { return tab; }
    public void tab(Tab t) { this.tab = t; }
    public List<Row> rows() { return rows; }

    // ---- row building ---------------------------------------------------

    public void rebuildRows(String query, Player player) {
        rows.clear();
        String q = query == null ? "" : query.toLowerCase(Locale.ROOT).trim();
        switch (tab) {
            case INSTALLED -> buildInstalled(q, player);
            case LEARNED -> buildLearned(q, player);
            case LEARN -> buildLearn(q, player);
        }
    }

    private boolean matches(String q, String name) {
        return q.isEmpty() || name.toLowerCase(Locale.ROOT).contains(q);
    }

    private String nameOf(AbstractSpell spell, ResourceLocation id, Player player) {
        try {
            if (player != null) {
                var c = spell.getDisplayName(player);
                if (c != null) return c.getString();
            }
        } catch (Throwable ignored) {}
        return spell != null ? spell.getSpellName() : id.toString();
    }

    private void buildInstalled(String q, Player player) {
        for (InstalledEntry e : NmsClientData.INSTALLED) {
            AbstractSpell spell = IronsSpellsBridge.spell(e.spellId());
            if (spell == null) continue;
            ResourceLocation id = e.spellId();
            int cap = NmsClientData.LEARNED.getOrDefault(id, 0);
            int min = Math.max(1, IronsSpellsBridge.spellMin(spell));
            int max = IronsSpellsBridge.spellMax(spell);
            int effCap = InstallRules.effectiveCap(max, cap);
            String name = nameOf(spell, id, player);
            if (!matches(q, name)) continue;
            rows.add(new Row(id, spell, name, "Lv " + e.level() + " / " + effCap,
                e.level(), min, max, cap, -1));
        }
    }

    private void buildLearned(String q, Player player) {
        for (Map.Entry<ResourceLocation, Integer> le : NmsClientData.LEARNED.entrySet()) {
            ResourceLocation id = le.getKey();
            boolean installed = NmsClientData.INSTALLED.stream().anyMatch(i -> i.spellId().equals(id));
            if (installed) continue;
            AbstractSpell spell = IronsSpellsBridge.spell(id);
            if (spell == null) continue;
            int cap = le.getValue();
            int min = Math.max(1, IronsSpellsBridge.spellMin(spell));
            int max = IronsSpellsBridge.spellMax(spell);
            int effCap = InstallRules.effectiveCap(max, cap);
            String name = nameOf(spell, id, player);
            if (!matches(q, name)) continue;
            rows.add(new Row(id, spell, name, "max Lv " + effCap, effCap, min, max, cap, -1));
        }
    }

    private void buildLearn(String q, Player player) {
        if (player == null) return;
        Inventory inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            var info = IronsSpellsBridge.readScroll(stack);
            if (info == null) continue;
            int learned = NmsClientData.LEARNED.getOrDefault(info.spellId(), 0);
            if (!InstallRules.isScrollLearnable(learned, info.level())) continue;
            AbstractSpell spell = IronsSpellsBridge.spell(info.spellId());
            if (spell == null) continue;
            String name = nameOf(spell, info.spellId(), player);
            if (!matches(q, name)) continue;
            rows.add(new Row(info.spellId(), spell, name, "Scroll Lv " + info.level(),
                info.level(), 0, 0, 0, slot));
        }
    }

    // ---- actions --------------------------------------------------------

    public void toServer(CustomPacketPayload payload) { PacketDistributor.sendToServer(payload); }

    public void install(ResourceLocation id, int level) { toServer(new NmsPayloads.InstallSpell(id, level)); }
    public void uninstall(ResourceLocation id) { toServer(new NmsPayloads.Uninstall(id)); }
    public void setLevel(ResourceLocation id, int level) { toServer(new NmsPayloads.SetLevel(id, level)); }
    public void learn(int slot, ResourceLocation id, int level) { toServer(new NmsPayloads.LearnSpell(slot, id, level)); }
    public void unlearn(ResourceLocation id) { toServer(new NmsPayloads.UnlearnSpell(id)); }

    /** Move the visible row {@code from} to insertion {@code gap}; optimistic local + server sync. */
    public void applyReorder(int from, int gap) {
        if (from < 0 || from >= rows.size()) return;
        List<ResourceLocation> ids = new ArrayList<>();
        for (Row r : rows) ids.add(r.id());
        ResourceLocation dragId = ids.remove(from);
        int insert = Math.max(0, Math.min(gap > from ? gap - 1 : gap, ids.size()));
        ids.add(insert, dragId);

        Map<ResourceLocation, InstalledEntry> byId = new HashMap<>();
        for (InstalledEntry e : NmsClientData.INSTALLED) byId.put(e.spellId(), e);
        List<InstalledEntry> out = new ArrayList<>();
        for (ResourceLocation id : ids) { InstalledEntry e = byId.get(id); if (e != null) out.add(e); }
        NmsClientData.INSTALLED = List.copyOf(out);

        toServer(new NmsPayloads.ReorderInstalled(ids));
    }
}
