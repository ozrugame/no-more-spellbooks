package com.nms.nomorespellbooks.client.ui;

import net.minecraft.client.gui.GuiGraphics;

/**
 * Tensura-style colour palette + small procedural panel-drawing helpers.
 *
 * <p>Everything is drawn with {@code GuiGraphics.fill} (1px borders) so the UI needs no external
 * texture assets. Colours are ARGB ({@code 0xAARRGGBB}).</p>
 */
public final class Palette {
    private Palette() {}

    // Fills
    public static final int PANEL_FILL   = 0xF00B1A2E; // dark navy, semi-opaque
    public static final int INNER_FILL   = 0xF0102A44; // lighter navy
    public static final int ROW_ODD      = 0x30153A5A; // subtle row striping
    public static final int ROW_HOVER    = 0x5023B0C8;

    // Borders
    public static final int BORDER       = 0xFF35D0E8; // bright cyan
    public static final int SUB_BORDER   = 0xFF1C6B82; // dim cyan

    // Text
    public static final int TEXT_HEADER  = 0xFFFFFFFF;
    public static final int TEXT_SECOND  = 0xFFAFC7D6;
    public static final int ACCENT       = 0xFF59E0F0;
    public static final int DISABLED     = 0xFF5A6A78;

    // Button states
    public static final int BTN_FILL          = 0xF0102A44;
    public static final int BTN_FILL_HOVER    = 0xF01A4566;
    public static final int BTN_FILL_ACTIVE   = 0xF0145C6E; // selected/active tab tint
    public static final int BTN_FILL_DISABLED = 0xF00C1828;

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
        g.fill(x, y, x + w, y + h, PANEL_FILL);
        outline(g, x, y, w, h, BORDER);
        outline(g, x + 1, y + 1, w - 2, h - 2, SUB_BORDER);
    }

    /** Inner content panel (e.g. the list well) — flatter, dimmer than the main panel. */
    public static void innerPanel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, INNER_FILL);
        outline(g, x, y, w, h, SUB_BORDER);
    }
}
