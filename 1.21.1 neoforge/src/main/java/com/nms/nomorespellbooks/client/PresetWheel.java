package com.nms.nomorespellbooks.client;

import com.nms.nomorespellbooks.NoMoreSpellbooks;
import com.nms.nomorespellbooks.client.ui.Palette;
import com.nms.nomorespellbooks.client.ui.UiTheme;
import com.nms.nomorespellbooks.data.SpellPresets;
import com.nms.nomorespellbooks.logic.UiColors;
import com.nms.nomorespellbooks.network.NmsPayloads;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Quick swap wheel: a HUD overlay shown while the quick swap key is held. The mouse is released so
 * the player can point at a preset while still walking (no screen is opened, so movement keys keep
 * working); releasing the key, or clicking, swaps to the preset under the pointer.
 */
public final class PresetWheel {
    private PresetWheel() {}

    private static final int RADIUS = 70;
    private static final int DEAD_ZONE = 20;

    private static int text, textActive, fill, fillHover, border, borderHover, center;

    /** Sets every colour: the resource packs' where given, else the built-in one here. */
    public static void loadColors(UiColors c) {
        text = c.get("wheel.text", 0xFFFFFFFF);
        textActive = c.get("wheel.text_active", 0xFF59E0F0);
        fill = c.get("wheel.fill", 0xC00B1A2E);
        fillHover = c.get("wheel.fill_hover", 0xE0145C6E);
        border = c.get("wheel.border", 0xFF1C6B82);
        borderHover = c.get("wheel.border_hover", 0xFF59E0F0);
        center = c.get("wheel.center", 0xC0FFFFFF);
    }

    static { loadColors(new UiColors(java.util.Map.of())); }

    private static boolean open;
    /** Fired by a click while the key is still held: stay shut until the key is let go. */
    private static boolean waitForRelease;

    public static void registerLayer(RegisterGuiLayersEvent e) {
        e.registerAboveAll(NoMoreSpellbooks.loc("preset_wheel"), PresetWheel::render);
    }

    /** Called every client tick: opens, closes and fires the wheel from the key's held state. */
    public static void tick(Minecraft mc) {
        while (NmsClient.QUICK_SWAP.consumeClick()) { /* held state is what matters */ }
        boolean held = NmsClient.QUICK_SWAP.isDown();
        if (waitForRelease) {
            if (!held) waitForRelease = false;
            return;
        }
        if (!open) {
            if (held && mc.screen == null && mc.player != null && mc.player.isAlive() && mc.isWindowActive()) {
                open = true;
                mc.mouseHandler.releaseMouse();
            }
            return;
        }
        // Something else took over (a screen opened, the window lost focus): close without swapping.
        if (mc.screen != null || !mc.isWindowActive() || mc.player == null) {
            open = false;
            return;
        }
        if (!held) fire(mc);
    }

    /**
     * A click while the wheel is open picks the preset under the pointer. Left alone, vanilla would
     * use the click to grab the mouse, leaving the wheel up with the pointer stuck in the centre.
     */
    public static void onMouseButton(InputEvent.MouseButton.Pre e) {
        if (!open || e.getAction() != GLFW.GLFW_PRESS) return;
        e.setCanceled(true);
        fire(Minecraft.getInstance());
        waitForRelease = true;
    }

    /** Leaving a world closes the wheel. */
    public static void reset() {
        open = false;
        waitForRelease = false;
    }

    private static void fire(Minecraft mc) {
        int slice = sliceUnderPointer(mc);
        open = false;
        mc.mouseHandler.grabMouse();
        if (slice >= 0) PacketDistributor.sendToServer(new NmsPayloads.SwapPreset(slice));
    }

    public static boolean isOpen() { return open; }

    /** Index of the preset slice under the pointer, or -1 in the centre / with no presets. */
    private static int sliceUnderPointer(Minecraft mc) {
        double[] p = pointer(mc);
        return com.nms.nomorespellbooks.logic.PresetRules.sliceAt(
            p[0] - mc.getWindow().getGuiScaledWidth() / 2.0,
            p[1] - mc.getWindow().getGuiScaledHeight() / 2.0,
            NmsClientData.PRESETS.size(), DEAD_ZONE);
    }

    private static double[] pointer(Minecraft mc) {
        var w = mc.getWindow();
        return new double[] {
            mc.mouseHandler.xpos() * w.getGuiScaledWidth() / w.getScreenWidth(),
            mc.mouseHandler.ypos() * w.getGuiScaledHeight() / w.getScreenHeight()
        };
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        if (!open) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;
        List<SpellPresets.Preset> presets = NmsClientData.PRESETS;
        if (presets.isEmpty()) {
            Component hint = Component.translatable("label.nomorespellbooks.presets_none_saved");
            g.drawCenteredString(font, hint, cx, cy - 4, text);
            return;
        }
        int hovered = sliceUnderPointer(mc);
        int n = presets.size();
        g.fill(cx - 2, cy - 2, cx + 2, cy + 2, center);
        for (int i = 0; i < n; i++) {
            double angle = Math.PI * 2 * i / n;
            int lx = cx + (int) Math.round(Math.sin(angle) * RADIUS);
            int ly = cy - (int) Math.round(Math.cos(angle) * RADIUS);
            String name = presets.get(i).name();
            int w = font.width(name) + 10, h = 14;
            int x0 = lx - w / 2, y0 = ly - h / 2;
            boolean hot = i == hovered;
            if (!UiTheme.draw(g, x0, y0, w, h, "wheel/slice" + (hot ? "_hover" : ""), "wheel/slice")) {
                g.fill(x0, y0, x0 + w, y0 + h, hot ? fillHover : fill);
                Palette.outline(g, x0, y0, w, h, hot ? borderHover : border);
            }
            int colour = i == NmsClientData.activePreset ? textActive : text;
            g.drawCenteredString(font, name, lx, ly - 4, colour);
        }
    }
}
