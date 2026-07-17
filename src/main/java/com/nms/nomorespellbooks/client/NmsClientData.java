package com.nms.nomorespellbooks.client;

import com.nms.nomorespellbooks.data.InstalledEntry;
import com.nms.nomorespellbooks.network.NmsPayloads;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Holds the client's synced copies of learned/installed data. Safe to load on any side. */
public final class NmsClientData {
    private NmsClientData() {}

    public static final Map<ResourceLocation, Integer> LEARNED = new HashMap<>();
    public static volatile List<InstalledEntry> INSTALLED = List.of();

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
}
