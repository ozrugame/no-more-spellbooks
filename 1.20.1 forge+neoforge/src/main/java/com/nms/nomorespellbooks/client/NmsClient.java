package com.nms.nomorespellbooks.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.nms.nomorespellbooks.Config;
import com.nms.nomorespellbooks.NoMoreSpellbooks;
import com.nms.nomorespellbooks.client.ui.BookCodexScreen;
import com.nms.nomorespellbooks.client.ui.CodexScreen;
import com.nms.nomorespellbooks.client.ui.NmsRefreshable;
import com.nms.nomorespellbooks.client.ui.UiTheme;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Client keybind registration (MOD bus) and per-tick open/refresh handling (FORGE bus). */
@Mod.EventBusSubscriber(modid = NoMoreSpellbooks.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class NmsClient {
    private NmsClient() {}

    public static final KeyMapping OPEN_CODEX = new KeyMapping(
        "key.nomorespellbooks.open_codex", KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN,
        "key.categories.nomorespellbooks");

    /** Hold to open the preset wheel; unbound until the player sets it in Controls. */
    public static final KeyMapping QUICK_SWAP = new KeyMapping(
        "key.nomorespellbooks.quick_swap", KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, // default unbound
        "key.categories.nomorespellbooks");

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent e) {
        e.register(OPEN_CODEX);
        e.register(QUICK_SWAP);
    }

    @SubscribeEvent
    public static void registerOverlays(RegisterGuiOverlaysEvent e) {
        PresetWheel.registerOverlay(e);
    }

    @SubscribeEvent
    public static void registerReloadListeners(RegisterClientReloadListenersEvent e) {
        e.registerReloadListener(new UiTheme());
    }

    @Mod.EventBusSubscriber(modid = NoMoreSpellbooks.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class GameEvents {
        private GameEvents() {}

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) return;
            while (OPEN_CODEX.consumeClick()) mc.setScreen(openCodex());
            PresetWheel.tick(mc);
            // Progress is animated locally; the codex reads the countdown live while rendering, so this
            // deliberately does not mark the client data dirty.
            NmsClientData.tickTask();
            NmsClientData.tickOffer();
            var offer = NmsClientData.pendingOffer;
            // Only pop the prompt when it is safe and unobtrusive: no other screen open (chest,
            // anvil, chat, death screen...) and the player is not dead or dying. Otherwise the
            // offer stays pending — its countdown keeps running server-side — and a later tick
            // shows it once the coast is clear, or it simply lapses.
            if (offer != null && mc.screen == null && !mc.player.isDeadOrDying()) {
                mc.setScreen(new com.nms.nomorespellbooks.client.ui.TeachOfferScreen(offer));
            }
            if (NmsClientData.dirty) {
                NmsClientData.dirty = false;
                if (mc.screen instanceof NmsRefreshable r) r.nmsRefresh();
            }
        }

        private static Screen openCodex() {
            return Config.uiStyle() == 1 ? new BookCodexScreen() : new CodexScreen();
        }

        /**
         * Drop any stale offer state on the way out of a world. Without this, {@code tickOffer()}
         * freezes the countdown at the main menu (it sits behind the {@code mc.player == null}
         * guard above) and rejoining any world would pop a prompt whose Accept the server would
         * silently ignore, since the offer is long gone server-side.
         */
        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
            NmsClientData.clearOffer();
            PresetWheel.reset();
        }

        @SubscribeEvent
        public static void onMouseButton(net.minecraftforge.client.event.InputEvent.MouseButton.Pre e) {
            PresetWheel.onMouseButton(e);
        }
    }
}
