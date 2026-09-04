package com.nms.nomorespellbooks.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.nms.nomorespellbooks.NoMoreSpellbooks;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = NoMoreSpellbooks.MODID, value = Dist.CLIENT)
public final class NmsClient {
    private NmsClient() {}

    public static final KeyMapping OPEN_CODEX = new KeyMapping(
        "key.nomorespellbooks.open_codex",
        KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, // default unbound
        "key.categories.nomorespellbooks");

    public static void registerKeys(RegisterKeyMappingsEvent e) { e.register(OPEN_CODEX); }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        while (OPEN_CODEX.consumeClick()) {
            mc.setScreen(openCodex());
        }
        // Progress is animated locally; the codex reads the countdown live while rendering, so this
        // deliberately does not mark the client data dirty.
        com.nms.nomorespellbooks.client.NmsClientData.tickTask();
        // Auto-refresh an open Codex/Learn screen when freshly-synced data arrives, so a single
        // action shows up immediately instead of needing a second click. NmsClientData stays
        // dist-safe (no client imports); the rebuild happens here, on the client only.
        if (com.nms.nomorespellbooks.client.NmsClientData.dirty) {
            com.nms.nomorespellbooks.client.NmsClientData.dirty = false;
            if (mc.screen instanceof com.nms.nomorespellbooks.client.ui.NmsRefreshable r) {
                r.nmsRefresh();
            }
        }
    }

    /** Pick the codex screen from the uiStyle client config (0 = Tensura, 1 = book). */
    private static net.minecraft.client.gui.screens.Screen openCodex() {
        return com.nms.nomorespellbooks.Config.uiStyle() == 1
            ? new com.nms.nomorespellbooks.client.ui.BookCodexScreen()
            : new com.nms.nomorespellbooks.client.ui.CodexScreen();
    }
}
