package com.nms.nomorespellbooks.event;

import com.nms.nomorespellbooks.data.NmsAttachments;
import com.nms.nomorespellbooks.network.NmsServerHandler;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Drives in-progress learn/install research one tick at a time. Only players who actually have a task
 * do any work, so the handler costs nothing in a world where the timing game rules are off.
 */
public final class SpellTaskHandler {
    private SpellTaskHandler() {}

    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (NmsAttachments.task(player).isEmpty()) return;
        NmsServerHandler.tickTask(player);
    }
}
