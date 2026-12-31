package com.nms.nomorespellbooks.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * Ink-on-parchment counterpart of {@link PanelButton} for the book-style codex: a thin brown frame,
 * a faint darkening on hover and faded ink when disabled — the same look as the book's row buttons
 * and tabs, as a real widget so popups can use it.
 */
public class BookButton extends AbstractButton {
    private final Runnable onPress;

    public BookButton(int x, int y, int w, int h, Component message, Runnable onPress) {
        super(x, y, w, h, message);
        this.onPress = onPress;
    }

    @Override
    public void onPress() {
        if (onPress != null) onPress.run();
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
        boolean hovered = this.isHoveredOrFocused();
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();

        String state = !this.active ? "_disabled" : hovered ? "_hover" : "";
        if (!UiTheme.draw(g, x, y, w, h, "book/button" + state, "book/button")) {
            if (this.active && hovered) g.fill(x, y, x + w, y + h, BookPalette.ROW_HOVER);
            Palette.outline(g, x, y, w, h, this.active ? BookPalette.BTN_BORDER : BookPalette.INK_DISABLED);
        }

        int textColour = !this.active ? BookPalette.INK_DISABLED
            : hovered ? BookPalette.INK : BookPalette.INK_SECOND;
        Minecraft mc = Minecraft.getInstance();
        Component msg = getMessage();
        int tx = x + (w - mc.font.width(msg)) / 2;
        int ty = y + (h - mc.font.lineHeight) / 2 + 1;
        g.drawString(mc.font, msg, tx, ty, textColour, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        this.defaultButtonNarrationText(out);
    }
}
