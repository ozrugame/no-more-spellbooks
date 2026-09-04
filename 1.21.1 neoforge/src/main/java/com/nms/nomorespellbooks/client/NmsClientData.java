package com.nms.nomorespellbooks.client;

import com.nms.nomorespellbooks.data.InstalledEntry;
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
    public static volatile int maxInstalled = 0;
    public static volatile SpellTimes times = SpellTimes.EMPTY;

    /** In-progress research, or null. Counted down locally between server snapshots. */
    @Nullable
    public static volatile SpellTask task = null;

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
            try { io.redspace.ironsspellbooks.player.ClientMagicData.updateSpellSelectionManager(); }
            catch (Throwable ignored) {}
        });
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
            maxInstalled = p.maxInstalled();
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
