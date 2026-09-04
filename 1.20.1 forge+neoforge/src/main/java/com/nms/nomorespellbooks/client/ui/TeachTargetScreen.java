package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.logic.TeachRules;
import com.nms.nomorespellbooks.network.NmsNetwork;
import com.nms.nomorespellbooks.network.NmsPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Picks who to teach: every player the client can see within the world's teach range. The client
 * only knows about players inside its tracking distance, which is always wider than a sane teach
 * range, so this list matches what the server will accept.
 */
public class TeachTargetScreen extends Screen {

    private static final int PANEL_W = 200;
    private static final int ROW_H = 22;

    private final ResourceLocation spellId;
    private final int level;
    private final Screen parent;

    private int listedTargets = 0;

    public TeachTargetScreen(ResourceLocation spellId, int level, Screen parent) {
        super(Component.translatable("screen.nomorespellbooks.teach_target"));
        this.spellId = spellId;
        this.level = level;
        this.parent = parent;
    }

    private List<Player> nearby() {
        List<Player> out = new ArrayList<>();
        Minecraft mc = this.minecraft;
        if (mc == null || mc.level == null || mc.player == null) return out;
        int range = NmsClientData.teachRange;
        for (Player p : mc.level.players()) {
            if (p == mc.player) continue;
            if (!TeachRules.inRange(p.distanceToSqr(mc.player), range)) continue;
            out.add(p);
        }
        return out;
    }

    @Override
    protected void init() {
        List<Player> targets = nearby();
        listedTargets = targets.size();

        int panelH = 46 + Math.max(1, targets.size()) * ROW_H;
        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - panelH) / 2;

        int y = top + 26;
        for (Player target : targets) {
            final java.util.UUID id = target.getUUID();
            addRenderableWidget(Button.builder(Component.literal(target.getName().getString()), b -> {
                NmsNetwork.toServer(new NmsPayloads.TeachRequest(id, spellId, level));
                back();
            }).bounds(left + 10, y, PANEL_W - 20, 18).build());
            y += ROW_H;
        }
        if (targets.isEmpty()) y += ROW_H;

        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, b -> back())
            .bounds(left + 10, y + 2, PANEL_W - 20, 18).build());
    }

    private void back() {
        if (this.minecraft != null) this.minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g);
        int panelH = 46 + Math.max(1, listedTargets) * ROW_H;
        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - panelH) / 2;
        Palette.panel(g, left, top, PANEL_W, panelH);
        g.drawCenteredString(this.font, this.title, left + PANEL_W / 2, top + 8, Palette.TEXT_HEADER);
        if (listedTargets == 0) {
            g.drawCenteredString(this.font,
                Component.translatable("label.nomorespellbooks.teach_no_targets"),
                left + PANEL_W / 2, top + 30, Palette.TEXT_SECOND);
        }
        super.render(g, mx, my, pt);
    }

    @Override
    public void onClose() { back(); }

    @Override public boolean isPauseScreen() { return false; }
}
