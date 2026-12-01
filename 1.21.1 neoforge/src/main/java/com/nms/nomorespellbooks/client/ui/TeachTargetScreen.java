package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.logic.PopupLayout;
import com.nms.nomorespellbooks.logic.TeachRules;
import com.nms.nomorespellbooks.network.NmsPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Picks who to teach: every player the client can see within the world's teach range. The client
 * only knows about players inside its tracking distance, which is always wider than a sane teach
 * range, so this list matches what the server will accept.
 *
 * <p>Shows at most {@link #PER_PAGE} players at a time; more than that adds a {@code < 1/3 >} row.
 * The panel is as wide as its widest line and always keeps the same height while paging.</p>
 */
public class TeachTargetScreen extends Screen {

    private static final int MIN_W = 200;
    private static final int PAD = 10;
    private static final int SCREEN_MARGIN = 20;
    private static final int LIST_TOP = 24;
    private static final int ROW_H = 22;
    private static final int BTN_H = 18;
    private static final int BOTTOM_PAD = 8;
    private static final int PER_PAGE = 5;

    private final ResourceLocation spellId;
    private final int level;
    private final Screen parent;

    /** Survives re-init (resize, page turn); clamped whenever the list is rebuilt. */
    private int page = 0;
    private int listedTargets = 0;
    private int panelX, panelY, panelW, panelH;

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

    private boolean paged() {
        return PopupLayout.pageCount(listedTargets, PER_PAGE) > 1;
    }

    @Override
    protected void init() {
        List<Player> targets = nearby();
        listedTargets = targets.size();
        page = PopupLayout.clampPage(page, listedTargets, PER_PAGE);
        int pages = PopupLayout.pageCount(listedTargets, PER_PAGE);

        // Width: the widest of the title, the empty-list notice, and every name (all pages, so the
        // panel does not resize while paging). Buttons get a few pixels of breathing room.
        int contentW = Math.max(this.font.width(this.title),
            this.font.width(Component.translatable("label.nomorespellbooks.teach_no_targets")));
        for (Player p : targets) contentW = Math.max(contentW, this.font.width(p.getName()) + 8);
        panelW = PopupLayout.fitWidth(contentW, PAD, MIN_W, this.width, SCREEN_MARGIN);

        // Height: a paged list always reserves a full page of rows; an empty one reserves one row
        // for the notice.
        int rows = paged() ? PER_PAGE : Math.max(1, listedTargets);
        panelH = LIST_TOP + rows * ROW_H + (paged() ? ROW_H : 0) + 2 + BTN_H + BOTTOM_PAD;
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        int btnX = panelX + PAD;
        int btnW = panelW - 2 * PAD;
        int y = panelY + LIST_TOP;
        int start = PopupLayout.pageStart(page, PER_PAGE);
        int end = PopupLayout.pageEnd(page, listedTargets, PER_PAGE);
        for (Player target : targets.subList(start, end)) {
            final java.util.UUID id = target.getUUID();
            addRenderableWidget(PopupTheme.button(btnX, y, btnW, BTN_H,
                Component.literal(target.getName().getString()), () -> {
                    PacketDistributor.sendToServer(new NmsPayloads.TeachRequest(id, spellId, level));
                    back();
                }));
            y += ROW_H;
        }
        y = panelY + LIST_TOP + rows * ROW_H;

        if (paged()) {
            AbstractButton prev = PopupTheme.button(btnX, y, BTN_H, BTN_H, Component.literal("<"),
                () -> turnPage(-1));
            prev.active = page > 0;
            addRenderableWidget(prev);
            AbstractButton next = PopupTheme.button(btnX + btnW - BTN_H, y, BTN_H, BTN_H,
                Component.literal(">"), () -> turnPage(1));
            next.active = page < pages - 1;
            addRenderableWidget(next);
            y += ROW_H;
        }

        addRenderableWidget(PopupTheme.button(btnX, y + 2, btnW, BTN_H,
            CommonComponents.GUI_BACK, this::back));
    }

    private void turnPage(int delta) {
        page += delta;
        this.rebuildWidgets();
    }

    private void back() {
        if (this.minecraft != null) this.minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g, mx, my, pt);
        PopupTheme.panel(g, panelX, panelY, panelW, panelH);
        int cx = panelX + panelW / 2;
        PopupTheme.centered(g, this.font, this.title, cx, panelY + 8, PopupTheme.header());
        if (listedTargets == 0) {
            PopupTheme.centered(g, this.font,
                Component.translatable("label.nomorespellbooks.teach_no_targets"),
                cx, panelY + LIST_TOP + (BTN_H - this.font.lineHeight) / 2 + 1, PopupTheme.second());
        }
        if (paged()) {
            int pagerY = panelY + LIST_TOP + PER_PAGE * ROW_H;
            String label = (page + 1) + " / " + PopupLayout.pageCount(listedTargets, PER_PAGE);
            PopupTheme.centered(g, this.font, Component.literal(label),
                cx, pagerY + (BTN_H - this.font.lineHeight) / 2 + 1, PopupTheme.second());
        }
        // Widgets drawn directly: super.render would draw the background a second time.
        for (var w : this.renderables) w.render(g, mx, my, pt);
    }

    @Override
    public void onClose() { back(); }

    @Override public boolean isPauseScreen() { return false; }
}
