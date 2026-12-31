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
import java.util.List;

/**
 * Minecraft-guidebook styled codex (uiStyle 1): a single wide open-book page drawn procedurally
 * (leather cover + one continuous parchment sheet), with the same features as {@link CodexScreen}.
 * Spells are a {@link SpellGrid} of icons, a page at a time; the arrows turn pages, and holding a
 * dragged icon over an arrow turns the page too. All data + actions come from the shared
 * {@link CodexController}.
 */
public class BookCodexScreen extends Screen implements NmsRefreshable {

    // ---- book geometry --------------------------------------------------
    private static final int BOOK_W = 340;
    private static final int BOOK_H = 208;
    private static final int COVER = 6;          // leather border thickness
    private static final int PAGE_MARGIN = 10;   // parchment inset from cover
    private static final int LINE_H = 12;
    /** Height of the Installed tab's preset bar (selector, Presets…, swap progress). */
    private static final int BAR_H = 16;
    private static final long FOOTER_MS = 3000;
    private static final long ARROW_HOLD_MS = 500;

    private int left, top;       // top-left of the book
    private int contentX, contentW;
    private int colTop;          // top y of the icon area
    private int titleY, dividerY, searchY;

    // tab hit-rects (computed in init; static within the header)
    private final int[] tabX = new int[4];
    private final int[] tabW = new int[4];
    private int tabY, tabH;

    private final CodexController controller = new CodexController();
    private final SpellGrid grid = new SpellGrid(GridStyle.BOOK, SpellGrid.Mode.PAGED, new SpellGrid.Listener() {
        @Override public void onClick(Row row, int index) { openDetail(row); }
        @Override public void onDrop(Row row, int index, double mx, double my, int gap) { drop(row, index, mx, my, gap); }
    });
    private EditBox search;
    /** Survives {@link #init()}, which reruns whenever a popup returns to this screen. */
    private String searchValue = "";

    @Nullable private Component footer;
    private long footerUntil;
    /** When a drag started hovering a page arrow (-1 = not hovering one). */
    private long arrowHoverSince = -1;

    public BookCodexScreen() { super(Component.translatable("screen.nomorespellbooks.codex")); }

    private Player player() { return this.minecraft != null ? this.minecraft.player : null; }
    private boolean searching() { return !searchValue.trim().isEmpty(); }
    private List<Row> rows() { return controller.rows(); }

    private void rebuildRows() {
        controller.rebuildRows(searchValue, player());
        grid.setRows(rows(), controller.tab());
    }

    // ---- lifecycle ------------------------------------------------------

    @Override
    public void nmsRefresh() {
        Tab keep = controller.tab();
        int keepPage = grid.page();
        this.rebuildWidgets();
        controller.restoreTab(keep);
        rebuildRows();
        grid.page(keepPage);
    }

    @Override
    protected void init() {
        this.left = (this.width - BOOK_W) / 2;
        this.top = (this.height - BOOK_H) / 2;

        this.contentX = left + COVER + PAGE_MARGIN;
        this.contentW = BOOK_W - 2 * (COVER + PAGE_MARGIN);

        this.titleY = top + 8;
        this.tabY = top + 20;
        this.tabH = 12;
        this.dividerY = top + 35;
        this.searchY = top + 39;
        this.colTop = top + 56;

        layoutTabs();

        int searchH = 11;
        search = PopupTheme.editBox(this.font, contentX + 2, searchY + 1, contentW - 4, searchH - 2,
            Component.literal("Search"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setTextColor(BookPalette.INK);
        search.setTextColorUneditable(BookPalette.INK_DISABLED);
        search.setHint(Component.literal("Search…"));
        search.setValue(searchValue);
        search.setResponder(s -> { searchValue = s; rebuildRows(); grid.page(0); });
        addRenderableWidget(search);

        if (controller.tab() == Tab.INSTALLED) addPresetBar();

        layoutGrid();
        rebuildRows();
    }

    /** Selector (opens the quick list), Presets… (manager), and Cancel while a swap runs. */
    private void addPresetBar() {
        int bx = contentX, by = colTop, bh = BAR_H - 3;
        var presets = CodexController.presets();
        int active = CodexController.activePreset();
        Component label = presets.isEmpty()
            ? Component.translatable("label.nomorespellbooks.presets_none")
            : Component.translatable("label.nomorespellbooks.preset_selector",
                active >= 0 && active < presets.size() ? presets.get(active).name()
                    : "—");
        int selW = this.font.width(label) + 12;
        addRenderableWidget(new BookButton(bx, by, selW, bh, label, () -> {
            if (this.minecraft != null)
                this.minecraft.setScreen(new PresetListPopup(this, controller, bx, by + bh + 1));
        }));
        Component manage = Component.translatable("label.nomorespellbooks.presets_manage");
        int manW = this.font.width(manage) + 10;
        addRenderableWidget(new BookButton(contentX + contentW - manW, by, manW, bh, manage, () -> {
            if (this.minecraft != null) this.minecraft.setScreen(new PresetsScreen(this, controller));
        }));
        var task = com.nms.nomorespellbooks.client.NmsClientData.task;
        if (task != null && task.isSwap()) {
            Component cancel = net.minecraft.network.chat.CommonComponents.GUI_CANCEL;
            int cw = this.font.width(cancel) + 10;
            addRenderableWidget(new BookButton(contentX + contentW - manW - 4 - cw, by, cw, bh, cancel, controller::cancelTask));
            swapBarX = bx + selW + 6;
            swapBarRight = contentX + contentW - manW - 4 - cw - 6;
        } else {
            swapBarX = swapBarRight = 0;
        }
    }

    private int swapBarX, swapBarRight;

    private int barH() { return controller.tab() == Tab.INSTALLED ? BAR_H : 0; }

    /** Centre the ink tabs across the top of the book. */
    private void layoutTabs() {
        Tab[] tabs = CodexController.visibleTabs();
        if (controller.tab() == Tab.TEACH && tabs.length == 3) controller.tab(Tab.INSTALLED);
        int pad = 5, gap = 6;
        int total = gap * (tabs.length - 1);
        for (int i = 0; i < tabs.length; i++) {
            tabW[i] = this.font.width(CodexController.tabLabel(tabs[i])) + pad * 2;
            total += tabW[i];
        }
        int x = left + BOOK_W / 2 - total / 2;
        for (int i = 0; i < tabs.length; i++) { tabX[i] = x; x += tabW[i] + gap; }
    }

    private boolean showSlotLine() { return controller.tab() == Tab.INSTALLED && CodexController.slotsEnabled(); }

    private void layoutGrid() {
        int top = barH() + (showSlotLine() ? LINE_H : 0);
        grid.setArea(contentX, colTop + top, contentW, arrowY() - 2 - colTop - top);
    }

    private void switchTab(Tab t) {
        controller.tab(t);
        grid.resetPosition();
        // The preset bar's buttons exist only on the Installed tab.
        this.rebuildWidgets();
    }

    private void turnPage(int delta) { grid.page(grid.page() + delta); }

    // ---- popup and drops ------------------------------------------------

    private void openDetail(Row row) {
        if (this.minecraft != null)
            this.minecraft.setScreen(new SpellDetailScreen(this, controller, controller.tab(),
                SpellGrid.key(row, controller.tab())));
    }

    private DropRules.Target targetAt(double mx, double my) {
        Tab[] tabs = CodexController.visibleTabs();
        for (int i = 0; i < tabs.length; i++)
            if (inRect(mx, my, tabX[i], tabY, tabW[i], tabH)) return CodexController.targetOf(tabs[i]);
        if (grid.over(mx, my)) return DropRules.Target.GRID;
        if (mx < left || mx >= left + BOOK_W || my < top || my >= top + BOOK_H) return DropRules.Target.OUTSIDE;
        return DropRules.Target.NONE;
    }

    private void drop(Row row, int index, double mx, double my, int gap) {
        Component refusal = controller.drop(row, index, targetAt(mx, my), searching(), gap);
        if (refusal != null) { footer = refusal; footerUntil = Util.getMillis() + FOOTER_MS; }
        postAction();
    }

    private void postAction() {
        Minecraft mc = this.minecraft;
        if (mc != null) mc.execute(() -> { if (mc.screen == this) rebuildRows(); });
    }

    // ---- rendering ------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g);
        layoutGrid();
        drawBook(g);

        PopupTheme.centered(g, this.font, this.title, left + BOOK_W / 2, titleY, BookPalette.INK);

        drawTabs(g, mx, my);

        // Header rule under the tabs.
        g.fill(contentX, dividerY, contentX + contentW, dividerY + 1, BookPalette.DIVIDER);
        // Search underline.
        g.fill(contentX, searchY + 11, contentX + contentW, searchY + 12, BookPalette.DIVIDER);

        if (showSlotLine()) {
            int used = CodexController.slotsUsed(null), budget = CodexController.slotBudget();
            String line = Component.translatable("label.nomorespellbooks.slots", used, budget).getString();
            g.drawString(this.font, line, contentX + 2, colTop + 2 + barH(),
                used > budget ? GridStyle.BOOK.warning() : BookPalette.INK_SECOND, false);
        }

        drawPageArrows(g, mx, my);
        holdArrowToTurn(mx, my);

        if (footer != null && Util.getMillis() <= footerUntil) {
            g.drawString(this.font, footer, left + BOOK_W / 2 - this.font.width(footer) / 2,
                top + BOOK_H - 16, GridStyle.BOOK.warning(), false);
        } else {
            footer = null;
            String pageStr = "Page " + (grid.page() + 1) + "/" + grid.pageCount();
            g.drawString(this.font, pageStr, left + BOOK_W / 2 - this.font.width(pageStr) / 2,
                top + BOOK_H - 16, BookPalette.INK_SECOND, false);
        }

        renderSwapProgress(g);
        for (var w : this.renderables) w.render(g, mx, my, pt);
        grid.render(g, this.font, mx, my);
        grid.renderTooltip(g, this.font, mx, my);
    }

    /** Thin ink bar and time left for a running preset swap, between the selector and Cancel. */
    private void renderSwapProgress(GuiGraphics g) {
        var task = com.nms.nomorespellbooks.client.NmsClientData.task;
        if (task == null || !task.isSwap() || swapBarRight - swapBarX < 30) return;
        String left = CodexController.formatTicks(task.ticksLeft());
        int barRight = swapBarRight - this.font.width(left) - 4;
        int y = colTop + (BAR_H - 3) / 2 - 2;
        g.fill(swapBarX, y, barRight, y + 4, BookPalette.INK_DISABLED);
        g.fill(swapBarX, y, swapBarX + (int) ((barRight - swapBarX) * task.progress()), y + 4, BookPalette.INK);
        g.drawString(this.font, left, barRight + 4, y - 2, BookPalette.INK_SECOND, false);
    }

    /** While dragging, resting on a page arrow for half a second turns the page. */
    private void holdArrowToTurn(int mx, int my) {
        if (!grid.dragging()) { arrowHoverSince = -1; return; }
        int dir = 0;
        if (hasPrev() && inRect(mx, my, prevArrowX(), arrowY(), 12, 12)) dir = -1;
        else if (hasNext() && inRect(mx, my, nextArrowX(), arrowY(), 12, 12)) dir = 1;
        if (dir == 0) { arrowHoverSince = -1; return; }
        long now = Util.getMillis();
        if (arrowHoverSince < 0) arrowHoverSince = now;
        else if (now - arrowHoverSince >= ARROW_HOLD_MS) { turnPage(dir); arrowHoverSince = now; }
    }

    private void drawBook(GuiGraphics g) {
        // Leather cover + outline.
        if (!UiTheme.draw(g, left, top, BOOK_W, BOOK_H, "book/cover")) {
            g.fill(left, top, left + BOOK_W, top + BOOK_H, BookPalette.COVER);
            Palette.outline(g, left, top, BOOK_W, BOOK_H, BookPalette.COVER_EDGE);
        }

        if (UiTheme.draw(g, left + COVER, top + COVER, BOOK_W - 2 * COVER, BOOK_H - 2 * COVER, "book/page")) return;
        int pTop = top + COVER, pBot = top + BOOK_H - COVER;
        // One continuous parchment sheet.
        g.fill(left + COVER, pTop, left + BOOK_W - COVER, pBot, BookPalette.PAGE);
        // Subtle inner shadow along the top/bottom cover edge for depth.
        g.fill(left + COVER, pTop, left + BOOK_W - COVER, pTop + 1, BookPalette.PAGE_EDGE);
        g.fill(left + COVER, pBot - 1, left + BOOK_W - COVER, pBot, BookPalette.PAGE_EDGE);
    }

    private void drawTabs(GuiGraphics g, int mx, int my) {
        Tab[] tabs = CodexController.visibleTabs();
        DropRules.Source source = CodexController.sourceOf(controller.tab());
        boolean dragging = grid.draggedRow() != null;
        for (int i = 0; i < tabs.length; i++) {
            String label = CodexController.tabLabel(tabs[i]);
            boolean sel = controller.tab() == tabs[i];
            boolean hover = inRect(mx, my, tabX[i], tabY, tabW[i], tabH);
            if (!UiTheme.draw(g, tabX[i], tabY, tabW[i], tabH,
                    "book/tab" + (sel ? "_selected" : hover ? "_hover" : ""), "book/tab")) {
                if (sel) g.fill(tabX[i], tabY, tabX[i] + tabW[i], tabY + tabH, BookPalette.TAB_SEL);
                else if (hover) g.fill(tabX[i], tabY, tabX[i] + tabW[i], tabY + tabH, BookPalette.ROW_HOVER);
                // Every tab is framed so it reads as clickable.
                Palette.outline(g, tabX[i], tabY, tabW[i], tabH, BookPalette.BTN_BORDER);
            }
            // A tab that accepts the icon being dragged gets a second, darker frame.
            if (dragging && DropRules.of(source, CodexController.targetOf(tabs[i]), searching()) != DropRules.Action.NONE)
                Palette.outline(g, tabX[i] - 1, tabY - 1, tabW[i] + 2, tabH + 2, GridStyle.BOOK.target());
            int tc = sel ? BookPalette.INK : (hover ? BookPalette.INK : BookPalette.INK_SECOND);
            int tw = this.font.width(label);
            g.drawString(this.font, label, tabX[i] + (tabW[i] - tw) / 2,
                tabY + (tabH - this.font.lineHeight) / 2 + 1, tc, false);
        }
    }

    private int arrowY() { return top + BOOK_H - 18; }
    private int prevArrowX() { return contentX; }
    private int nextArrowX() { return contentX + contentW - 12; }
    private boolean hasPrev() { return grid.page() > 0; }
    private boolean hasNext() { return grid.page() < grid.pageCount() - 1; }

    private void drawPageArrows(GuiGraphics g, int mx, int my) {
        if (hasPrev()) {
            int x = prevArrowX(), y = arrowY();
            arrow(g, x, y, false, inRect(mx, my, x, y, 12, 12));
        }
        if (hasNext()) {
            int x = nextArrowX(), y = arrowY();
            arrow(g, x, y, true, inRect(mx, my, x, y, 12, 12));
        }
    }

    /** Filled triangle inside a 12x12 box; {@code right} true points right, else left. */
    private void arrow(GuiGraphics g, int bx, int by, boolean right, boolean hover) {
        String name = right ? "book/arrow_right" : "book/arrow_left";
        if (UiTheme.draw(g, bx, by, 12, 12, name + (hover ? "_hover" : ""), name)) return;
        int colour = hover ? BookPalette.INK : BookPalette.INK_SECOND;
        int w = 7, h = 9;
        int ox = bx + (12 - w) / 2, oy = by + (12 - h) / 2;
        int cy = oy + h / 2;
        for (int c = 0; c < w; c++) {
            int half = right ? ((w - 1 - c) * (h / 2)) / (w - 1) : (c * (h / 2)) / (w - 1);
            g.fill(ox + c, cy - half, ox + c + 1, cy + half + 1, colour);
        }
    }

    private boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    /**
     * Unused since the icon grid (1.5.0). Kept because TCOE Core ("classes" 0.0.3) injects into it
     * with require=1, and the game crashes at launch if it is missing. Do not rename or remove.
     */
    @SuppressWarnings("unused")
    private List<?> controlsFor(Row row, int x, int y, int w) { return List.of(); }

    // ---- input ----------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0) return false;

        Tab[] tabs = CodexController.visibleTabs();
        for (int i = 0; i < tabs.length; i++) {
            if (inRect(mx, my, tabX[i], tabY, tabW[i], tabH)) { switchTab(tabs[i]); return true; }
        }
        if (hasPrev() && inRect(mx, my, prevArrowX(), arrowY(), 12, 12)) { turnPage(-1); return true; }
        if (hasNext() && inRect(mx, my, nextArrowX(), arrowY(), 12, 12)) { turnPage(1); return true; }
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
    public boolean mouseScrolled(double mx, double my, double dy) {
        if (grid.over(mx, my) && dy != 0) { turnPage(dy < 0 ? 1 : -1); return true; }
        return super.mouseScrolled(mx, my, dy);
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
