package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.client.ui.CodexController.Row;
import com.nms.nomorespellbooks.client.ui.CodexController.Tab;
import com.nms.nomorespellbooks.logic.DropRules;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Tensura-style RPG codex screen (uiStyle 0): tabs, search, and the {@link SpellGrid} of spell
 * icons. Rendering + input only; data and actions live in {@link CodexController}.
 */
public class CodexScreen extends Screen implements NmsRefreshable {

    private static final int WIN_W = 320;
    private static final int WIN_H = 200;
    private static final int LINE_H = 12;
    private static final long FOOTER_MS = 3000;

    private int left, top;
    private int listX, listY, listW, listH;

    private final CodexController controller = new CodexController();
    private final SpellGrid grid = new SpellGrid(GridStyle.PANEL, SpellGrid.Mode.SCROLL, new SpellGrid.Listener() {
        @Override public void onClick(Row row, int index) { openDetail(row); }
        @Override public void onDrop(Row row, int index, double mx, double my, int gap) { drop(row, index, mx, my, gap); }
    });
    private EditBox search;
    /** Survives {@link #init()}, which reruns whenever a popup returns to this screen. */
    private String searchValue = "";

    private final List<PanelButton> tabButtons = new ArrayList<>();

    @Nullable private Component footer;
    private long footerUntil;

    public CodexScreen() { super(Component.translatable("screen.nomorespellbooks.codex")); }

    private Player player() { return this.minecraft != null ? this.minecraft.player : null; }
    private boolean searching() { return !searchValue.trim().isEmpty(); }
    private List<Row> rows() { return controller.rows(); }
    CodexController controller() { return controller; }

    private void rebuildRows() {
        controller.rebuildRows(searchValue, player());
        grid.setRows(rows(), controller.tab());
    }

    @Override
    public void nmsRefresh() {
        Tab keep = controller.tab();
        int keepScroll = grid.scroll();
        this.rebuildWidgets();
        controller.restoreTab(keep);
        rebuildRows();
        grid.scroll(keepScroll);
        syncTabSelection();
    }

    @Override
    protected void init() {
        this.left = (this.width - WIN_W) / 2;
        this.top = (this.height - WIN_H) / 2;

        int pad = 6;
        int tabY = top + 22;
        int tabH = 16;

        Tab[] tabs = CodexController.visibleTabs();
        if (controller.tab() == Tab.TEACH && tabs.length == 3) controller.tab(Tab.INSTALLED);
        int tabW = (WIN_W - pad * 2 - 4 * (tabs.length - 1)) / tabs.length;

        tabButtons.clear();
        for (int i = 0; i < tabs.length; i++) {
            final Tab tab = tabs[i];
            tabButtons.add(addRenderableWidget(new PanelButton(left + pad + (tabW + 4) * i, tabY, tabW, tabH,
                Component.literal(CodexController.tabLabel(tab)), () -> switchTab(tab))));
        }

        int searchY = tabY + tabH + 4;
        int searchH = 14;
        search = new EditBox(this.font, left + pad + 1, searchY + 1, WIN_W - pad * 2 - 2, searchH - 2,
            Component.literal("Search"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setTextColor(Palette.TEXT_HEADER);
        search.setHint(Component.literal("Search…"));
        search.setValue(searchValue);
        search.setResponder(s -> { searchValue = s; rebuildRows(); });
        addRenderableWidget(search);

        this.listX = left + pad;
        this.listY = searchY + searchH + 4;
        this.listW = WIN_W - pad * 2;
        this.listH = (top + WIN_H - pad) - this.listY;

        layoutGrid();
        rebuildRows();
        syncTabSelection();
    }

    private boolean showSlotLine() { return controller.tab() == Tab.INSTALLED && CodexController.slotsEnabled(); }

    /** The grid sits inside the list well, below the slot line when it shows. */
    private void layoutGrid() {
        int lineH = showSlotLine() ? LINE_H : 0;
        grid.setArea(listX + 1, listY + 1 + lineH, listW - 2, listH - 2 - lineH);
    }

    private void switchTab(Tab t) {
        controller.tab(t);
        grid.resetPosition();
        layoutGrid();
        rebuildRows();
        syncTabSelection();
    }

    private void syncTabSelection() {
        Tab[] tabs = CodexController.visibleTabs();
        for (int i = 0; i < tabButtons.size() && i < tabs.length; i++) {
            tabButtons.get(i).selected(controller.tab() == tabs[i]);
        }
    }

    // ---- popup and drops ------------------------------------------------

    private void openDetail(Row row) {
        if (this.minecraft != null)
            this.minecraft.setScreen(new SpellDetailScreen(this, controller, controller.tab(),
                SpellGrid.key(row, controller.tab())));
    }

    /** Where a release landed: a tab button, the grid, outside the codex panel, or nowhere useful. */
    private DropRules.Target targetAt(double mx, double my) {
        Tab[] tabs = CodexController.visibleTabs();
        for (int i = 0; i < tabButtons.size() && i < tabs.length; i++)
            if (tabButtons.get(i).isMouseOver(mx, my)) return CodexController.targetOf(tabs[i]);
        if (grid.over(mx, my)) return DropRules.Target.GRID;
        if (mx < left || mx >= left + WIN_W || my < top || my >= top + WIN_H) return DropRules.Target.OUTSIDE;
        return DropRules.Target.NONE;
    }

    private void drop(Row row, int index, double mx, double my, int gap) {
        Component refusal = controller.drop(row, index, targetAt(mx, my), searching(), gap);
        if (refusal != null) showFooter(refusal);
        postAction();
    }

    void showFooter(Component message) {
        this.footer = message;
        this.footerUntil = Util.getMillis() + FOOTER_MS;
    }

    /** Optimistic refresh after an action (server sync also refreshes via nmsRefresh). */
    private void postAction() {
        Minecraft mc = this.minecraft;
        if (mc != null) mc.execute(() -> { if (mc.screen == this) rebuildRows(); });
    }

    // ---- drawing --------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g, mx, my, pt);
        layoutGrid();

        Palette.panel(g, left, top, WIN_W, WIN_H);
        g.fill(left + 1, top + 1, left + WIN_W - 1, top + 16, Palette.INNER_FILL);
        g.drawCenteredString(this.font, this.title, left + WIN_W / 2, top + 5, Palette.TEXT_HEADER);

        Palette.innerPanel(g, search.getX() - 1, search.getY() - 1, search.getWidth() + 2, search.getHeight() + 2);
        Palette.innerPanel(g, listX, listY, listW, listH);

        if (showSlotLine()) {
            int used = CodexController.slotsUsed(null), budget = CodexController.slotBudget();
            String line = Component.translatable("label.nomorespellbooks.slots", used, budget).getString();
            g.drawString(this.font, line, listX + 4, listY + 3,
                used > budget ? GridStyle.PANEL.warning() : Palette.TEXT_SECOND, false);
        }

        for (var w : this.renderables) w.render(g, mx, my, pt);
        renderDropTargets(g);
        grid.render(g, this.font, mx, my);
        renderFooter(g);
        grid.renderTooltip(g, this.font, mx, my);
    }

    /** Outlines the tab buttons that accept the icon being dragged. */
    private void renderDropTargets(GuiGraphics g) {
        if (grid.draggedRow() == null) return;
        Tab[] tabs = CodexController.visibleTabs();
        DropRules.Source source = CodexController.sourceOf(controller.tab());
        for (int i = 0; i < tabButtons.size() && i < tabs.length; i++) {
            if (DropRules.of(source, CodexController.targetOf(tabs[i]), searching()) == DropRules.Action.NONE) continue;
            PanelButton b = tabButtons.get(i);
            Palette.outline(g, b.getX() - 1, b.getY() - 1, b.getWidth() + 2, b.getHeight() + 2, GridStyle.PANEL.target());
        }
    }

    private void renderFooter(GuiGraphics g) {
        if (footer == null || Util.getMillis() > footerUntil) { footer = null; return; }
        int fy = listY + listH - LINE_H - 1;
        g.fill(listX + 1, fy, listX + listW - 1, listY + listH - 1, Palette.INNER_FILL);
        g.drawString(this.font, footer, listX + 4, fy + 2, GridStyle.PANEL.warning(), false);
    }

    // ---- input ----------------------------------------------------------

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (grid.mouseScrolled(mx, my, dy)) return true;
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        return grid.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (grid.mouseDragged(mx, my, button)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (grid.mouseReleased(mx, my, button)) return true;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scancode, int mods) {
        if (key == 256) { this.onClose(); return true; }
        if (search != null && search.isFocused() && search.keyPressed(key, scancode, mods)) return true;
        return super.keyPressed(key, scancode, mods);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (search != null && search.isFocused() && search.charTyped(c, mods)) return true;
        return super.charTyped(c, mods);
    }

    @Override public boolean isPauseScreen() { return false; }
}
