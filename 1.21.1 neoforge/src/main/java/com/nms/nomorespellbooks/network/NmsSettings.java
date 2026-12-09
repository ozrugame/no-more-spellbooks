package com.nms.nomorespellbooks.network;

import com.nms.nomorespellbooks.Config;
import com.nms.nomorespellbooks.data.SpellCostsReload;
import com.nms.nomorespellbooks.data.SpellTimesReload;
import com.nms.nomorespellbooks.world.NmsGameRules;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Pushes the world's timing rules and datapack learn-time table to clients. Both are server-side
 * state, so the codex works from this snapshot: it is sent on login, on {@code /reload}, and from
 * every game-rule change callback.
 */
public final class NmsSettings {
    private NmsSettings() {}

    public static void sendTo(ServerPlayer player) {
        var level = player.level();
        PacketDistributor.sendToPlayer(player, new NmsPayloads.SyncSettings(
            NmsGameRules.learnTakesTime(level),
            NmsGameRules.learnTimeTicks(level),
            NmsGameRules.learnTimePerLevel(level),
            NmsGameRules.installTakesTime(level),
            NmsGameRules.installTimeTicks(level),
            SpellTimesReload.active().view(),
            NmsGameRules.teachEnabled(level),
            NmsGameRules.teachRange(level),
            NmsGameRules.teachLocksCodex(level),
            Config.enableSpellSlots(),
            SpellCostsReload.active().view(),
            Config.allowUnlearn(),
            NmsGameRules.presetSwapTakesTime(level)));
    }

    public static void sendToAll(MinecraftServer server) {
        if (server == null) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) sendTo(player);
    }
}
