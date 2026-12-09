package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.data.SpellPresets;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The small window the Installed tab's preset selector opens: every preset in order; clicking a
 * name swaps to it at once and closes the window, ▲/▼ reorder. Names that would be refused right
 * now are greyed with the reason on hover. The codex stays drawn underneath.
 */
public class PresetListPopup extends Screen implements NmsRefreshable {

    private static final int PAD = 4;
    private static final int ROW_H = 16;
    private static final int ARROW = 12;

    private final Screen codex;
    private final CodexController controller;
    private final int anchorX, anchorY;

    private int x, y, w, h;
    private final List<AbstractButton> nameButtons = new ArrayList<>();

    public PresetListPopup(Screen codex, CodexController controller, int anchorX, int anchorY) {
        super(Component.translatable("label.nomorespellbooks.presets"));
        this.codex = codex;
        this.controller = controller;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
    }

    private void back() { if (this.minecraft != null) this.minecraft.setScreen(codex); }

    @Override
    public void nmsRefresh() {
        if (codex instanceof NmsRefreshable r) r.nmsRefresh();
        this.rebuildWidgets();
    }

    @Override
    protected void init() {
        List<SpellPresets.Preset> presets = CodexController.presets();
        int nameW = this.font.width(Component.translatable("label.nomorespellbooks.presets_empty"));
        for (SpellPresets.Preset p : presets) nameW = Math.max(nameW, this.font.width(p.name() + "  ←") + 10);
        w = PAD * 2 + (presets.isEmpty() ? 0 : ARROW * 2 + 4) + nameW;
        h = PAD * 2 + Math.max(1, presets.size()) * ROW_H;
        x = Math.max(4, Math.min(anchorX, this.width - w - 4));
        y = Math.max(4, Math.min(anchorY, this.height - h - 4));

        nameButtons.clear();
        // The server refuses reordering while locked or mid-swap; grey the arrows to match.
        boolean busy = CodexController.locked()
            || (com.nms.nomorespellbooks.client.NmsClientData.task != null
                && com.nms.nomorespellbooks.client.NmsClientData.task.isSwap());
        for (int i = 0; i < presets.size(); i++) {
            final int index = i;
            int ry = y + PAD + i * ROW_H + (ROW_H - ARROW) / 2;
            AbstractButton up = PopupTheme.button(x + PAD, ry, ARROW, ARROW, Component.literal("▲"),
                () -> controller.movePreset(index, -1));
            up.active = !busy && i > 0;
            AbstractButton down = PopupTheme.button(x + PAD + ARROW + 1, ry, ARROW, ARROW, Component.literal("▼"),
                () -> controller.movePreset(index, 1));
            down.active = !busy && i < presets.size() - 1;
            addRenderableWidget(up);
            addRenderableWidget(down);
            String label = presets.get(i).name() + (i == CodexController.activePreset() ? "  ←" : "");
            AbstractButton name = PopupTheme.button(x + PAD + ARROW * 2 + 4, y + PAD + i * ROW_H + 1,
                nameW, ROW_H - 2, Component.literal(label), () -> { controller.swapPreset(index); back(); });
            name.active = CodexController.swapRefusal(i) == null;
            addRenderableWidget(name);
            nameButtons.add(name);
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        codex.render(g, -1, -1, pt);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        PopupTheme.panel(g, x, y, w, h);
        if (nameButtons.isEmpty()) {
            g.drawString(this.font, Component.translatable("label.nomorespellbooks.presets_empty"),
                x + PAD + 5, y + PAD + (ROW_H - this.font.lineHeight) / 2 + 1, PopupTheme.second(), !PopupTheme.book());
        }
        for (var widget : this.renderables) widget.render(g, mx, my, pt);
        for (int i = 0; i < nameButtons.size(); i++) {
            AbstractButton b = nameButtons.get(i);
            // isMouseOver is false for inactive buttons, so test the bounds directly.
            boolean over = mx >= b.getX() && mx < b.getX() + b.getWidth() && my >= b.getY() && my < b.getY() + b.getHeight();
            if (!b.active && over) {
                Component reason = CodexController.swapRefusal(i);
                if (reason != null) g.renderTooltip(this.font, reason, mx, my);
            }
        }
        g.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (mx < x || mx >= x + w || my < y || my >= y + h) { back(); return true; }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void onClose() { back(); }

    @Override public boolean isPauseScreen() { return false; }
}
