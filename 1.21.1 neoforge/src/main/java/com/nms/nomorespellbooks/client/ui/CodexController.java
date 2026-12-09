package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.data.SpellTask;
import com.nms.nomorespellbooks.logic.DropRules;
import com.nms.nomorespellbooks.logic.InstallRules;
import com.nms.nomorespellbooks.logic.SlotCost;
import com.nms.nomorespellbooks.logic.TeachRules;
import com.nms.nomorespellbooks.network.NmsPayloads;
import com.nms.nomorespellbooks.world.NmsAttributes;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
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

    public enum Tab { INSTALLED, LEARNED, LEARN, TEACH }

    /**
     * A flattened, filtered spell row ready to draw.
     *
     * @param locked spell needs an unlock (Eldritch research or an addon's equivalent) the player has
     *               not earned, so it cannot be learned yet
     * @param ticks  research cost of this row's action in ticks, 0 when the action is instant
     */
    public record Row(ResourceLocation id, AbstractSpell spell, String name, String detail,
                      int level, int min, int max, int cap, int inventorySlot,
                      boolean locked, int ticks) {}

    private Tab tab = Tab.INSTALLED;
    private final List<Row> rows = new ArrayList<>();

    /** Per-spell level the player has dialled in on the Teach tab; defaults to their own cap. */
    private final Map<ResourceLocation, Integer> teachLevels = new HashMap<>();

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
            case TEACH -> buildTeach(q, player);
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
                e.level(), min, max, cap, -1, false, 0));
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
            int ticks = NmsClientData.installTicksFor();
            String detail = "max Lv " + effCap + (ticks > 0 ? "  ·  install " + formatTicks(ticks) : "");
            rows.add(new Row(id, spell, name, detail, chosenLevel(id, min, max, cap), min, max, cap, -1, false, ticks));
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
            // Locked spells stay listed rather than vanishing, so holding an Eldritch scroll you have
            // not researched yet reads as "not yet" instead of "this scroll does nothing".
            boolean locked = IronsSpellsBridge.isLockedFor(spell, player);
            int ticks = locked ? 0 : NmsClientData.learnTicksFor(info.spellId(), info.level());
            String detail = locked
                ? "Locked · research required"
                : "Scroll Lv " + info.level() + (ticks > 0 ? "  ·  " + formatTicks(ticks) : "");
            rows.add(new Row(info.spellId(), spell, name, detail,
                info.level(), 0, 0, 0, slot, locked, ticks));
        }
    }

    /** Ticks as {@code m:ss} (or {@code Ns} under a minute), matching the server's chat messages. */
    public static String formatTicks(int ticks) {
        int seconds = Math.max(0, ticks) / 20;
        return seconds < 60 ? seconds + "s" : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private void buildTeach(String q, Player player) {
        for (Map.Entry<ResourceLocation, Integer> le : NmsClientData.LEARNED.entrySet()) {
            ResourceLocation id = le.getKey();
            AbstractSpell spell = IronsSpellsBridge.spell(id);
            if (spell == null) continue;
            int cap = le.getValue();
            int min = Math.max(1, IronsSpellsBridge.spellMin(spell));
            int max = IronsSpellsBridge.spellMax(spell);
            int hi = Math.min(max, cap);
            String name = nameOf(spell, id, player);
            if (!matches(q, name)) continue;
            int level = teachLevel(id, min, hi);
            int ticks = NmsClientData.learnTicksFor(id, level);
            String detail = "Teach Lv " + level + " / " + hi
                + (ticks > 0 ? "  ·  " + formatTicks(ticks) : "");
            rows.add(new Row(id, spell, name, detail, level, min, max, cap, -1, false, ticks));
        }
        appendSessionRow(player);
    }

    /**
     * A running TEACH/STUDY session always gets a row on this tab, even for a learner who does not
     * know the spell yet and so has no row from the loop above. Without this the learner's session
     * would render on no surface at all: no HUD exists, and the codex rows are the only place
     * {@link NmsClientData#task} is drawn. Not filtered by the search query, so a stray search term
     * can never hide a player's only Cancel button.
     */
    private void appendSessionRow(Player player) {
        SpellTask task = NmsClientData.task;
        if (task == null || !task.isSession()) return;
        ResourceLocation id = task.spellId();
        for (Row r : rows) if (r.id().equals(id)) return; // teacher already has a row from LEARNED
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return;
        String name = nameOf(spell, id, player);
        int min = Math.max(1, IronsSpellsBridge.spellMin(spell));
        int max = IronsSpellsBridge.spellMax(spell);
        int cap = NmsClientData.LEARNED.getOrDefault(id, 0);
        String detail = name + "  ·  " + (task.totalTicks() > 0
            ? formatTicks(task.totalTicks()) : "instant");
        rows.add(new Row(id, spell, name, detail, task.level(), min, max, cap, -1, false, task.totalTicks()));
    }

    /** The level to teach {@code id} at, clamped into {@code [lo, hi]}; defaults to the cap. */
    public int teachLevel(ResourceLocation id, int lo, int hi) {
        int v = teachLevels.getOrDefault(id, hi);
        return Math.max(lo, Math.min(v, hi));
    }

    public void setTeachLevel(ResourceLocation id, int level) { teachLevels.put(id, level); }

    /** Tabs to draw: the Teach tab is hidden entirely on a world that disabled teaching. */
    public static Tab[] visibleTabs() {
        return NmsClientData.teachEnabled
            ? new Tab[]{Tab.INSTALLED, Tab.LEARNED, Tab.LEARN, Tab.TEACH}
            : new Tab[]{Tab.INSTALLED, Tab.LEARNED, Tab.LEARN};
    }

    /** Re-selects {@code keep} after a refresh, falling back to the first tab when it is no longer shown. */
    public void restoreTab(Tab keep) { this.tab = TeachRules.keepIfShown(keep, visibleTabs()); }

    public static String tabLabel(Tab tab) {
        return switch (tab) {
            case INSTALLED -> "Installed";
            case LEARNED -> "Learned";
            case LEARN -> "Learn";
            case TEACH -> "Teach";
        };
    }

    /** The row's in-progress task, or null when this row is not what the player is researching. */
    public static SpellTask taskFor(Row row, Tab tab) {
        SpellTask t = NmsClientData.task;
        if (t == null || !t.spellId().equals(row.id())) return null;
        return switch (tab) {
            // Two scrolls of one spell are two icons; only the scroll being studied is in progress.
            case LEARN -> t.kind() == SpellTask.Kind.LEARN && t.slot() == row.inventorySlot() ? t : null;
            case TEACH -> t.isSession() ? t : null;
            case INSTALLED, LEARNED -> t.kind() == SpellTask.Kind.INSTALL ? t : null;
        };
    }

    /** True when a task is running, so other learn/install buttons should read as unavailable. */
    public static boolean busy() { return NmsClientData.task != null; }

    // ---- slots, chosen levels, teaching lock -----------------------------

    public static boolean slotsEnabled() { return NmsClientData.slotsEnabled; }

    /** The local player's slot budget (meaningful only while slots are enabled). */
    public static int slotBudget() {
        Player p = Minecraft.getInstance().player;
        return p == null ? 0 : SlotCost.budget(p.getAttributeValue(NmsAttributes.SPELL_SLOTS));
    }

    public static int costOf(ResourceLocation id, int level) { return NmsClientData.costs.costAt(id, level); }

    /**
     * Slots the loadout takes, plus a timed install still running, leaving out {@code exclude} — the
     * same count the server uses.
     */
    public static int slotsUsed(@Nullable ResourceLocation exclude) {
        int used = 0;
        for (InstalledEntry e : NmsClientData.INSTALLED)
            if (!e.spellId().equals(exclude)) used += costOf(e.spellId(), e.level());
        SpellTask t = NmsClientData.task;
        if (t != null && t.kind() == SpellTask.Kind.INSTALL && !t.spellId().equals(exclude))
            used += costOf(t.spellId(), t.level());
        return used;
    }

    /** Whether installing {@code id} at {@code level} fits the slot budget. */
    public static boolean fitsInstall(ResourceLocation id, int level) {
        return SlotCost.fitsInstall(slotsEnabled(), slotBudget(), slotsUsed(id), costOf(id, level));
    }

    /** Whether an installed spell may move from {@code oldLevel} to {@code newLevel}. */
    public static boolean fitsLevelChange(ResourceLocation id, int oldLevel, int newLevel) {
        return SlotCost.fitsLevelChange(slotsEnabled(), slotBudget(), slotsUsed(null),
            costOf(id, oldLevel), costOf(id, newLevel));
    }

    /** The saved level for a learned spell, clamped; the effective cap when none is saved. */
    public static int chosenLevel(ResourceLocation id, int min, int max, int cap) {
        return InstallRules.installLevel(NmsClientData.CHOSEN.get(id), min, max, cap);
    }

    public void setChosenLevel(ResourceLocation id, int level) {
        NmsClientData.CHOSEN.put(id, level);
        toServer(new NmsPayloads.SetChosenLevel(id, level));
    }

    /** A teaching session is blocking every codex action except Cancel. */
    public static boolean locked() {
        SpellTask t = NmsClientData.task;
        return t != null && t.isSession() && NmsClientData.teachLocksCodex;
    }

    public static DropRules.Source sourceOf(Tab tab) {
        return switch (tab) {
            case INSTALLED -> DropRules.Source.INSTALLED;
            case LEARNED -> DropRules.Source.LEARNED;
            case LEARN -> DropRules.Source.LEARN;
            case TEACH -> DropRules.Source.TEACH;
        };
    }

    public static DropRules.Target targetOf(Tab tab) {
        return switch (tab) {
            case INSTALLED -> DropRules.Target.TAB_INSTALLED;
            case LEARNED -> DropRules.Target.TAB_LEARNED;
            case LEARN -> DropRules.Target.TAB_LEARN;
            case TEACH -> DropRules.Target.TAB_TEACH;
        };
    }

    /**
     * Apply a drop of {@code row} (at {@code index} in the current rows) onto {@code target}.
     * Returns the reason when the drop is refused here (shown in the codex footer), otherwise null —
     * also when the drop simply does nothing. The server re-checks everything.
     */
    @Nullable
    public Component drop(Row row, int index, DropRules.Target target, boolean searching, int gap) {
        DropRules.Action action = DropRules.of(sourceOf(tab), target, searching);
        if (action == DropRules.Action.NONE) return null;
        if (locked()) return Component.translatable("message.nomorespellbooks.teach_session_locked");
        switch (action) {
            case REORDER -> applyReorder(index, gap);
            case UNINSTALL -> uninstall(row.id());
            case INSTALL -> {
                SpellTask running = NmsClientData.task;
                if (running != null) return busyMessage(running);
                if (!fitsInstall(row.id(), row.level())) {
                    int cost = costOf(row.id(), row.level());
                    return Component.translatable("message.nomorespellbooks.slots_full",
                        cost, Math.max(0, slotBudget() - slotsUsed(row.id())));
                }
                install(row.id(), row.level());
            }
            case LEARN -> {
                SpellTask running = NmsClientData.task;
                if (running != null) return busyMessage(running);
                if (row.locked()) return IronsSpellsBridge.lockedMessage(row.spell());
                learn(row.inventorySlot(), row.id(), row.level());
            }
            default -> { }
        }
        return null;
    }

    private static Component busyMessage(SpellTask running) {
        if (running.isSwap()) {
            String name = running.slot() >= 0 && running.slot() < presets().size()
                ? presets().get(running.slot()).name() : "preset";
            return Component.translatable("message.nomorespellbooks.task_busy", name);
        }
        AbstractSpell spell = IronsSpellsBridge.spell(running.spellId());
        return Component.translatable("message.nomorespellbooks.task_busy",
            spell != null ? spell.getDisplayName(Minecraft.getInstance().player) : Component.literal(running.spellId().toString()));
    }

    // ---- presets --------------------------------------------------------

    public static List<com.nms.nomorespellbooks.data.SpellPresets.Preset> presets() { return NmsClientData.PRESETS; }

    public static int activePreset() { return NmsClientData.activePreset; }

    /**
     * Why swapping to preset {@code index} would be refused right now, or null when it would go
     * ahead — the same checks the server makes, so the quick list can grey a name in advance.
     */
    @Nullable
    public static Component swapRefusal(int index) {
        var all = presets();
        if (index < 0 || index >= all.size()) return Component.empty();
        if (locked()) return Component.translatable("message.nomorespellbooks.teach_session_locked");
        SpellTask running = NmsClientData.task;
        if (running != null) return running.isSwap()
            ? Component.translatable("message.nomorespellbooks.preset_refused_swap_running")
            : busyMessage(running);
        var preset = all.get(index);
        Player player = Minecraft.getInstance().player;
        int cost = 0, applied = 0;
        for (InstalledEntry e : preset.entries()) {
            AbstractSpell spell = IronsSpellsBridge.spell(e.spellId());
            int cap = NmsClientData.LEARNED.getOrDefault(e.spellId(), 0);
            if (spell == null || !InstallRules.canInstall(cap) || IronsSpellsBridge.isLockedFor(spell, player)) continue;
            int level = InstallRules.clampLevel(e.level(), IronsSpellsBridge.spellMin(spell), IronsSpellsBridge.spellMax(spell), cap);
            cost += costOf(e.spellId(), level);
            applied++;
        }
        if (applied == 0) return Component.translatable("message.nomorespellbooks.preset_refused_nothing", preset.name());
        if (!SlotCost.fitsInstall(slotsEnabled(), slotBudget(), 0, cost))
            return Component.translatable("message.nomorespellbooks.preset_refused_slots", cost, slotBudget());
        return null;
    }

    public void swapPreset(int index) { toServer(new NmsPayloads.SwapPreset(index)); }
    public void movePreset(int index, int delta) {
        toServer(new NmsPayloads.MovePreset(index, delta));
        editPresetsLocally(p -> p.move(index, delta));
    }
    /** {@code index} -1 saves the current loadout as a new preset. */
    public void savePreset(int index, String name) { toServer(new NmsPayloads.SavePreset(index, name)); }
    public void renamePreset(int index, String name) { toServer(new NmsPayloads.RenamePreset(index, name)); }
    public void deletePreset(int index) {
        toServer(new NmsPayloads.DeletePreset(index));
        editPresetsLocally(p -> p.remove(index));
    }

    /**
     * Apply a reorder or delete to the client's copy at once, the way the server will, and rebuild the
     * open screen — otherwise a click before the server's answer lands on whichever preset has moved
     * into that row. The server's next SyncPresets (also sent when it refuses) replaces this copy.
     */
    private static void editPresetsLocally(java.util.function.Consumer<com.nms.nomorespellbooks.data.SpellPresets> edit) {
        var local = new com.nms.nomorespellbooks.data.SpellPresets(NmsClientData.PRESETS, NmsClientData.activePreset);
        edit.accept(local);
        NmsClientData.PRESETS = local.list();
        NmsClientData.activePreset = local.active();
        if (Minecraft.getInstance().screen instanceof NmsRefreshable r) r.nmsRefresh();
    }

    // ---- actions --------------------------------------------------------

    public void toServer(CustomPacketPayload payload) { PacketDistributor.sendToServer(payload); }

    public void install(ResourceLocation id, int level) { toServer(new NmsPayloads.InstallSpell(id, level)); }
    public void uninstall(ResourceLocation id) { toServer(new NmsPayloads.Uninstall(id)); }
    public void setLevel(ResourceLocation id, int level) { toServer(new NmsPayloads.SetLevel(id, level)); }
    public void learn(int slot, ResourceLocation id, int level) { toServer(new NmsPayloads.LearnSpell(slot, id, level)); }
    public void unlearn(ResourceLocation id) { toServer(new NmsPayloads.UnlearnSpell(id)); }
    public void cancelTask() { toServer(new NmsPayloads.CancelTask()); }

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
