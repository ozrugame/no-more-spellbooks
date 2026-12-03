package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.NmsClientData;
import com.nms.nomorespellbooks.client.ui.CodexController.Row;
import com.nms.nomorespellbooks.client.ui.CodexController.Tab;
import com.nms.nomorespellbooks.data.SpellTask;
import com.nms.nomorespellbooks.logic.InstallRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Minecraft-guidebook styled codex (uiStyle 1): a single wide open-book page drawn procedurally
 * (leather cover + one continuous parchment sheet), with the same features as {@link CodexScreen}.
 * Rows are a single full-width column (6 per page); page-turn arrows advance a page. All data +
 * actions come from the shared {@link CodexController}.
 */
public class BookCodexScreen extends Screen implements NmsRefreshable {

    // ---- book geometry --------------------------------------------------
    private static final int BOOK_W = 340;
    private static final int BOOK_H = 208;
    private static final int COVER = 6;          // leather border thickness
    private static final int PAGE_MARGIN = 10;   // parchment inset from cover
    private static final int ROW_H = 22;
    private static final int ICON = 16;
    private static final int ROWS_PER_PAGE = 6;

    private int left, top;       // top-left of the book
    private int contentX, contentW;
    private int colTop;          // top y of the row area
    private int titleY, dividerY, searchY;

    // tab hit-rects (computed in init; static within the header)
    private final int[] tabX = new int[4];
    private final int[] tabW = new int[4];
    private int tabY, tabH;

    private final CodexController controller = new CodexController();
    private EditBox search;
    private int page = 0;

    // drag-to-reorder (Installed tab): global row index being dragged, or -1
    private int dragIndex = -1;

    public BookCodexScreen() { super(Component.translatable("screen.nomorespellbooks.codex")); }

    private Player player() { return this.minecraft != null ? this.minecraft.player : null; }
    private String searchText() { return search != null ? search.getValue() : ""; }
    private List<Row> rows() { return controller.rows(); }
    private void rebuildRows() { controller.rebuildRows(searchText(), player()); }

    private int pageCount() { return Math.max(1, (rows().size() + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE); }
    private void clampPage() { page = Math.max(0, Math.min(page, pageCount() - 1)); }
    private int pageStart() { return Math.min(rows().size(), page * ROWS_PER_PAGE); }
    private int pageEnd() { return Math.min(rows().size(), page * ROWS_PER_PAGE + ROWS_PER_PAGE); }

    // ---- lifecycle ------------------------------------------------------

    @Override
    public void nmsRefresh() {
        String text = searchText();
        Tab keep = controller.tab();
        int keepPage = page;
        this.rebuildWidgets();
        controller.restoreTab(keep);
        if (search != null) search.setValue(text);
        rebuildRows();
        page = keepPage;
        clampPage();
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
        search = new EditBox(this.font, contentX + 2, searchY + 1, contentW - 4, searchH - 2,
            Component.literal("Search"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setTextColor(BookPalette.INK);
        search.setTextColorUneditable(BookPalette.INK_DISABLED);
        search.setHint(Component.literal("Search…"));
        search.setResponder(s -> { rebuildRows(); page = 0; });
        addRenderableWidget(search);

        rebuildRows();
        clampPage();
    }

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

    private void switchTab(Tab t) {
        controller.tab(t);
        page = 0;
        rebuildRows();
    }

    private void turnPage(int delta) {
        page = Math.max(0, Math.min(page + delta, pageCount() - 1));
    }

    private boolean reorderable() {
        return controller.tab() == Tab.INSTALLED && rows().size() > 1
            && (search == null || search.getValue().trim().isEmpty());
    }

    // ---- rendering ------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g, mx, my, pt);
        drawBook(g);

        g.drawCenteredString(this.font, this.title, left + BOOK_W / 2, titleY, BookPalette.INK);

        drawTabs(g, mx, my);

        // Header rule under the tabs.
        g.fill(contentX, dividerY, contentX + contentW, dividerY + 1, BookPalette.DIVIDER);
        // Search underline.
        g.fill(contentX, searchY + 11, contentX + contentW, searchY + 12, BookPalette.DIVIDER);

        // Rows: single full-width column.
        List<Row> rs = rows();
        int start = pageStart(), end = pageEnd();
        for (int i = start; i < end; i++) {
            int rowTop = colTop + (i - start) * ROW_H;
            renderRow(g, rs.get(i), i, contentX, rowTop, contentW, mx, my);
        }

        // Insertion indicator while dragging.
        if (dragIndex >= 0) {
            int gap = dragTargetGap(my);
            int lineY = colTop + (gap - start) * ROW_H;
            g.fill(contentX, lineY - 1, contentX + contentW, lineY + 1, BookPalette.INSERT_LINE);
        }

        drawPageArrows(g, mx, my);

        String pageStr = "Page " + (page + 1) + "/" + pageCount();
        g.drawString(this.font, pageStr, left + BOOK_W / 2 - this.font.width(pageStr) / 2,
            top + BOOK_H - 13, BookPalette.INK_SECOND, false);

        // Loadout usage against the nmsMaxInstalledSpells game rule (hidden when unlimited).
        int cap = NmsClientData.maxInstalled;
        if (cap > 0) {
            String usage = NmsClientData.INSTALLED.size() + "/" + cap;
            g.drawString(this.font, usage, contentX + contentW - this.font.width(usage),
                top + BOOK_H - 13,
                NmsClientData.INSTALLED.size() >= cap ? BookPalette.INK_DISABLED : BookPalette.INK_SECOND,
                false);
        }

        for (var w : this.renderables) w.render(g, mx, my, pt);

        if (dragIndex < 0) renderHoverTooltip(g, mx, my);
    }

    private void drawBook(GuiGraphics g) {
        // Leather cover + outline.
        g.fill(left, top, left + BOOK_W, top + BOOK_H, BookPalette.COVER);
        Palette.outline(g, left, top, BOOK_W, BOOK_H, BookPalette.COVER_EDGE);

        int pTop = top + COVER, pBot = top + BOOK_H - COVER;
        // One continuous parchment sheet.
        g.fill(left + COVER, pTop, left + BOOK_W - COVER, pBot, BookPalette.PAGE);
        // Subtle inner shadow along the top/bottom cover edge for depth.
        g.fill(left + COVER, pTop, left + BOOK_W - COVER, pTop + 1, BookPalette.PAGE_EDGE);
        g.fill(left + COVER, pBot - 1, left + BOOK_W - COVER, pBot, BookPalette.PAGE_EDGE);
    }

    private void drawTabs(GuiGraphics g, int mx, int my) {
        Tab[] tabs = CodexController.visibleTabs();
        for (int i = 0; i < tabs.length; i++) {
            String label = CodexController.tabLabel(tabs[i]);
            boolean sel = controller.tab() == tabs[i];
            boolean hover = inRect(mx, my, tabX[i], tabY, tabW[i], tabH);
            if (sel) g.fill(tabX[i], tabY, tabX[i] + tabW[i], tabY + tabH, BookPalette.TAB_SEL);
            else if (hover) g.fill(tabX[i], tabY, tabX[i] + tabW[i], tabY + tabH, BookPalette.ROW_HOVER);
            // Every tab is framed so it reads as clickable.
            Palette.outline(g, tabX[i], tabY, tabW[i], tabH, BookPalette.BTN_BORDER);
            int tc = sel ? BookPalette.INK : (hover ? BookPalette.INK : BookPalette.INK_SECOND);
            int tw = this.font.width(label);
            g.drawString(this.font, label, tabX[i] + (tabW[i] - tw) / 2,
                tabY + (tabH - this.font.lineHeight) / 2 + 1, tc, false);
        }
    }

    private void renderRow(GuiGraphics g, Row row, int globalIdx, int x, int y, int w, int mx, int my) {
        boolean hover = mx >= x && mx <= x + w && my >= y && my <= y + ROW_H;
        if (hover) g.fill(x, y, x + w, y + ROW_H, BookPalette.ROW_HOVER);
        if (globalIdx == dragIndex) g.fill(x, y, x + w, y + ROW_H, BookPalette.ROW_HOVER);

        boolean gripEnabled = reorderable();
        int gripOff = (controller.tab() == Tab.INSTALLED) ? 8 : 0;
        if (controller.tab() == Tab.INSTALLED) {
            int gc = gripEnabled ? BookPalette.INK_SECOND : BookPalette.INK_DISABLED;
            int gx = x + 1, gy = y + ROW_H / 2 - 3;
            for (int k = 0; k < 3; k++) g.fill(gx, gy + k * 3, gx + 5, gy + k * 3 + 1, gc);
        }

        int iconX = x + 1 + gripOff;
        int iconY = y + (ROW_H - ICON) / 2;
        try {
            ResourceLocation icon = row.spell().getSpellIconResource();
            if (icon != null) g.blit(icon, iconX, iconY, 0f, 0f, ICON, ICON, ICON, ICON);
        } catch (Throwable ignored) {}

        int textX = iconX + ICON + 3;
        int textRight = controlsLeft(row, x, w);
        int nameColour = row.locked() ? BookPalette.INK_DISABLED : BookPalette.INK;
        g.drawString(this.font, trim(row.name(), textRight - textX - 2), textX, y + 3, nameColour, false);

        SpellTask task = CodexController.taskFor(row, controller.tab());
        if (task != null) {
            renderProgress(g, textX, y + 13, textRight - textX - 2, task);
        } else {
            g.drawString(this.font, trim(row.detail(), textRight - textX - 2), textX, y + 12,
                BookPalette.INK_SECOND, false);
        }

        for (Ctrl c : controlsFor(row, x, y, w)) {
            boolean ch = mx >= c.x && mx <= c.x + c.w && my >= c.y && my <= c.y + c.h;
            int tc = c.enabled ? (ch ? BookPalette.INK : BookPalette.INK_SECOND) : BookPalette.INK_DISABLED;
            Palette.outline(g, c.x, c.y, c.w, c.h, c.enabled ? BookPalette.BTN_BORDER : BookPalette.INK_DISABLED);
            if (ch && c.enabled) g.fill(c.x + 1, c.y + 1, c.x + c.w - 1, c.y + c.h - 1, BookPalette.ROW_HOVER);
            int tw = this.font.width(c.label);
            g.drawString(this.font, c.label, c.x + (c.w - tw) / 2, c.y + (c.h - this.font.lineHeight) / 2 + 1, tc, false);
        }
    }

    private String trim(String s, int maxPx) {
        if (maxPx <= 0) return "";
        if (this.font.width(s) <= maxPx) return s;
        while (s.length() > 1 && this.font.width(s + "…") > maxPx) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    /** Ink-on-parchment progress bar, drawn in place of the detail line while a row is researching. */
    private void renderProgress(GuiGraphics g, int x, int y, int w, SpellTask task) {
        String label = CodexController.formatTicks(task.ticksLeft()) + " left";
        int labelW = this.font.width(label) + 4;
        int barW = Math.max(8, w - labelW);
        int filled = (int) (barW * task.progress());
        Palette.outline(g, x, y, barW, 4, BookPalette.BTN_BORDER);
        if (filled > 0) g.fill(x + 1, y + 1, x + Math.max(1, filled) - 1, y + 3, BookPalette.INK_SECOND);
        g.drawString(this.font, label, x + barW + 4, y - 1, BookPalette.INK_SECOND, false);
    }

    private record Ctrl(int x, int y, int w, int h, String label, boolean enabled, Runnable action) {}

    private String learnLabel(Row row) {
        if (row.locked()) return "Locked";
        return row.ticks() > 0 ? "Learn " + CodexController.formatTicks(row.ticks()) : "Learn";
    }

    private String installLabel(Row row) {
        return row.ticks() > 0 ? "Install " + CodexController.formatTicks(row.ticks()) : "Install";
    }

    /** Left edge of the control cluster, so the name text can be trimmed to fit. */
    private int controlsLeft(Row row, int x, int w) {
        int right = x + w - 1;
        if (CodexController.taskFor(row, controller.tab()) != null) {
            return right - (this.font.width("Cancel") + 6);
        }
        return switch (controller.tab()) {
            case INSTALLED -> right - 12 - 2 - 12 - 2 - 12; // - + x
            case LEARNED -> right - (this.font.width(installLabel(row)) + 6) - 2 - (this.font.width("Unlearn") + 6);
            case LEARN -> right - (this.font.width(learnLabel(row)) + 6);
            case TEACH -> right - (this.font.width("Teach") + 6) - 2 - 12 - 2 - 12;
        };
    }

    private List<Ctrl> controlsFor(Row row, int x, int y, int w) {
        List<Ctrl> out = new ArrayList<>();
        int cyy = y + (ROW_H - 12) / 2;
        int right = x + w - 1;

        // While this row is being researched the only sensible action is to abandon it.
        SpellTask task = CodexController.taskFor(row, controller.tab());
        if (task != null) {
            int cw = this.font.width("Cancel") + 6;
            out.add(new Ctrl(right - cw, cyy, cw, 12, "Cancel", true, controller::cancelTask));
            return out;
        }

        switch (controller.tab()) {
            case INSTALLED -> {
                int effCap = InstallRules.effectiveCap(row.max(), row.cap());
                int lo = Math.max(1, row.min());
                int remW = 12;
                int remX = right - remW;
                out.add(new Ctrl(remX, cyy, remW, 12, "x", true, () -> controller.uninstall(row.id())));
                int plusX = remX - 2 - 12;
                boolean canPlus = row.level() < effCap;
                out.add(new Ctrl(plusX, cyy, 12, 12, "+", canPlus, () -> {
                    int lvl = InstallRules.clampLevel(row.level() + 1, lo, row.max(), row.cap());
                    controller.setLevel(row.id(), lvl);
                }));
                int minusX = plusX - 2 - 12;
                boolean canMinus = row.level() > lo;
                out.add(new Ctrl(minusX, cyy, 12, 12, "-", canMinus, () -> {
                    int lvl = InstallRules.clampLevel(row.level() - 1, lo, row.max(), row.cap());
                    controller.setLevel(row.id(), lvl);
                }));
            }
            case LEARNED -> {
                int lo = Math.max(1, row.min());
                int lvl = InstallRules.clampLevel(row.cap(), lo, row.max(), row.cap());
                String label = installLabel(row);
                int insW = this.font.width(label) + 6;
                int insX = right - insW;
                // One task at a time: with research already running, a second Install would be refused.
                out.add(new Ctrl(insX, cyy, insW, 12, label, !CodexController.busy(),
                    () -> controller.install(row.id(), lvl)));
                int unW = this.font.width("Unlearn") + 6;
                int unX = insX - 2 - unW;
                out.add(new Ctrl(unX, cyy, unW, 12, "Unlearn", true, () -> controller.unlearn(row.id())));
            }
            case LEARN -> {
                String label = learnLabel(row);
                int btnW = this.font.width(label) + 6;
                int btnX = right - btnW;
                final int slot = row.inventorySlot();
                final ResourceLocation id = row.id();
                final int level = row.level();
                boolean enabled = !row.locked() && !CodexController.busy();
                out.add(new Ctrl(btnX, cyy, btnW, 12, label, enabled,
                    () -> controller.learn(slot, id, level)));
            }
            case TEACH -> {
                int hi = Math.min(row.max(), row.cap());
                int lo = Math.max(1, row.min());
                int btnW = this.font.width("Teach") + 6;
                int btnX = right - btnW;
                final ResourceLocation id = row.id();
                final int level = row.level();
                out.add(new Ctrl(btnX, cyy, btnW, 12, "Teach", !CodexController.busy(), () -> {
                    if (this.minecraft != null)
                        this.minecraft.setScreen(new TeachTargetScreen(id, level, this));
                }));
                int plusX = btnX - 2 - 12;
                out.add(new Ctrl(plusX, cyy, 12, 12, "+", level < hi,
                    () -> controller.setTeachLevel(id, level + 1)));
                int minusX = plusX - 2 - 12;
                out.add(new Ctrl(minusX, cyy, 12, 12, "-", level > lo,
                    () -> controller.setTeachLevel(id, level - 1)));
            }
        }
        return out;
    }

    // ---- page-turn arrows (drawn + hit-tested manually) -----------------

    private int arrowY() { return top + BOOK_H - 18; }
    private int prevArrowX() { return contentX; }
    private int nextArrowX() { return contentX + contentW - 12; }
    private boolean hasPrev() { return page > 0; }
    private boolean hasNext() { return page < pageCount() - 1; }

    private void drawPageArrows(GuiGraphics g, int mx, int my) {
        if (hasPrev()) {
            int x = prevArrowX(), y = arrowY();
            arrow(g, x, y, false, inRect(mx, my, x, y, 12, 12) ? BookPalette.INK : BookPalette.INK_SECOND);
        }
        if (hasNext()) {
            int x = nextArrowX(), y = arrowY();
            arrow(g, x, y, true, inRect(mx, my, x, y, 12, 12) ? BookPalette.INK : BookPalette.INK_SECOND);
        }
    }

    /** Filled triangle inside a 12x12 box; {@code right} true points right, else left. */
    private void arrow(GuiGraphics g, int bx, int by, boolean right, int colour) {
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

    // ---- tooltip --------------------------------------------------------

    private void renderHoverTooltip(GuiGraphics g, int mx, int my) {
        int idx = rowAt(mx, my);
        if (idx < 0) return;
        Row row = rows().get(idx);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(row.name()));
        if (row.locked()) {
            lines.add(IronsSpellsBridge.lockedMessage(row.spell())
                .copy().withStyle(net.minecraft.ChatFormatting.RED));
        }
        lines.addAll(IronsSpellsBridge.spellTooltip(row.spell(), Math.max(1, row.level()), player()));
        if (!lines.isEmpty()) g.renderComponentTooltip(this.font, lines, mx, my);
    }

    /** Global row index under the pointer, or -1. */
    private int rowAt(double mx, double my) {
        if (mx < contentX || mx > contentX + contentW) return -1;
        int start = pageStart(), end = pageEnd();
        for (int i = start; i < end; i++) {
            int rowTop = colTop + (i - start) * ROW_H;
            if (my >= rowTop && my <= rowTop + ROW_H) return i;
        }
        return -1;
    }

    // ---- input ----------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0) return false;

        // Tabs.
        Tab[] tabs = CodexController.visibleTabs();
        for (int i = 0; i < tabs.length; i++) {
            if (inRect(mx, my, tabX[i], tabY, tabW[i], tabH)) { switchTab(tabs[i]); return true; }
        }

        // Page arrows.
        if (hasPrev() && inRect(mx, my, prevArrowX(), arrowY(), 12, 12)) { turnPage(-1); return true; }
        if (hasNext() && inRect(mx, my, nextArrowX(), arrowY(), 12, 12)) { turnPage(1); return true; }

        // Rows.
        if (mx >= contentX && mx <= contentX + contentW) {
            List<Row> rs = rows();
            int start = pageStart(), end = pageEnd();
            for (int i = start; i < end; i++) {
                int rowTop = colTop + (i - start) * ROW_H;
                if (my < rowTop || my > rowTop + ROW_H) continue;
                // Grip → start reorder.
                if (reorderable() && mx >= contentX && mx <= contentX + 6) {
                    dragIndex = i;
                    return true;
                }
                for (Ctrl c : controlsFor(rs.get(i), contentX, rowTop, contentW)) {
                    if (c.enabled() && inRect(mx, my, c.x(), c.y(), c.w(), c.h())) {
                        c.action().run();
                        postAction();
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Insertion gap as a GLOBAL index, constrained to the current page. */
    private int dragTargetGap(double my) {
        int start = pageStart(), end = pageEnd();
        int rel = (int) Math.floor((my - colTop + ROW_H / 2.0) / ROW_H);
        int gap = start + Math.max(0, Math.min(rel, end - start));
        return Math.max(start, Math.min(gap, end));
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragIndex >= 0 && button == 0) {
            controller.applyReorder(dragIndex, dragTargetGap(my));
            rebuildRows();
            clampPage();
            dragIndex = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    private void postAction() {
        Minecraft mc = this.minecraft;
        if (mc != null) mc.execute(() -> {
            if (mc.screen == this) { rebuildRows(); clampPage(); }
        });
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
