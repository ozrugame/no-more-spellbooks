package com.nms.nomorespellbooks.network;

import com.nms.nomorespellbooks.Config;
import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.data.InstalledSpells;
import com.nms.nomorespellbooks.data.LearnedSpells;
import com.nms.nomorespellbooks.data.NmsAttachments;
import com.nms.nomorespellbooks.logic.InkRefund;
import com.nms.nomorespellbooks.logic.InstallRules;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class NmsServerHandler {
    private NmsServerHandler() {}

    public static void learn(NmsPayloads.LearnSpell p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            ItemStack stack = player.getInventory().getItem(p.slot());
            var info = IronsSpellsBridge.readScroll(stack);
            if (info == null || !info.spellId().equals(p.spellId()) || info.level() != p.level()) return;
            LearnedSpells learned = NmsAttachments.learned(player);
            if (!InstallRules.isScrollLearnable(learned.cap(p.spellId()), info.level())) return;
            learned.learn(p.spellId(), info.level());
            IronsSpellsBridge.markIronsLearned(player, p.spellId());
            if (Config.consumeScrollOnLearn()) stack.shrink(1);
            syncTo(player);
        });
    }

    public static void install(NmsPayloads.InstallSpell p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> applyInstall((ServerPlayer) ctx.player(), p.spellId(), p.level()));
    }

    public static void setLevel(NmsPayloads.SetLevel p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (NmsAttachments.installed(player).find(p.spellId()).isEmpty()) return;
            applyInstall(player, p.spellId(), p.level());
        });
    }

    public static void reorder(NmsPayloads.ReorderInstalled p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            NmsAttachments.installed(player).reorder(p.order());
            syncTo(player);
        });
    }

    public static void uninstall(NmsPayloads.Uninstall p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            NmsAttachments.installed(player).remove(p.spellId());
            syncTo(player);
        });
    }

    /** UI "Unlearn" button: forget one spell, then reconcile Iron's and re-sync. */
    public static void unlearn(NmsPayloads.UnlearnSpell p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            unlearnSpell(player, p.spellId());
            finishUnlearn(player);
        });
    }

    /** Abandon the running task, if any. Elapsed research is forfeit. */
    public static void cancelTask(NmsPayloads.CancelTask p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            var store = NmsAttachments.task(player);
            if (store.isEmpty()) return;
            store.clear();
            player.displayClientMessage(
                net.minecraft.network.chat.Component.translatable("message.nomorespellbooks.task_cancelled"), true);
            syncTo(player);
        });
    }

    // ---- mutators shared by the UI payloads and the commands (no sync; caller syncs) ----

    /**
     * Cheat-learn a spell outright (no scroll required) at {@code requestedLevel}, or the spell's
     * max level when {@code requestedLevel <= 0}. Returns true if this raised the learned cap.
     */
    public static boolean opLearn(ServerPlayer player, ResourceLocation id, int requestedLevel) {
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return false;
        int max = IronsSpellsBridge.spellMax(spell);
        int min = Math.max(1, IronsSpellsBridge.spellMin(spell));
        int level = requestedLevel <= 0 ? max : Math.max(min, Math.min(requestedLevel, max));
        LearnedSpells learned = NmsAttachments.learned(player);
        int before = learned.cap(id);
        learned.learn(id, level);
        IronsSpellsBridge.markIronsLearned(player, id);
        return level > before;
    }

    /**
     * Learn from learnable scrolls already in the player's inventory (the same rule as the codex
     * "Learn" button). When {@code onlyId} is null every learnable scroll is consumed; otherwise
     * only scrolls of that spell. Returns the number of scrolls learned.
     */
    public static int scrollLearn(ServerPlayer player, ResourceLocation onlyId) {
        int count = 0;
        LearnedSpells learned = NmsAttachments.learned(player);
        var inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            var info = IronsSpellsBridge.readScroll(stack);
            if (info == null) continue;
            if (onlyId != null && !info.spellId().equals(onlyId)) continue;
            if (!InstallRules.isScrollLearnable(learned.cap(info.spellId()), info.level())) continue;
            learned.learn(info.spellId(), info.level());
            IronsSpellsBridge.markIronsLearned(player, info.spellId());
            if (Config.consumeScrollOnLearn()) stack.shrink(1);
            count++;
        }
        return count;
    }

    /** Forget one spell (and remove it from the installed loadout). Returns true if it was learned. */
    public static boolean unlearnSpell(ServerPlayer player, ResourceLocation id) {
        LearnedSpells learned = NmsAttachments.learned(player);
        int cap = learned.cap(id);
        boolean had = cap > 0;
        if (had) refundInk(player, id, cap);
        learned.unlearn(id);
        NmsAttachments.installed(player).remove(id);
        return had;
    }

    /** Forget every spell and clear the installed loadout. Returns how many were learned. */
    public static int unlearnAllSpells(ServerPlayer player) {
        LearnedSpells learned = NmsAttachments.learned(player);
        var snapshot = learned.view(); // immutable copy: refund before clearing
        for (var e : snapshot.entrySet()) refundInk(player, e.getKey(), e.getValue());
        learned.clear();
        NmsAttachments.installed(player).clear();
        return snapshot.size();
    }

    /**
     * Give back one ink of the tier matching {@code spell.getRarity(halfLevel)}. Goes to the player
     * whose spell was unlearned, which for an op unlearning someone else is the target, not the
     * caller. {@code giveItemToPlayer} drops at the player's feet when the inventory is full, so a
     * full inventory never blocks an unlearn.
     */
    private static void refundInk(ServerPlayer player, ResourceLocation id, int learnedLevel) {
        if (!Config.refundInkOnUnlearn()) return;
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return;
        ItemStack ink = IronsSpellsBridge.inkForSpellAtLevel(spell, InkRefund.halfLevel(learnedLevel));
        if (ink == null || ink.isEmpty()) return;
        net.neoforged.neoforge.items.ItemHandlerHelper.giveItemToPlayer(player, ink);
    }

    /** After unlearning: bring Iron's learned set back in step with ours and re-sync the client. */
    public static void finishUnlearn(ServerPlayer player) {
        IronsSpellsBridge.reconcileIronsLearned(player, NmsAttachments.learned(player).ids());
        syncTo(player);
    }

    private static void applyInstall(ServerPlayer player, ResourceLocation id, int requested) {
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return;
        LearnedSpells learned = NmsAttachments.learned(player);
        int cap = learned.cap(id);
        if (!InstallRules.canInstall(cap)) return;
        InstalledSpells installed = NmsAttachments.installed(player);
        int max = Config.maxInstalledSpells();
        // Enforce the installed-loadout cap, but always allow updating a spell already installed.
        if (max > 0 && installed.find(id).isEmpty() && installed.entries().size() >= max) return;
        int level = InstallRules.clampLevel(requested, IronsSpellsBridge.spellMin(spell),
            IronsSpellsBridge.spellMax(spell), cap);
        installed.put(id, level);
        syncTo(player);
    }

    public static void syncTo(ServerPlayer player) {
        LearnedSpells l = NmsAttachments.learned(player);
        InstalledSpells in = NmsAttachments.installed(player);
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncLearned(l.view()));
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncInstalled(in.entries()));
        // Casting works via SpellSelectionHandler (installed spells are injected into Iron's spell
        // selection), so no virtual spellbook / Curios slot is needed here — matching the 1.20.1 build.
    }
}
