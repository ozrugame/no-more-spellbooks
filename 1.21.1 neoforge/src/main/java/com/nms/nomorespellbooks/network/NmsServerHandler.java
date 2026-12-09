package com.nms.nomorespellbooks.network;

import com.nms.nomorespellbooks.Config;
import com.nms.nomorespellbooks.NoMoreSpellbooks;
import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.data.ActiveTask;
import com.nms.nomorespellbooks.data.ChosenLevels;
import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.data.InstalledSpells;
import com.nms.nomorespellbooks.data.LearnedSpells;
import com.nms.nomorespellbooks.data.NmsAttachments;
import com.nms.nomorespellbooks.data.SpellCosts;
import com.nms.nomorespellbooks.data.SpellCostsReload;
import com.nms.nomorespellbooks.data.SpellPresets;
import com.nms.nomorespellbooks.data.SpellTask;
import com.nms.nomorespellbooks.data.SpellTimesReload;
import com.nms.nomorespellbooks.data.TeachOffers;
import com.nms.nomorespellbooks.data.UnpaidLevels;
import com.nms.nomorespellbooks.logic.InkRefund;
import com.nms.nomorespellbooks.logic.InstallRules;
import com.nms.nomorespellbooks.logic.PaidLevels;
import com.nms.nomorespellbooks.logic.PresetRules;
import com.nms.nomorespellbooks.logic.SlotCost;
import com.nms.nomorespellbooks.logic.TeachRules;
import com.nms.nomorespellbooks.world.NmsAttributes;
import com.nms.nomorespellbooks.world.NmsGameRules;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class NmsServerHandler {
    private NmsServerHandler() {}

    public static void learn(NmsPayloads.LearnSpell p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (refuseIfLocked(player)) return;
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
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (refuseIfLocked(player)) return;
            requestInstall(player, p.spellId(), p.level());
        });
    }

    public static void setLevel(NmsPayloads.SetLevel p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (refuseIfLocked(player)) return;
            if (NmsAttachments.installed(player).find(p.spellId()).isEmpty()) return;
            // Already in the loadout: re-levelling is a tweak to an existing install, not a new one,
            // so it is never put behind the install timer.
            if (applyInstall(player, p.spellId(), p.level(), false)) {
                // Re-levelling an installed spell is the player picking a level: remember it for reinstalls.
                NmsAttachments.installed(player).find(p.spellId())
                    .ifPresent(e -> NmsAttachments.chosen(player).set(p.spellId(), e.level()));
                syncTo(player);
            }
        });
    }

    /** Remember the level a player picked for a learned spell, clamped into its range. */
    public static void setChosenLevel(NmsPayloads.SetChosenLevel p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (refuseIfLocked(player)) return;
            AbstractSpell spell = IronsSpellsBridge.spell(p.spellId());
            int cap = NmsAttachments.learned(player).cap(p.spellId());
            if (spell == null || !InstallRules.canInstall(cap)) return;
            NmsAttachments.chosen(player).set(p.spellId(), InstallRules.clampLevel(p.level(),
                IronsSpellsBridge.spellMin(spell), IronsSpellsBridge.spellMax(spell), cap));
            syncTo(player);
        });
    }

    public static void reorder(NmsPayloads.ReorderInstalled p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (refuseIfLocked(player)) return;
            NmsAttachments.installed(player).reorder(p.order());
            syncTo(player);
        });
    }

    public static void uninstall(NmsPayloads.Uninstall p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (refuseIfLocked(player)) return;
            NmsAttachments.installed(player).remove(p.spellId());
            syncTo(player);
        });
    }

    /** UI "Unlearn" button: forget one spell, then reconcile Iron's and re-sync. */
    public static void unlearn(NmsPayloads.UnlearnSpell p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (refuseIfLocked(player)) return;
            if (!Config.allowUnlearn()) {
                refuse(player, Component.translatable("message.nomorespellbooks.unlearn_disabled"));
                return;
            }
            unlearnSpell(player, p.spellId());
            finishUnlearn(player);
        });
    }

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
                taskName(player, running)));
            return;
        }
        store.set(task);
        player.displayClientMessage(Component.translatable(
            switch (task.kind()) {
                case LEARN -> "message.nomorespellbooks.learn_started";
                case SWAP -> "message.nomorespellbooks.preset_swap_started";
                default -> "message.nomorespellbooks.install_started";
            },
            taskName(player, task), formatTicks(task.totalTicks())), true);
        syncTo(player);
    }

    /**
     * Clear the other half of a teaching session and tell that player. Called whenever one side ends:
     * cancelled, aborted, or logged out. Safe for solo tasks (they have no partner).
     */
    static void endSession(ServerPlayer player, @Nullable SpellTask task) {
        if (task == null || !task.isSession()) return;
        ServerPlayer other = partner(player, task);
        if (other == null) return;
        SpellTask theirs = NmsAttachments.task(other).get();
        if (theirs == null || !theirs.isSession()) return;
        if (theirs.partner() == null || !theirs.partner().equals(player.getUUID())) return;
        NmsAttachments.task(other).clear();
        other.displayClientMessage(
            Component.translatable("message.nomorespellbooks.teach_interrupted"), true);
        syncTo(other);
    }

    /** Abandon the running task, if any. Elapsed research is forfeit. */
    public static void cancelTask(ServerPlayer player) {
        if (player == null) return;
        ActiveTask store = NmsAttachments.task(player);
        SpellTask task = store.get();
        if (task == null) return;
        store.clear();
        endSession(player, task);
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
            endSession(player, task);
            player.displayClientMessage(
                Component.translatable("message.nomorespellbooks.task_aborted",
                    taskName(player, task)), true);
            syncTo(player);
            return;
        }

        // Teaching is timed by the same rule as learning from a scroll.
        boolean timed = switch (task.kind()) {
            case LEARN, TEACH, STUDY -> NmsGameRules.learnTakesTime(player.level());
            case INSTALL -> NmsGameRules.installTakesTime(player.level());
            case SWAP -> NmsGameRules.installTakesTime(player.level())
                && NmsGameRules.presetSwapTakesTime(player.level());
        };

        SpellTask next = timed ? task.withTicksLeft(task.ticksLeft() - 1) : task.withTicksLeft(0);
        if (next.done() && task.kind() == SpellTask.Kind.TEACH) {
            // Only the learner's STUDY task completes a teaching; hold the mirror at zero until it does.
            store.set(next);
            return;
        }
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
        if (task.kind() == SpellTask.Kind.STUDY) {
            ServerPlayer teacher = partner(player, task);
            if (teacher == null) {
                player.displayClientMessage(Component.translatable(
                    "message.nomorespellbooks.teach_interrupted"), true);
                syncTo(player);
                return;
            }
            finishTeach(teacher, player, task.spellId(), task.level());
            return;
        }
        if (task.isSwap()) {
            applySwap(player, task.slot(), true);
            return;
        }
        if (task.kind() == SpellTask.Kind.LEARN) {
            finishLearn(player, task.slot(), task.spellId(), task.level());
        } else if (!applyInstall(player, task.spellId(), task.level(), true)) {
            // The slot budget changed while the timer ran (an item came off, costs were reloaded).
            syncTo(player);
            return;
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
        // A swap's spellId is a placeholder; it stays valid while its preset exists.
        if (task.isSwap()) return NmsAttachments.presets(player).get(task.slot()).isPresent();
        AbstractSpell spell = IronsSpellsBridge.spell(task.spellId());
        if (spell == null) return false;
        if (IronsSpellsBridge.isLockedFor(spell, player)) return false;

        if (task.isSession()) {
            ServerPlayer other = partner(player, task);
            if (other == null) return false;
            // The partner must still be holding the opposite half of this exact session.
            SpellTask theirs = NmsAttachments.task(other).get();
            if (theirs == null || !theirs.isSession()) return false;
            if (theirs.kind() == task.kind()) return false;
            if (!theirs.spellId().equals(task.spellId())) return false;
            if (theirs.partner() == null || !theirs.partner().equals(player.getUUID())) return false;

            ServerPlayer teacher = task.kind() == SpellTask.Kind.TEACH ? player : other;
            ServerPlayer learner = task.kind() == SpellTask.Kind.TEACH ? other : player;
            return teachStillPossible(teacher, learner, task.spellId(), task.level());
        }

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
        learnPaid(player, id, level);
        IronsSpellsBridge.markIronsLearned(player, id);
        if (Config.consumeScrollOnLearn()
            && slot >= 0 && slot < player.getInventory().getContainerSize()) {
            var info = IronsSpellsBridge.readScroll(player.getInventory().getItem(slot));
            if (info != null && info.spellId().equals(id)) player.getInventory().getItem(slot).shrink(1);
        }
    }

    // ---- teaching --------------------------------------------------------

    /**
     * A teacher's offer to teach one spell to a nearby player. Every rejection is reported to the
     * teacher rather than dropped, so a refused offer is never a mystery. Success stores a
     * short-lived offer and sends the prompt to the learner; nothing is granted until they accept.
     */
    public static void teachRequest(NmsPayloads.TeachRequest p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> teachRequest(p, (ServerPlayer) ctx.player()));
    }

    static void teachRequest(NmsPayloads.TeachRequest p, ServerPlayer teacher) {
        if (teacher == null) return;
        if (refuseIfLocked(teacher)) return;
        if (!NmsGameRules.teachEnabled(teacher.level())) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_disabled"));
            return;
        }
        AbstractSpell spell = IronsSpellsBridge.spell(p.spellId());
        if (spell == null) return;

        MinecraftServer server = teacher.getServer();
        ServerPlayer learner = server == null ? null : server.getPlayerList().getPlayer(p.target());
        if (learner == null || learner == teacher || learner.level() != teacher.level()) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_no_target"));
            return;
        }
        long now = teacher.level().getGameTime();
        if (TeachOffers.isDeclineCoolingDown(teacher.getUUID(), learner.getUUID(), now)) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_cooldown", nameOf(learner)));
            return;
        }
        if (!TeachRules.inRange(teacher.distanceToSqr(learner), NmsGameRules.teachRange(teacher.level()))) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_too_far", nameOf(learner)));
            return;
        }

        int teacherCap = NmsAttachments.learned(teacher).cap(p.spellId());
        if (teacherCap <= 0) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_not_known"));
            return;
        }
        int level = TeachRules.clampTeachLevel(p.level(), IronsSpellsBridge.spellMin(spell),
            IronsSpellsBridge.spellMax(spell), teacherCap);
        if (!TeachRules.canTeach(teacherCap, NmsAttachments.learned(learner).cap(p.spellId()), level)) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_knows_already", nameOf(learner)));
            return;
        }
        // The learner's own unlock gate applies: knowing a spell does not let you hand someone else
        // an Eldritch spell they have not researched.
        if (IronsSpellsBridge.isLockedFor(spell, learner)) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_locked", nameOf(learner)));
            return;
        }
        if (!NmsAttachments.task(teacher).isEmpty() || !NmsAttachments.task(learner).isEmpty()) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_busy", nameOf(learner)));
            return;
        }

        if (TeachOffers.hasPending(learner.getUUID(), now)) {
            refuse(teacher, Component.translatable("message.nomorespellbooks.teach_pending", nameOf(learner)));
            return;
        }

        TeachOffers.put(learner.getUUID(),
            new TeachOffers.Offer(teacher.getUUID(), p.spellId(), level, now + TeachOffers.TTL_TICKS));
        PacketDistributor.sendToPlayer(learner, new NmsPayloads.TeachOffer(teacher.getUUID(), nameOf(teacher),
            p.spellId(), level, learnTicks(teacher, p.spellId(), level)));
        inform(teacher, Component.translatable("message.nomorespellbooks.teach_offer_sent", nameOf(learner)));
    }

    /**
     * The learner's answer. Accepting re-runs the whole validation — the pair may have walked apart
     * or started other research while the prompt was up — then either grants outright or starts the
     * paired STUDY/TEACH tasks.
     */
    public static void teachAnswer(NmsPayloads.TeachAnswer p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> teachAnswer(p, (ServerPlayer) ctx.player()));
    }

    static void teachAnswer(NmsPayloads.TeachAnswer p, ServerPlayer learner) {
        if (learner == null) return;
        TeachOffers.Offer offer = TeachOffers.take(learner.getUUID(), learner.level().getGameTime());
        if (offer == null) {
            // Already answered, or lapsed. The client's own TTL starts when the offer packet
            // arrives, strictly later than the server's, so a late Accept can land here too.
            inform(learner, Component.translatable("message.nomorespellbooks.teach_offer_expired"));
            return;
        }

        MinecraftServer server = learner.getServer();
        ServerPlayer teacher = server == null ? null : server.getPlayerList().getPlayer(offer.teacher());

        if (!p.accept()) {
            TeachOffers.recordDecline(offer.teacher(), learner.getUUID(), learner.level().getGameTime());
            if (teacher != null)
                inform(teacher, Component.translatable("message.nomorespellbooks.teach_declined", nameOf(learner)));
            return;
        }
        if (teacher == null) {
            inform(learner, Component.translatable("message.nomorespellbooks.teach_partner_gone"));
            return;
        }
        // Checked here rather than inside teachStillPossible: Task 7 reuses teachStillPossible from
        // stillValid to validate a RUNNING session every tick, where both players legitimately DO have
        // a task (the two halves of the session itself) — a busy check there would abort on tick one.
        if (!NmsAttachments.task(teacher).isEmpty() || !NmsAttachments.task(learner).isEmpty()) {
            inform(learner, Component.translatable("message.nomorespellbooks.teach_busy", nameOf(teacher)));
            inform(teacher, Component.translatable("message.nomorespellbooks.teach_busy", nameOf(learner)));
            return;
        }
        if (!teachStillPossible(teacher, learner, offer.spellId(), offer.level())) {
            inform(learner, Component.translatable("message.nomorespellbooks.teach_partner_gone"));
            inform(teacher, Component.translatable("message.nomorespellbooks.teach_partner_gone"));
            return;
        }

        int ticks = learnTicks(teacher, offer.spellId(), offer.level());
        if (ticks <= 0) {
            finishTeach(teacher, learner, offer.spellId(), offer.level());
            return;
        }

        NmsAttachments.task(learner).set(new SpellTask(SpellTask.Kind.STUDY, offer.spellId(),
            offer.level(), -1, ticks, ticks, teacher.getUUID()));
        NmsAttachments.task(teacher).set(new SpellTask(SpellTask.Kind.TEACH, offer.spellId(),
            offer.level(), -1, ticks, ticks, learner.getUUID()));
        inform(learner, Component.translatable("message.nomorespellbooks.teach_started_learner",
            spellName(learner, offer.spellId()), nameOf(teacher), formatTicks(ticks)));
        inform(teacher, Component.translatable("message.nomorespellbooks.teach_started_teacher",
            spellName(teacher, offer.spellId()), nameOf(learner), formatTicks(ticks)));
        syncTo(learner);
        syncTo(teacher);
    }

    /** Every precondition a teaching needs, checked from scratch. Used on accept and on every tick. */
    static boolean teachStillPossible(ServerPlayer teacher, ServerPlayer learner,
                                      ResourceLocation id, int level) {
        if (!NmsGameRules.teachEnabled(teacher.level())) return false;
        // A dead player is still in the player list and still ticking until they respawn.
        if (!teacher.isAlive() || !learner.isAlive()) return false;
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return false;
        if (learner.level() != teacher.level()) return false;
        if (!TeachRules.inRange(teacher.distanceToSqr(learner), NmsGameRules.teachRange(teacher.level()))) return false;
        if (IronsSpellsBridge.isLockedFor(spell, learner)) return false;
        return TeachRules.canTeach(NmsAttachments.learned(teacher).cap(id),
            NmsAttachments.learned(learner).cap(id), level);
    }

    /** Logout: drop this player's offers and end any teaching session they were half of. */
    public static void onLogout(ServerPlayer player) {
        if (player == null) return;
        TeachOffers.forget(player.getUUID());
        endSessionOf(player);
    }

    /**
     * Death ends a teaching session for both players, as logout does. Without this the lesson kept
     * counting down while the teacher lay dead, and the session task survived into the respawn
     * because the task attachment is copied on death.
     */
    public static void onDeath(ServerPlayer player) {
        if (player == null) return;
        if (endSessionOf(player)) syncTo(player);
    }

    /** Clear this player's half of a teaching session, if any, and tell the partner. */
    private static boolean endSessionOf(ServerPlayer player) {
        SpellTask task = NmsAttachments.task(player).get();
        if (task == null || !task.isSession()) return false;
        NmsAttachments.task(player).clear();
        endSession(player, task);
        return true;
    }

    /** Grant the taught spell, end both halves of the session, and tell both players. */
    static void finishTeach(ServerPlayer teacher, ServerPlayer learner, ResourceLocation id, int level) {
        learnTaught(learner, id, level);
        IronsSpellsBridge.markIronsLearned(learner, id);
        NmsAttachments.task(learner).clear();
        NmsAttachments.task(teacher).clear();
        inform(learner, Component.translatable("message.nomorespellbooks.teach_finished_learner",
            spellName(learner, id), nameOf(teacher)));
        inform(teacher, Component.translatable("message.nomorespellbooks.teach_finished_teacher",
            spellName(teacher, id), nameOf(learner)));
        syncTo(learner);
        syncTo(teacher);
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
        learnPaid(player, id, level);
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
            learnPaid(player, info.spellId(), info.level());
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
        UnpaidLevels unpaid = NmsAttachments.unpaid(player);
        int paid = PaidLevels.paid(unpaid.get(id), cap);
        if (had && paid > 0) refundInk(player, id, paid);
        unpaid.set(id, null);
        NmsAttachments.chosen(player).remove(id);
        learned.unlearn(id);
        NmsAttachments.installed(player).remove(id);
        return had;
    }

    /** Forget every spell, clear the installed loadout, and abandon any research. Returns how many were learned. */
    public static int unlearnAllSpells(ServerPlayer player) {
        LearnedSpells learned = NmsAttachments.learned(player);
        var snapshot = learned.view(); // immutable copy: refund before clearing
        UnpaidLevels unpaid = NmsAttachments.unpaid(player);
        for (var e : snapshot.entrySet()) {
            int paid = PaidLevels.paid(unpaid.get(e.getKey()), e.getValue());
            if (paid > 0) refundInk(player, e.getKey(), paid);
        }
        unpaid.clear();
        NmsAttachments.chosen(player).clear();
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
    /** Learn by a paid route (a scroll, or an op command) and keep the ink guard's record in step. */
    private static void learnPaid(ServerPlayer player, ResourceLocation id, int level) {
        LearnedSpells learned = NmsAttachments.learned(player);
        UnpaidLevels unpaid = NmsAttachments.unpaid(player);
        int before = learned.cap(id);
        learned.learn(id, level);
        unpaid.set(id, PaidLevels.afterPaidLearn(unpaid.get(id), before, level, learned.cap(id)));
    }

    /** Learn by being taught, which is free, so the taught levels never refund ink on unlearn. */
    private static void learnTaught(ServerPlayer learner, ResourceLocation id, int level) {
        LearnedSpells learned = NmsAttachments.learned(learner);
        UnpaidLevels unpaid = NmsAttachments.unpaid(learner);
        int before = learned.cap(id);
        learned.learn(id, level);
        unpaid.set(id, PaidLevels.afterTaught(unpaid.get(id), before, learned.cap(id)));
    }

    private static void refundInk(ServerPlayer player, ResourceLocation id, int paidLevel) {
        if (!Config.refundInkOnUnlearn()) return;
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return;
        ItemStack ink = IronsSpellsBridge.inkForSpellAtLevel(spell, InkRefund.halfLevel(paidLevel));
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
        Integer chosen = NmsAttachments.chosen(player).get(id);
        int level = InstallRules.installLevel(chosen != null ? chosen : requested,
            IronsSpellsBridge.spellMin(spell), IronsSpellsBridge.spellMax(spell), learned.cap(id));

        int ticks = already ? 0 : installTicks(player);
        if (ticks > 0) {
            int cost = SpellCostsReload.active().costAt(id, level);
            int used = slotsUsed(player, id);
            if (!SlotCost.fitsInstall(Config.enableSpellSlots(), slotBudget(player), used, cost)) {
                refuseSlots(player, cost, used);
                return;
            }
            startTask(player, new SpellTask(SpellTask.Kind.INSTALL, id, level, -1, ticks, ticks));
        } else {
            applyInstall(player, id, level, false);
        }
    }

    /**
     * Put the spell in the loadout now (or change an installed spell's level), re-checking the level
     * bounds and the slot budget. Returns false when nothing changed.
     *
     * @param finishing a timed install is completing, so a slot refusal reads as a cancellation
     */
    private static boolean applyInstall(ServerPlayer player, ResourceLocation id, int requested, boolean finishing) {
        AbstractSpell spell = IronsSpellsBridge.spell(id);
        if (spell == null) return false;
        LearnedSpells learned = NmsAttachments.learned(player);
        int cap = learned.cap(id);
        if (!InstallRules.canInstall(cap)) return false;
        InstalledSpells installed = NmsAttachments.installed(player);
        int level = InstallRules.clampLevel(requested, IronsSpellsBridge.spellMin(spell),
            IronsSpellsBridge.spellMax(spell), cap);

        SpellCosts costs = SpellCostsReload.active();
        int newCost = costs.costAt(id, level);
        int budget = slotBudget(player);
        boolean enabled = Config.enableSpellSlots();
        var current = installed.find(id);
        boolean fits;
        int used;
        if (current.isPresent()) {
            used = slotsUsed(player, null);
            fits = SlotCost.fitsLevelChange(enabled, budget, used, costs.costAt(id, current.get().level()), newCost);
        } else {
            used = slotsUsed(player, id);
            fits = SlotCost.fitsInstall(enabled, budget, used, newCost);
        }
        if (!fits) {
            if (finishing) {
                refuse(player, Component.translatable("message.nomorespellbooks.install_cancelled_slots",
                    spellName(player, id)));
            } else {
                refuseSlots(player, newCost, used);
            }
            return false;
        }

        installed.put(id, level);
        syncTo(player);
        return true;
    }

    // ---- loadout presets ---------------------------------------------------

    public static void savePreset(NmsPayloads.SavePreset p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (refusePresetEdit(player)) return;
            List<InstalledEntry> loadout = NmsAttachments.installed(player).entries();
            if (loadout.isEmpty()) { refuse(player, Component.translatable("message.nomorespellbooks.preset_refused_empty")); return; }
            if (!PresetRules.validName(p.name())) { refuse(player, Component.translatable("message.nomorespellbooks.preset_refused_name")); return; }
            SpellPresets presets = NmsAttachments.presets(player);
            SpellPresets.Preset preset = new SpellPresets.Preset(p.name().trim(), loadout);
            if (p.index() < 0) {
                if (!presets.add(preset)) {
                    refuse(player, Component.translatable("message.nomorespellbooks.preset_refused_full", PresetRules.MAX_PRESETS));
                    return;
                }
            } else if (presets.get(p.index()).isPresent()) {
                presets.set(p.index(), preset);
            } else {
                return;
            }
            inform(player, Component.translatable("message.nomorespellbooks.preset_saved", preset.name()));
            syncTo(player);
        });
    }

    public static void renamePreset(NmsPayloads.RenamePreset p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (refusePresetEdit(player)) return;
            if (!PresetRules.validName(p.name())) { refuse(player, Component.translatable("message.nomorespellbooks.preset_refused_name")); return; }
            NmsAttachments.presets(player).rename(p.index(), p.name().trim());
            syncTo(player);
        });
    }

    public static void deletePreset(NmsPayloads.DeletePreset p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (refusePresetEdit(player)) return;
            NmsAttachments.presets(player).remove(p.index());
            syncTo(player);
        });
    }

    public static void movePreset(NmsPayloads.MovePreset p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
            if (refusePresetEdit(player)) return;
            NmsAttachments.presets(player).move(p.index(), Integer.signum(p.delta()));
            syncTo(player);
        });
    }

    public static void swapPreset(NmsPayloads.SwapPreset p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> swapPreset((ServerPlayer) ctx.player(), p.index()));
    }

    /** Start (or, when it costs no time, apply) a swap of the whole loadout to preset {@code index}. */
    static void swapPreset(ServerPlayer player, int index) {
        if (refuseIfLocked(player)) return;
        SpellPresets.Preset preset = NmsAttachments.presets(player).get(index).orElse(null);
        if (preset == null) return;
        SpellTask running = NmsAttachments.task(player).get();
        if (running != null) {
            refuse(player, Component.translatable("message.nomorespellbooks.task_busy", taskName(player, running)));
            return;
        }
        Applied applied = applied(player, preset);
        if (applied.entries().isEmpty()) {
            refuse(player, Component.translatable("message.nomorespellbooks.preset_refused_nothing", preset.name()));
            return;
        }
        int cost = applied.cost();
        if (!SlotCost.fitsInstall(Config.enableSpellSlots(), slotBudget(player), 0, cost)) {
            refuse(player, Component.translatable("message.nomorespellbooks.preset_refused_slots", cost, slotBudget(player)));
            return;
        }
        List<String> installedIds = new ArrayList<>();
        for (InstalledEntry e : NmsAttachments.installed(player).entries()) installedIds.add(e.spellId().toString());
        List<String> appliedIds = new ArrayList<>();
        for (InstalledEntry e : applied.entries()) appliedIds.add(e.spellId().toString());
        int ticks = PresetRules.swapTicks(NmsGameRules.installTakesTime(player.level()),
            NmsGameRules.presetSwapTakesTime(player.level()), installTicks(player), appliedIds, installedIds);
        if (ticks > 0) {
            startTask(player, new SpellTask(SpellTask.Kind.SWAP, NoMoreSpellbooks.loc("preset"), 0, index, ticks, ticks));
        } else {
            applySwap(player, index, false);
        }
    }

    /**
     * Replace the loadout with preset {@code index}, re-checking what can be applied and the slot
     * budget. {@code finishing}: a timed swap is completing, so a refusal reads as a cancellation.
     */
    private static void applySwap(ServerPlayer player, int index, boolean finishing) {
        SpellPresets presets = NmsAttachments.presets(player);
        SpellPresets.Preset preset = presets.get(index).orElse(null);
        if (preset == null) { syncTo(player); return; }
        Applied applied = applied(player, preset);
        if (applied.entries().isEmpty()) {
            refuse(player, Component.translatable("message.nomorespellbooks.preset_refused_nothing", preset.name()));
            syncTo(player);
            return;
        }
        if (!SlotCost.fitsInstall(Config.enableSpellSlots(), slotBudget(player), 0, applied.cost())) {
            refuse(player, Component.translatable(finishing
                ? "message.nomorespellbooks.swap_cancelled_slots"
                : "message.nomorespellbooks.preset_refused_slots", applied.cost(), slotBudget(player)));
            syncTo(player);
            return;
        }
        InstalledSpells installed = NmsAttachments.installed(player);
        installed.clear();
        ChosenLevels chosen = NmsAttachments.chosen(player);
        for (InstalledEntry e : applied.entries()) {
            installed.put(e.spellId(), e.level());
            chosen.set(e.spellId(), e.level());
        }
        presets.setActive(index);
        inform(player, applied.skipped().isEmpty()
            ? Component.translatable("message.nomorespellbooks.preset_swapped", preset.name())
            : Component.translatable("message.nomorespellbooks.preset_skipped", preset.name(), String.join(", ", applied.skipped())));
        // Flagged as a swap so the client keeps Iron's selection in place.
        syncTo(player, true);
    }

    /** What a preset would install right now: known, unlocked spells at levels the player can use. */
    private record Applied(List<InstalledEntry> entries, List<String> skipped, int cost) {}

    private static Applied applied(ServerPlayer player, SpellPresets.Preset preset) {
        LearnedSpells learned = NmsAttachments.learned(player);
        SpellCosts costs = SpellCostsReload.active();
        List<InstalledEntry> out = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        int cost = 0;
        for (InstalledEntry e : preset.entries()) {
            AbstractSpell spell = IronsSpellsBridge.spell(e.spellId());
            int cap = learned.cap(e.spellId());
            if (spell == null || !InstallRules.canInstall(cap) || IronsSpellsBridge.isLockedFor(spell, player)) {
                skipped.add(spell == null ? e.spellId().toString() : spellName(player, e.spellId()).getString());
                continue;
            }
            int level = InstallRules.clampLevel(e.level(), IronsSpellsBridge.spellMin(spell), IronsSpellsBridge.spellMax(spell), cap);
            out.add(new InstalledEntry(e.spellId(), level));
            cost += costs.costAt(e.spellId(), level);
        }
        return new Applied(out, skipped, cost);
    }

    /** Preset edits are refused under the teaching lock and while a swap runs (it refers to an index). */
    private static boolean refusePresetEdit(ServerPlayer player) {
        boolean refused = refuseIfLocked(player);
        SpellTask t = NmsAttachments.task(player).get();
        if (!refused && t != null && t.isSwap()) {
            refuse(player, Component.translatable("message.nomorespellbooks.preset_refused_swap_running"));
            refused = true;
        }
        // The client already applied a reorder/delete to its own copy; send the real list back.
        if (refused) syncTo(player);
        return refused;
    }

    /** How a running task is named in messages: the spell, or the preset being swapped to. */
    private static Component taskName(ServerPlayer player, SpellTask task) {
        if (!task.isSwap()) return spellName(player, task.spellId());
        return Component.literal(NmsAttachments.presets(player).get(task.slot()).map(SpellPresets.Preset::name).orElse("preset"));
    }

    // ---- slots and the teaching lock --------------------------------------

    /**
     * Slots the player's loadout takes, plus a timed install still running, leaving out
     * {@code exclude} (the spell being installed or re-levelled), or nothing when null.
     */
    static int slotsUsed(ServerPlayer player, @Nullable ResourceLocation exclude) {
        SpellCosts costs = SpellCostsReload.active();
        int used = 0;
        for (InstalledEntry e : NmsAttachments.installed(player).entries())
            if (!e.spellId().equals(exclude)) used += costs.costAt(e.spellId(), e.level());
        SpellTask t = NmsAttachments.task(player).get();
        if (t != null && t.kind() == SpellTask.Kind.INSTALL && !t.spellId().equals(exclude))
            used += costs.costAt(t.spellId(), t.level());
        return used;
    }

    /** The player's slot budget from the {@code spell_slots} attribute (only used while slots are enabled). */
    static int slotBudget(ServerPlayer player) {
        return SlotCost.budget(player.getAttributeValue(NmsAttributes.SPELL_SLOTS));
    }

    private static void refuseSlots(ServerPlayer player, int needed, int used) {
        refuse(player, Component.translatable("message.nomorespellbooks.slots_full",
            needed, Math.max(0, slotBudget(player) - used)));
    }

    /** Whether a teaching session currently blocks this player's codex actions. */
    static boolean codexLocked(ServerPlayer player) {
        SpellTask t = NmsAttachments.task(player).get();
        return t != null && t.isSession() && NmsGameRules.teachLocksCodex(player.level());
    }

    private static boolean refuseIfLocked(ServerPlayer player) {
        if (!codexLocked(player)) return false;
        refuse(player, Component.translatable("message.nomorespellbooks.teach_session_locked"));
        return true;
    }

    // ---- helpers ---------------------------------------------------------

    private static void refuse(ServerPlayer player, Component reason) {
        player.displayClientMessage(reason, true);
    }

    /** Same channel as {@link #refuse}, for messages that are not refusals. */
    private static void inform(ServerPlayer player, Component message) {
        player.displayClientMessage(message, true);
    }

    /** The other player in a teaching session, or null when they are offline. */
    @Nullable
    static ServerPlayer partner(ServerPlayer player, SpellTask task) {
        UUID id = task.partner();
        if (id == null) return null;
        MinecraftServer server = player.getServer();
        return server == null ? null : server.getPlayerList().getPlayer(id);
    }

    /** A player's name for messages addressed to the other side of a session. */
    private static String nameOf(ServerPlayer player) {
        return player.getGameProfile().getName();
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

    public static void syncTo(ServerPlayer player) { syncTo(player, false); }

    /** @param presetSwap the loadout was just replaced by a preset swap */
    static void syncTo(ServerPlayer player, boolean presetSwap) {
        LearnedSpells l = NmsAttachments.learned(player);
        InstalledSpells in = NmsAttachments.installed(player);
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncLearned(l.view()));
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncInstalled(in.entries(), presetSwap));
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncChosenLevels(NmsAttachments.chosen(player).view()));
        SpellPresets presets = NmsAttachments.presets(player);
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncPresets(presets.list(), presets.active()));
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncTask(
            Optional.ofNullable(NmsAttachments.task(player).get())));
        // Casting works via SpellSelectionHandler (installed spells are injected into Iron's spell
        // selection), so no virtual spellbook / Curios slot is needed here — matching the 1.20.1 build.
    }
}
