package com.nms.nomorespellbooks.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * Small panel-styled button for the Tensura-look codex: 1px cyan border, navy fill, hover/active
 * tint and a disabled state, or a resource pack's button images.
 */
public class PanelButton extends AbstractButton {
    private final Runnable onPress;
    /** When true the button renders with the "selected" accent fill/border (used for active tabs). */
    private boolean selected = false;

    public PanelButton(int x, int y, int w, int h, Component message, Runnable onPress) {
        super(x, y, w, h, message);
        this.onPress = onPress;
    }

    public PanelButton selected(boolean s) { this.selected = s; return this; }

    @Override
    public void onPress() {
        if (onPress != null) onPress.run();
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
        boolean hovered = this.isHoveredOrFocused();
        boolean active = this.active;

        int fill;
        int border;
        int textColour;
        if (!active) {
            fill = Palette.BTN_FILL_DISABLED;
            border = Palette.SUB_BORDER;
            textColour = Palette.DISABLED;
        } else if (selected) {
            fill = Palette.BTN_FILL_ACTIVE;
            border = Palette.BORDER;
            textColour = Palette.ACCENT;
        } else if (hovered) {
            fill = Palette.BTN_FILL_HOVER;
            border = Palette.BORDER;
            textColour = Palette.TEXT_HEADER;
        } else {
            fill = Palette.BTN_FILL;
            border = Palette.SUB_BORDER;
            textColour = Palette.TEXT_SECOND;
        }

        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        String state = !active ? "_disabled" : selected ? "_selected" : hovered ? "_hover" : "";
        if (!UiTheme.draw(g, x, y, w, h, "panel/button" + state, "panel/button")) {
            g.fill(x, y, x + w, y + h, fill);
            Palette.outline(g, x, y, w, h, border);
        }

        Minecraft mc = Minecraft.getInstance();
        Component msg = getMessage();
        int textWidth = mc.font.width(msg);
        int tx = x + (w - textWidth) / 2;
        int ty = y + (h - mc.font.lineHeight) / 2 + 1;
        g.drawString(mc.font, msg, tx, ty, textColour, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        this.defaultButtonNarrationText(out);
    }
}
