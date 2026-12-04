package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.client.ui.CodexController.Row;
import com.nms.nomorespellbooks.client.ui.CodexController.Tab;
import com.nms.nomorespellbooks.data.SpellTask;
import com.nms.nomorespellbooks.logic.InstallRules;
import com.nms.nomorespellbooks.logic.PopupLayout;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Detail popup for one codex icon, on every tab: the spell's Iron's tooltip at the level shown, a
 * level control where the tab has one, and the tab's actions (Remove / Install + Unlearn / Learn /
 * Teach). Shows Cancel instead of the action while that spell's task runs, and greys everything but
 * Cancel and Back while a teaching session locks the codex. Closes back to the codex when its spell
 * leaves the tab.
 */
public class SpellDetailScreen extends Screen implements NmsRefreshable {

    private static final int PAD = 10;
    private static final int MIN_W = 200;
    private static final int MARGIN = 20;
    private static final int BTN_H = 18;
    private static final int SMALL = 14;
    private static final int LINE = 10;

    private final Screen codex;
    private final CodexController controller;
    private final Tab tab;
    private final String rowKey;

    private int panelX, panelY, panelW, panelH;
    private final List<Component> info = new ArrayList<>();
    private int levelRowY = -1, levelShown, levelHi;

    public SpellDetailScreen(Screen codex, CodexController controller, Tab tab, String rowKey) {
        super(Component.empty());
        this.codex = codex;
        this.controller = controller;
        this.tab = tab;
        this.rowKey = rowKey;
    }

    @Nullable
    private Row row() {
        for (Row r : controller.rows()) if (SpellGrid.key(r, tab).equals(rowKey)) return r;
        return null;
    }

    private Player player() { return this.minecraft != null ? this.minecraft.player : null; }

    private void back() { if (this.minecraft != null) this.minecraft.setScreen(codex); }

    @Override
    public void nmsRefresh() {
        if (codex instanceof NmsRefreshable r) r.nmsRefresh();
        if (controller.tab() != tab || row() == null) { back(); return; }
        this.rebuildWidgets();
    }

    /** Re-read the rows after a local change, then redraw (or close when the spell left the tab). */
    private void refreshLocal() {
        controller.rebuildRows("", player());
        if (row() == null) { back(); return; }
        this.rebuildWidgets();
    }

    @Override
    protected void init() {
        Row row = row();
        if (row == null || controller.tab() != tab) { back(); return; }

        // Rows are rebuilt with an empty search here so the popup can always find its spell; the codex
        // re-applies its own search when it is shown again.
        boolean locked = CodexController.locked();
        boolean busy = CodexController.busy();
        SpellTask task = CodexController.taskFor(row, tab);
        ResourceLocation id = row.id();
        int lo = Math.max(1, row.min());
        int hi = InstallRules.effectiveCap(row.max(), row.cap());
        int level = row.level();

        info.clear();
        if (tab == Tab.LEARN) {
            info.add(Component.literal("Scroll Lv " + row.level()).withStyle(ChatFormatting.GRAY));
            if (row.ticks() > 0) info.add(Component.literal("Learn time: " + CodexController.formatTicks(row.ticks())));
            if (row.locked()) info.add(IronsSpellsBridge.lockedMessage(row.spell()).copy().withStyle(ChatFormatting.RED));
        }
        info.addAll(IronsSpellsBridge.spellTooltip(row.spell(), Math.max(1, level), player()));
        if (CodexController.slotsEnabled() && (tab == Tab.INSTALLED || tab == Tab.LEARNED))
            info.add(Component.translatable("label.nomorespellbooks.slot_cost", CodexController.costOf(id, level)));
        if (task != null)
            info.add(Component.literal(CodexController.formatTicks(task.ticksLeft()) + " left").withStyle(ChatFormatting.AQUA));
        if (locked)
            info.add(Component.translatable("message.nomorespellbooks.teach_session_locked").withStyle(ChatFormatting.RED));

        // Buttons for this tab: [label, enabled, action]
        List<AbstractButton> actions = new ArrayList<>();
        if (task != null) {
            actions.add(button(CommonComponents.GUI_CANCEL, true, () -> { controller.cancelTask(); back(); }));
        } else {
            switch (tab) {
                case INSTALLED -> actions.add(button(Component.literal("Remove"), !locked,
                    () -> { controller.uninstall(id); back(); }));
                case LEARNED -> {
                    String install = row.ticks() > 0 ? "Install " + CodexController.formatTicks(row.ticks()) : "Install";
                    actions.add(button(Component.literal(install),
                        !locked && !busy && CodexController.fitsInstall(id, level),
                        () -> { controller.install(id, level); back(); }));
                    if (NmsClientData.unlearnEnabled)
                        actions.add(button(Component.literal("Unlearn"), !locked, () -> { controller.unlearn(id); back(); }));
                }
                case LEARN -> actions.add(button(Component.literal("Learn"), !locked && !busy && !row.locked(),
                    () -> { controller.learn(row.inventorySlot(), id, row.level()); back(); }));
                case TEACH -> actions.add(button(Component.literal("Teach"), !locked && !busy, () -> {
                    if (this.minecraft != null) this.minecraft.setScreen(new TeachTargetScreen(id, level, codex));
                }));
            }
        }
        actions.add(button(CommonComponents.GUI_BACK, true, this::back));

        boolean hasLevel = tab != Tab.LEARN && task == null;
        String levelText = "Lv " + level + " / " + hi;

        // Size: widest of the name line, every info line, the level row and the button row.
        int contentW = this.font.width(row.name()) + 20;
        for (Component c : info) contentW = Math.max(contentW, this.font.width(c));
        if (hasLevel) contentW = Math.max(contentW, SMALL * 2 + 12 + this.font.width(levelText));
        int buttonsW = 0;
        for (AbstractButton b : actions) buttonsW += b.getWidth() + 4;
        contentW = Math.max(contentW, buttonsW);
        panelW = PopupLayout.fitWidth(contentW, PAD, MIN_W, this.width, MARGIN);
        panelH = 26 + info.size() * LINE + 6 + (hasLevel ? SMALL + 6 : 0) + BTN_H + 10;
        panelX = (this.width - panelW) / 2;
        panelY = Math.max(4, (this.height - panelH) / 2);

        int y = panelY + 26 + info.size() * LINE + 6;
        levelRowY = -1;
        if (hasLevel) {
            levelRowY = y;
            levelShown = level;
            levelHi = hi;
            int cx = panelX + panelW / 2;
            int textW = this.font.width(levelText);
            boolean canMinus = !locked && level > lo;
            boolean canPlus = !locked && level < hi
                && (tab != Tab.INSTALLED || CodexController.fitsLevelChange(id, level, level + 1))
                && (tab != Tab.LEARNED || CodexController.fitsInstall(id, level + 1));
            AbstractButton minus = PopupTheme.button(cx - textW / 2 - 6 - SMALL, y, SMALL, SMALL,
                Component.literal("-"), () -> changeLevel(row, level - 1));
            minus.active = canMinus;
            AbstractButton plus = PopupTheme.button(cx + textW / 2 + 6, y, SMALL, SMALL,
                Component.literal("+"), () -> changeLevel(row, level + 1));
            plus.active = canPlus;
            addRenderableWidget(minus);
            addRenderableWidget(plus);
            y += SMALL + 6;
        }

        int bx = panelX + (panelW - (buttonsW - 4)) / 2;
        for (AbstractButton b : actions) {
            b.setPosition(bx, y);
            addRenderableWidget(b);
            bx += b.getWidth() + 4;
        }
    }

    private AbstractButton button(Component label, boolean enabled, Runnable action) {
        AbstractButton b = PopupTheme.button(0, 0, this.font.width(label) + 16, BTN_H, label, action);
        b.active = enabled;
        return b;
    }

    private void changeLevel(Row row, int level) {
        switch (tab) {
            case INSTALLED -> controller.setLevel(row.id(), level);
            case LEARNED -> controller.setChosenLevel(row.id(), level);
            case TEACH -> controller.setTeachLevel(row.id(), level);
            default -> { }
        }
        refreshLocal();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g, mx, my, pt);
        Row row = row();
        if (row == null) return;
        PopupTheme.panel(g, panelX, panelY, panelW, panelH);
        boolean shadow = !PopupTheme.book();

        int nameW = this.font.width(row.name()) + 20;
        int nx = panelX + (panelW - nameW) / 2;
        try {
            ResourceLocation icon = row.spell().getSpellIconResource();
            if (icon != null) g.blit(icon, nx, panelY + 6, 0f, 0f, 16, 16, 16, 16);
        } catch (Throwable ignored) {}
        g.drawString(this.font, row.name(), nx + 20, panelY + 10, PopupTheme.header(), shadow);

        int y = panelY + 26;
        for (Component c : info) {
            g.drawString(this.font, c, panelX + PAD, y, PopupTheme.second(), shadow);
            y += LINE;
        }

        if (levelRowY >= 0) {
            PopupTheme.centered(g, this.font, Component.literal("Lv " + levelShown + " / " + levelHi),
                panelX + panelW / 2, levelRowY + (SMALL - this.font.lineHeight) / 2 + 1, PopupTheme.header());
        }
        for (var w : this.renderables) w.render(g, mx, my, pt);
    }

    @Override
    public void onClose() { back(); }

    @Override public boolean isPauseScreen() { return false; }
}
