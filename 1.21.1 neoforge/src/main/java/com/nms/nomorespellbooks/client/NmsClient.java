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

    /** Hold to open the preset wheel; unbound until the player sets it in Controls. */
    public static final KeyMapping QUICK_SWAP = new KeyMapping(
        "key.nomorespellbooks.quick_swap",
        KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, // default unbound
        "key.categories.nomorespellbooks");

    public static void registerKeys(RegisterKeyMappingsEvent e) {
        e.register(OPEN_CODEX);
        e.register(QUICK_SWAP);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        while (OPEN_CODEX.consumeClick()) {
            mc.setScreen(openCodex());
        }
        PresetWheel.tick(mc);
        // Progress is animated locally; the codex reads the countdown live while rendering, so this
        // deliberately does not mark the client data dirty.
        com.nms.nomorespellbooks.client.NmsClientData.tickTask();
        com.nms.nomorespellbooks.client.NmsClientData.tickOffer();
        var offer = com.nms.nomorespellbooks.client.NmsClientData.pendingOffer;
        // Only pop the prompt when it is safe and unobtrusive: no other screen open (chest, anvil,
        // chat, death screen...) and the player is not dead or dying. Otherwise the offer stays
        // pending — its countdown keeps running server-side — and a later tick shows it once the coast
        // is clear, or it simply lapses.
        if (offer != null && mc.screen == null && !mc.player.isDeadOrDying()) {
            mc.setScreen(new com.nms.nomorespellbooks.client.ui.TeachOfferScreen(offer));
        }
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

    /**
     * Drop any stale offer state on the way out of a world. Without this, {@code tickOffer()} freezes
     * the countdown at the main menu (it sits behind the {@code mc.player == null} guard above) and
     * rejoining any world would pop a prompt whose Accept the server would silently ignore, since the
     * offer is long gone server-side.
     */
    @SubscribeEvent
    public static void onLoggingOut(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) {
        com.nms.nomorespellbooks.client.NmsClientData.clearOffer();
        PresetWheel.reset();
    }

    @SubscribeEvent
    public static void onMouseButton(net.neoforged.neoforge.client.event.InputEvent.MouseButton.Pre e) {
        PresetWheel.onMouseButton(e);
    }
}
