package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Panel, text and buttons for the small teaching popups, matched to whichever codex style the
 * player uses ({@code uiStyle}): the navy/cyan panel, or ink on parchment inside a leather frame.
 */
final class PopupTheme {
    private PopupTheme() {}

    /** Leather frame around the parchment, in pixels — thinner than the codex book's cover. */
    private static final int FRAME = 3;

    static boolean book() { return Config.uiStyle() == 1; }

    static void panel(GuiGraphics g, int x, int y, int w, int h) {
        if (UiTheme.draw(g, x, y, w, h, book() ? "book/popup" : "panel/popup")) return;
        if (!book()) { Palette.panel(g, x, y, w, h); return; }
        g.fill(x, y, x + w, y + h, BookPalette.COVER);
        Palette.outline(g, x, y, w, h, BookPalette.COVER_EDGE);
        g.fill(x + FRAME, y + FRAME, x + w - FRAME, y + h - FRAME, BookPalette.PAGE);
        Palette.outline(g, x + FRAME, y + FRAME, w - 2 * FRAME, h - 2 * FRAME, BookPalette.PAGE_EDGE);
    }

    static int header() { return book() ? BookPalette.INK : Palette.TEXT_HEADER; }

    static int second() { return book() ? BookPalette.INK_SECOND : Palette.TEXT_SECOND; }

    /** Centred text; ink on parchment is drawn flat, since a drop shadow smudges it. */
    static void centered(GuiGraphics g, Font font, Component text, int cx, int y, int colour) {
        if (book()) g.drawString(font, text, cx - font.width(text) / 2, y, colour, false);
        else g.drawCenteredString(font, text, cx, y, colour);
    }

    static void centered(GuiGraphics g, Font font, FormattedCharSequence text, int cx, int y, int colour) {
        if (book()) g.drawString(font, text, cx - font.width(text) / 2, y, colour, false);
        else g.drawCenteredString(font, text, cx, y, colour);
    }

    /** Well behind a text box. */
    static void inset(GuiGraphics g, int x, int y, int w, int h) {
        if (!UiTheme.draw(g, x, y, w, h, book() ? "book/inset" : "panel/inset"))
            g.fill(x, y, x + w, y + h, book() ? BookPalette.INSET : Palette.INNER_FILL);
    }

    static AbstractButton button(int x, int y, int w, int h, Component label, Runnable onPress) {
        return book() ? new BookButton(x, y, w, h, label, onPress)
                      : new PanelButton(x, y, w, h, label, onPress);
    }

    /** A text box whose text is flat ink in the book style. */
    static EditBox editBox(Font font, int x, int y, int w, int h, Component label) {
        return book() ? new InkEditBox(font, x, y, w, h, label) : new EditBox(font, x, y, w, h, label);
    }

    /** Vanilla's text box always draws a drop shadow, so hand it graphics that leave the shadow out. */
    private static final class InkEditBox extends EditBox {
        InkEditBox(Font font, int x, int y, int w, int h, Component label) { super(font, x, y, w, h, label); }

        @Override
        public void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            GuiGraphics flat = new GuiGraphics(Minecraft.getInstance(), g.bufferSource()) {
                @Override public int drawString(Font f, String s, int x, int y, int colour) {
                    return drawString(f, s, x, y, colour, false);
                }
                @Override public int drawString(Font f, FormattedCharSequence s, int x, int y, int colour) {
                    return drawString(f, s, x, y, colour, false);
                }
                @Override public int drawString(Font f, Component s, int x, int y, int colour) {
                    return drawString(f, s, x, y, colour, false);
                }
            };
            flat.pose().last().pose().set(g.pose().last().pose());
            super.renderWidget(flat, mx, my, pt);
        }
    }
}
