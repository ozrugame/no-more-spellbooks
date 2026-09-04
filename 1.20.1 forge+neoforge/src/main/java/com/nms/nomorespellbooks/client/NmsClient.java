package com.nms.nomorespellbooks.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.nms.nomorespellbooks.Config;
import com.nms.nomorespellbooks.NoMoreSpellbooks;
import com.nms.nomorespellbooks.client.ui.BookCodexScreen;
import com.nms.nomorespellbooks.client.ui.CodexScreen;
import com.nms.nomorespellbooks.client.ui.NmsRefreshable;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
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

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent e) {
        e.register(OPEN_CODEX);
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
            // Progress is animated locally; the codex reads the countdown live while rendering, so this
            // deliberately does not mark the client data dirty.
            NmsClientData.tickTask();
            NmsClientData.tickOffer();
            var offer = NmsClientData.pendingOffer;
            if (offer != null && !(mc.screen instanceof com.nms.nomorespellbooks.client.ui.TeachOfferScreen)) {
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
    }
}
