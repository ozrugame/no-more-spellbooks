package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.logic.UiColors;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Tensura-style colour palette + small procedural panel-drawing helpers.
 *
 * <p>Everything is drawn with {@code GuiGraphics.fill} (1px borders) so the UI needs no external
 * texture assets; a resource pack may replace the images and colours ({@link UiTheme}). Colours are
 * ARGB ({@code 0xAARRGGBB}).</p>
 */
public final class Palette {
    private Palette() {}

    // Fills
    public static int PANEL_FILL; // dark navy, semi-opaque
    public static int INNER_FILL; // lighter navy
    public static int ROW_HOVER;

    // Borders
    public static int BORDER; // bright cyan
    public static int SUB_BORDER; // dim cyan

    // Text
    public static int TEXT_HEADER;
    public static int TEXT_SECOND;
    public static int ACCENT;
    public static int DISABLED;

    // Button states
    public static int BTN_FILL;
    public static int BTN_FILL_HOVER;
    public static int BTN_FILL_ACTIVE; // selected/active tab tint
    public static int BTN_FILL_DISABLED;

    // Preset swap progress bar
    public static int PROGRESS;
    public static int PROGRESS_BACK;

    /** Sets every colour: the resource packs' where given, else the built-in one here. */
    static void load(UiColors c) {
        PANEL_FILL = c.get("panel.window", 0xF00B1A2E);
        INNER_FILL = c.get("panel.inset", 0xF0102A44);
        ROW_HOVER = c.get("panel.row_hover", 0x5023B0C8);
        BORDER = c.get("panel.border", 0xFF35D0E8);
        SUB_BORDER = c.get("panel.border_dim", 0xFF1C6B82);
        TEXT_HEADER = c.get("panel.text", 0xFFFFFFFF);
        TEXT_SECOND = c.get("panel.text_second", 0xFFAFC7D6);
        ACCENT = c.get("panel.accent", 0xFF59E0F0);
        DISABLED = c.get("panel.text_disabled", 0xFF5A6A78);
        BTN_FILL = c.get("panel.button", 0xF0102A44);
        BTN_FILL_HOVER = c.get("panel.button_hover", 0xF01A4566);
        BTN_FILL_ACTIVE = c.get("panel.button_selected", 0xF0145C6E);
        BTN_FILL_DISABLED = c.get("panel.button_disabled", 0xF00C1828);
        PROGRESS = c.get("panel.progress", 0xFFFFFFFF);
        PROGRESS_BACK = c.get("panel.progress_back", 0xF00C1828);
    }

    static { load(new UiColors(java.util.Map.of())); }

    /** Hollow rectangle (1px) at the given outline colour. */
    public static void outline(GuiGraphics g, int x, int y, int w, int h, int colour) {
        g.fill(x, y, x + w, y + 1, colour);             // top
        g.fill(x, y + h - 1, x + w, y + h, colour);     // bottom
        g.fill(x, y, x + 1, y + h, colour);             // left
        g.fill(x + w - 1, y, x + w, y + h, colour);     // right
    }

    /**
     * The signature "glowing panel": solid fill, a bright cyan outer border and a dim inner border
     * one pixel in, which reads as a soft glow at small sizes.
     */
    public static void panel(GuiGraphics g, int x, int y, int w, int h) {
        if (UiTheme.draw(g, x, y, w, h, "panel/window")) return;
        g.fill(x, y, x + w, y + h, PANEL_FILL);
        outline(g, x, y, w, h, BORDER);
        outline(g, x + 1, y + 1, w - 2, h - 2, SUB_BORDER);
    }

    /** Inner content panel (e.g. the list well) — flatter, dimmer than the main panel. */
    public static void innerPanel(GuiGraphics g, int x, int y, int w, int h) {
        if (UiTheme.draw(g, x, y, w, h, "panel/inset")) return;
        g.fill(x, y, x + w, y + h, INNER_FILL);
        outline(g, x, y, w, h, SUB_BORDER);
    }
}
