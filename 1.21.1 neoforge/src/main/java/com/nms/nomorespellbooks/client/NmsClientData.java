package com.nms.nomorespellbooks.client;

import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.data.SpellCosts;
import com.nms.nomorespellbooks.data.SpellTask;
import com.nms.nomorespellbooks.data.SpellTimes;
import com.nms.nomorespellbooks.network.NmsPayloads;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Holds the client's synced copies of learned/installed data. Safe to load on any side. */
public final class NmsClientData {
    private NmsClientData() {}

    public static final Map<ResourceLocation, Integer> LEARNED = new HashMap<>();
    public static volatile List<InstalledEntry> INSTALLED = List.of();

    /**
     * The world's timing rules and datapack learn-time table as of the last sync. Game rules and
     * datapacks are server-side state, so the codex works from this synced copy rather than reading
     * them directly. Defaults match {@code NmsGameRules}, covering the window before the first sync.
     */
    public static volatile boolean learnTakesTime = false;
    public static volatile int learnBaseTicks = 400;
    public static volatile int learnTicksPerLevel = 200;
    public static volatile boolean installTakesTime = false;
    public static volatile int installTicks = 100;
    public static volatile boolean teachLocksCodex = true;
    public static volatile boolean slotsEnabled = false;
    public static volatile boolean unlearnEnabled = true;
    public static volatile boolean presetSwapTakesTime = true;
    public static volatile SpellCosts costs = SpellCosts.EMPTY;
    /** The player's chosen level per spell, as last synced. */
    public static final Map<ResourceLocation, Integer> CHOSEN = new HashMap<>();
    public static volatile boolean teachEnabled = true;
    public static volatile int teachRange = 8;
    public static volatile SpellTimes times = SpellTimes.EMPTY;

    /** In-progress research, or null. Counted down locally between server snapshots. */
    @Nullable
    public static volatile SpellTask task = null;

    /** A teach offer waiting for this player's answer, or null. Client side only. */
    @Nullable
    public static volatile NmsPayloads.TeachOffer pendingOffer = null;

    /** Ticks left before {@link #pendingOffer} lapses; counted down locally. */
    public static volatile int pendingOfferTicks = 0;

    /**
     * Set whenever synced data changes; the client tick handler ({@code NmsClient.onClientTick})
     * consumes this to rebuild any open Codex/Learn screen so freshly-synced data shows immediately
     * (fixes the "must click twice to refresh" bug). Kept here as a plain flag so this class stays
     * dist-safe (no client-only imports); the actual {@code rebuildWidgets} call lives in NmsClient.
     */
    public static volatile boolean dirty = false;

    public static void onSyncLearned(NmsPayloads.SyncLearned p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> { LEARNED.clear(); LEARNED.putAll(p.levels()); dirty = true; });
    }
    public static void onSyncInstalled(NmsPayloads.SyncInstalled p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            INSTALLED = List.copyOf(p.entries());
            dirty = true;
            // Rebuild Iron's cached client SpellSelectionManager so a freshly installed/removed
            // spell shows in the wheel immediately. Same as the 1.20.1 build — previously the
            // virtual-book curio equip triggered this rebuild for free; without the curio slot we
            // must trigger it ourselves. Runs only on the client (clientbound packet handler).
            try {
                // After a preset swap, keep Iron's selected position (or the new loadout's last spell)
                // instead of whatever spell happened to sit at that index before.
                int previous = p.presetSwap()
                    ? io.redspace.ironsspellbooks.player.ClientMagicData.getSpellSelectionManager().getGlobalSelectionIndex()
                    : -1;
                io.redspace.ironsspellbooks.player.ClientMagicData.updateSpellSelectionManager();
                if (p.presetSwap()) {
                    var manager = io.redspace.ironsspellbooks.player.ClientMagicData.getSpellSelectionManager();
                    int size = manager.getAllSpells().size();
                    if (size > 0) manager.makeSelection(
                        com.nms.nomorespellbooks.logic.PresetRules.selectionAfterSwap(previous, size));
                }
            } catch (Throwable ignored) {}
        });
    }

    /** The player's presets, as last synced, and which one was swapped to last (-1 none). */
    public static volatile List<com.nms.nomorespellbooks.data.SpellPresets.Preset> PRESETS = List.of();
    public static volatile int activePreset = -1;

    public static void onSyncPresets(NmsPayloads.SyncPresets p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> { PRESETS = List.copyOf(p.presets()); activePreset = p.active(); dirty = true; });
    }

    public static void onSyncChosen(NmsPayloads.SyncChosenLevels p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> { CHOSEN.clear(); CHOSEN.putAll(p.levels()); dirty = true; });
    }

    public static void onSyncTask(NmsPayloads.SyncTask p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            SpellTask before = task;
            task = p.task().orElse(null);
            // Only a task starting, finishing or switching spell changes what the codex lays out; the
            // periodic progress snapshots must not trigger a widget rebuild once per second.
            boolean sameTask = before != null && task != null
                && before.kind() == task.kind() && before.spellId().equals(task.spellId());
            if (!sameTask) dirty = true;
        });
    }

    public static void onSyncSettings(NmsPayloads.SyncSettings p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            learnTakesTime = p.learnTakesTime();
            learnBaseTicks = p.learnBaseTicks();
            learnTicksPerLevel = p.learnTicksPerLevel();
            installTakesTime = p.installTakesTime();
            installTicks = p.installTicks();
            teachEnabled = p.teachEnabled();
            teachRange = p.teachRange();
            teachLocksCodex = p.teachLocksCodex();
            slotsEnabled = p.slotsEnabled();
            unlearnEnabled = p.unlearnEnabled();
            presetSwapTakesTime = p.presetSwapTakesTime();
            costs = new SpellCosts(p.costs());
            times = new SpellTimes(p.times());
            dirty = true;
        });
    }

    /**
     * Advance the local copy of the running task by a tick so the progress bar moves smoothly between
     * the server's periodic snapshots. Never reaches zero on its own: completion is the server's call.
     */
    public static void tickTask() {
        SpellTask t = task;
        if (t != null && t.ticksLeft() > 1) task = t.withTicksLeft(t.ticksLeft() - 1);
    }

    public static void onTeachOffer(NmsPayloads.TeachOffer p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            pendingOffer = p;
            pendingOfferTicks = 600; // matches TeachOffers.TTL_TICKS on the server
            dirty = true;
        });
    }

    /** Count the pending offer down; it disappears on its own when the server's TTL would lapse. */
    public static void tickOffer() {
        if (pendingOffer == null) return;
        if (pendingOfferTicks > 0) pendingOfferTicks--;
        if (pendingOfferTicks <= 0) clearOffer();
    }

    public static void clearOffer() {
        pendingOffer = null;
        pendingOfferTicks = 0;
        dirty = true;
    }

    /** Research ticks the codex should quote for learning {@code id} at {@code level}; 0 = instant. */
    public static int learnTicksFor(ResourceLocation id, int level) {
        if (!learnTakesTime) return 0;
        return times.learnTicks(id, level, learnBaseTicks, learnTicksPerLevel);
    }

    /** Install ticks the codex should quote; 0 = instant. */
    public static int installTicksFor() {
        return installTakesTime ? installTicks : 0;
    }
}
