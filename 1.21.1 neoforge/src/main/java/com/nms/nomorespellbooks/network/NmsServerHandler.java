package com.nms.nomorespellbooks.network;

import com.nms.nomorespellbooks.Config;
import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.data.ActiveTask;
import com.nms.nomorespellbooks.data.InstalledSpells;
import com.nms.nomorespellbooks.data.LearnedSpells;
import com.nms.nomorespellbooks.data.NmsAttachments;
import com.nms.nomorespellbooks.data.SpellTask;
import com.nms.nomorespellbooks.data.SpellTimesReload;
import com.nms.nomorespellbooks.logic.InkRefund;
import com.nms.nomorespellbooks.logic.InstallRules;
import com.nms.nomorespellbooks.world.NmsGameRules;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;

public final class NmsServerHandler {
    private NmsServerHandler() {}

    public static void learn(NmsPayloads.LearnSpell p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            ItemStack stack = player.getInventory().getItem(p.slot());
            var info = IronsSpellsBridge.readScroll(stack);
            if (info == null || !info.spellId().equals(p.spellId()) || info.level() != p.level()) return;

            AbstractSpell spell = IronsSpellsBridge.spell(p.spellId());
            if (spell == null) return;

            // Spells behind an unlock (Eldritch research and any addon spell gated the same way) may
            // not be learned from a scroll until that unlock is earned, even though the scroll is valid.
            if (IronsSpellsBridge.isLockedFor(spell, player)) {
                refuse(player, IronsSpellsBridge.lockedMessage(spell));
                return;
            }

            LearnedSpells learned = NmsAttachments.learned(player);
            if (!InstallRules.isScrollLearnable(learned.cap(p.spellId()), info.level())) return;

            int ticks = learnTicks(player, p.spellId(), info.level());
            if (ticks > 0) {
                startTask(player, new SpellTask(SpellTask.Kind.LEARN, p.spellId(), info.level(), p.slot(), ticks, ticks));
            } else {
                finishLearn(player, p.slot(), p.spellId(), info.level());
                syncTo(player);
            }
        });
    }

    public static void install(NmsPayloads.InstallSpell p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> requestInstall((ServerPlayer) ctx.player(), p.spellId(), p.level()));
    }

    public static void setLevel(NmsPayloads.SetLevel p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (NmsAttachments.installed(player).find(p.spellId()).isEmpty()) return;
            // Already in the loadout: re-levelling is a tweak to an existing install, not a new one,
            // so it is never put behind the install timer.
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

    // Replaced by the real handlers in the teaching section.
    public static void teachRequest(NmsPayloads.TeachRequest p, IPayloadContext ctx) { ctx.enqueueWork(() -> {}); }
    public static void teachAnswer(NmsPayloads.TeachAnswer p, IPayloadContext ctx) { ctx.enqueueWork(() -> {}); }

    public static void cancelTask(NmsPayloads.CancelTask p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> cancelTask((ServerPlayer) ctx.player()));
    }

    // ---- timed learn / install tasks -------------------------------------

    /**
     * Total research ticks to learn {@code id} at {@code level} in this world: 0 when the
     * {@code nmsSpellLearnTakesTime} rule is off, otherwise the datapack table's value for the spell
     * falling back to the {@code nmsSpellLearnTimeTicks} / {@code ...PerLevel} rules.
     */
    private static int learnTicks(ServerPlayer player, ResourceLocation id, int level) {
        var world = player.level();
        if (!NmsGameRules.learnTakesTime(world)) return 0;
        return SpellTimesReload.active().learnTicks(id, level,
            NmsGameRules.learnTimeTicks(world), NmsGameRules.learnTimePerLevel(world));
    }

    /** Install ticks in this world, or 0 when {@code nmsSpellInstallTakesTime} is off. */
    private static int installTicks(ServerPlayer player) {
        var world = player.level();
        return NmsGameRules.installTakesTime(world) ? NmsGameRules.installTimeTicks(world) : 0;
    }

    /** Begin a task, refusing if one is already running (research is finished or abandoned, not queued). */
    private static void startTask(ServerPlayer player, SpellTask task) {
        ActiveTask store = NmsAttachments.task(player);
        SpellTask running = store.get();
        if (running != null) {
            refuse(player, Component.translatable("message.nomorespellbooks.task_busy",
                spellName(player, running.spellId())));
            return;
        }
        store.set(task);
        player.displayClientMessage(Component.translatable(
            task.kind() == SpellTask.Kind.LEARN
                ? "message.nomorespellbooks.learn_started"
                : "message.nomorespellbooks.install_started",
            spellName(player, task.spellId()), formatTicks(task.totalTicks())), true);
        syncTo(player);
    }

    /** Abandon the running task, if any. Elapsed research is forfeit. */
    public static void cancelTask(ServerPlayer player) {
        if (player == null) return;
        ActiveTask store = NmsAttachments.task(player);
        if (store.isEmpty()) return;
        store.clear();
        player.displayClientMessage(Component.translatable("message.nomorespellbooks.task_cancelled"), true);
        syncTo(player);
    }

    /**
     * Advance the player's task by one tick; called every server player tick. Aborts the task if its
     * preconditions have lapsed (the scroll was dropped, the spell became invalid), and finishes it
     * outright if the world's timing rule was switched off mid-research.
     */
    public static void tickTask(ServerPlayer player) {
        ActiveTask store = NmsAttachments.task(player);
        SpellTask task = store.get();
        if (task == null) return;

        if (!stillValid(player, task)) {
            store.clear();
            player.displayClientMessage(
                Component.translatable("message.nomorespellbooks.task_aborted",
                    spellName(player, task.spellId())), true);
            syncTo(player);
            return;
        }

        boolean timed = task.kind() == SpellTask.Kind.LEARN
            ? NmsGameRules.learnTakesTime(player.level())
            : NmsGameRules.installTakesTime(player.level());

        SpellTask next = timed ? task.withTicksLeft(task.ticksLeft() - 1) : task.withTicksLeft(0);
        if (!next.done()) {
            store.set(next);
            // Progress is animated client side from the last snapshot; a periodic resync keeps the two
            // in step without a packet every tick.
            if (next.ticksLeft() % 20 == 0) {
                PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncTask(Optional.of(next)));
            }
            return;
        }

        store.clear();
        if (task.kind() == SpellTask.Kind.LEARN) {
            finishLearn(player, task.slot(), task.spellId(), task.level());
        } else {
            applyInstall(player, task.spellId(), task.level());
        }
        player.displayClientMessage(Component.translatable(
            task.kind() == SpellTask.Kind.LEARN
                ? "message.nomorespellbooks.learn_finished"
                : "message.nomorespellbooks.install_finished",
            spellName(player, task.spellId())), true);
        syncTo(player);
    }

    /** Whether a running task's preconditions still hold. */
    private static boolean stillValid(ServerPlayer player, SpellTask task) {
        AbstractSpell spell = IronsSpellsBridge.spell(task.spellId());
        if (spell == null) return false;
        if (IronsSpellsBridge.isLockedFor(spell, player)) return false;

        if (task.kind() == SpellTask.Kind.LEARN) {
            // The scroll being studied has to stay put.
            if (task.slot() < 0 || task.slot() >= player.getInventory().getContainerSize()) return false;
            var info = IronsSpellsBridge.readScroll(player.getInventory().getItem(task.slot()));
            if (info == null || !info.spellId().equals(task.spellId()) || info.level() != task.level()) return false;
            return InstallRules.isScrollLearnable(NmsAttachments.learned(player).cap(task.spellId()), task.level());
        }
        return InstallRules.canInstall(NmsAttachments.learned(player).cap(task.spellId()));
    }

    /** Grant the spell and consume the scroll. Shared by the instant path and task completion. */
    private static void finishLearn(ServerPlayer player, int slot, ResourceLocation id, int level) {
        NmsAttachments.learned(player).learn(id, level);
        IronsSpellsBridge.markIronsLearned(player, id);
        if (Config.consumeScrollOnLearn()
            && slot >= 0 && slot < player.getInventory().getContainerSize()) {
            var info = IronsSpellsBridge.readScroll(player.getInventory().getItem(slot));
            if (info != null && info.spellId().equals(id)) player.getInventory().getItem(slot).shrink(1);
        }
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
     * "Learn" button, including the unlock gate). When {@code onlyId} is null every learnable scroll is
     * consumed; otherwise only scrolls of that spell. Returns the number of scrolls learned.
     *
     * <p>This is the non-op command path and it grants immediately, so it is refused outright while
     * {@code nmsSpellLearnTakesTime} is on — otherwise a player could sidestep their own world's
     * research time with a command. One task at a time has no sensible "learn every scroll" form
     * anyway, so those worlds route learning through the codex, which can show progress and cancel.</p>
     */
    public static int scrollLearn(ServerPlayer player, ResourceLocation onlyId) {
        if (NmsGameRules.learnTakesTime(player.level())) {
            refuse(player, Component.translatable("message.nomorespellbooks.use_codex"));
            return 0;
        }
        int count = 0;
        LearnedSpells learned = NmsAttachments.learned(player);
        var inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            var info = IronsSpellsBridge.readScroll(stack);
            if (info == null) continue;
            if (onlyId != null && !info.spellId().equals(onlyId)) continue;
            AbstractSpell spell = IronsSpellsBridge.spell(info.spellId());
            if (spell == null) continue;
            boolean locked = IronsSpellsBridge.isLockedFor(spell, player);
            if (!InstallRules.isLearnable(locked, learned.cap(info.spellId()), info.level())) {
                if (locked && onlyId != null) refuse(player, IronsSpellsBridge.lockedMessage(spell));
                continue;
            }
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

    /** Forget every spell, clear the installed loadout, and abandon any research. Returns how many were learned. */
    public static int unlearnAllSpells(ServerPlayer player) {
        LearnedSpells learned = NmsAttachments.learned(player);
        var snapshot = learned.view(); // immutable copy: refund before clearing
        for (var e : snapshot.entrySet()) refundInk(player, e.getKey(), e.getValue());
        learned.clear();
        NmsAttachments.installed(player).clear();
        NmsAttachments.task(player).clear();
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

    /**
     * Validate an install request and either apply it now or start the install timer. Rejections are
     * reported to the player rather than dropped silently, so a full loadout is not a mystery.
     */
    private static void requestInstall(ServerPlayer player, ResourceLocation id, int requested) {
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return;
        if (IronsSpellsBridge.isLockedFor(spell, player)) {
            refuse(player, IronsSpellsBridge.lockedMessage(spell));
            return;
        }
        LearnedSpells learned = NmsAttachments.learned(player);
        if (!InstallRules.canInstall(learned.cap(id))) return;

        InstalledSpells installed = NmsAttachments.installed(player);
        boolean already = installed.find(id).isPresent();
        int max = NmsGameRules.maxInstalled(player.level());
        if (!InstallRules.fitsInstallCap(max, installed.entries().size(), already)) {
            refuse(player, Component.translatable("message.nomorespellbooks.install_cap", max));
            return;
        }

        int ticks = already ? 0 : installTicks(player);
        if (ticks > 0) {
            int level = InstallRules.clampLevel(requested, IronsSpellsBridge.spellMin(spell),
                IronsSpellsBridge.spellMax(spell), learned.cap(id));
            startTask(player, new SpellTask(SpellTask.Kind.INSTALL, id, level, -1, ticks, ticks));
        } else {
            applyInstall(player, id, requested);
        }
    }

    /** Put the spell in the loadout now, re-checking the cap and level bounds. */
    private static void applyInstall(ServerPlayer player, ResourceLocation id, int requested) {
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return;
        LearnedSpells learned = NmsAttachments.learned(player);
        int cap = learned.cap(id);
        if (!InstallRules.canInstall(cap)) return;
        InstalledSpells installed = NmsAttachments.installed(player);
        boolean already = installed.find(id).isPresent();
        int max = NmsGameRules.maxInstalled(player.level());
        if (!InstallRules.fitsInstallCap(max, installed.entries().size(), already)) return;
        int level = InstallRules.clampLevel(requested, IronsSpellsBridge.spellMin(spell),
            IronsSpellsBridge.spellMax(spell), cap);
        installed.put(id, level);
        syncTo(player);
    }

    // ---- helpers ---------------------------------------------------------

    private static void refuse(ServerPlayer player, Component reason) {
        player.displayClientMessage(reason, true);
    }

    private static Component spellName(ServerPlayer player, ResourceLocation id) {
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return Component.literal(id.toString());
        try { return spell.getDisplayName(player); }
        catch (Throwable t) { return Component.literal(spell.getSpellName()); }
    }

    /** Ticks as {@code m:ss} (or {@code Ns} under a minute), for player-facing messages. */
    public static String formatTicks(int ticks) {
        int seconds = Math.max(0, ticks) / 20;
        return seconds < 60 ? seconds + "s"
            : String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    public static void syncTo(ServerPlayer player) {
        LearnedSpells l = NmsAttachments.learned(player);
        InstalledSpells in = NmsAttachments.installed(player);
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncLearned(l.view()));
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncInstalled(in.entries()));
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncTask(
            Optional.ofNullable(NmsAttachments.task(player).get())));
        // Casting works via SpellSelectionHandler (installed spells are injected into Iron's spell
        // selection), so no virtual spellbook / Curios slot is needed here — matching the 1.20.1 build.
    }
}
