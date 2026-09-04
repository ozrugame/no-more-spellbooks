package com.nms.nomorespellbooks.event;

import com.nms.nomorespellbooks.data.NmsAttachments;
import com.nms.nomorespellbooks.network.NmsServerHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;

/**
 * Drives in-progress learn/install research one tick at a time. Only players who actually have a task
 * do any work, so the handler costs nothing in a world where the timing game rules are off.
 */
public final class SpellTaskHandler {
    private SpellTaskHandler() {}

    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.player instanceof ServerPlayer player)) return;
        if (NmsAttachments.task(player).isEmpty()) return;
        NmsServerHandler.tickTask(player);
    }
}
