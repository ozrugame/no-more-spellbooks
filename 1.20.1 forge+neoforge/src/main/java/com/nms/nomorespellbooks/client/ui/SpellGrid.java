package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.bridge.IronsSpellsBridge;
import com.nms.nomorespellbooks.client.ui.CodexController.Row;
import com.nms.nomorespellbooks.client.ui.CodexController.Tab;
import com.nms.nomorespellbooks.data.SpellTask;
import com.nms.nomorespellbooks.logic.DragState;
import com.nms.nomorespellbooks.logic.IconGrid;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The codex icon grid, shared by both UI styles: ten icons per row, no grid lines, hover tooltip,
 * click and drag. The owning screen supplies the area, the rows and what a click or a drop means;
 * the arithmetic lives in {@link IconGrid} and the press/drag bookkeeping in {@link DragState}.
 */
public final class SpellGrid {

    public enum Mode { SCROLL, PAGED }

    public interface Listener {
        void onClick(Row row, int index);

        /** @param gap insertion index (0..rows) for a reorder, already offset by the page start */
        void onDrop(Row row, int index, double mx, double my, int gap);
    }

    private static final int INSET = (IconGrid.PITCH - IconGrid.ICON) / 2;
    private static final int SCROLLBAR_W = 4;

    private final GridStyle style;
    private final Mode mode;
    private final Listener listener;
    private final DragState drag = new DragState();

    private int x, y, w, h;
    private int scroll, page;
    private double mouseX, mouseY;
    private List<Row> rows = List.of();
    private Tab tab = Tab.INSTALLED;

    public SpellGrid(GridStyle style, Mode mode, Listener listener) {
        this.style = style;
        this.mode = mode;
        this.listener = listener;
    }

    public void setArea(int x, int y, int w, int h) {
        this.x = x; this.y = y; this.w = w; this.h = h;
        clamp();
    }

    /** New rows (after a tab switch, search or sync); cancels a drag whose icon is gone. */
    public void setRows(List<Row> rows, Tab tab) {
        this.rows = rows;
        this.tab = tab;
        Set<String> keys = new HashSet<>();
        for (Row r : rows) keys.add(key(r, tab));
        drag.retain(keys);
        clamp();
    }

    public static String key(Row row, Tab tab) {
        // A Learn icon is one scroll: if that slot now holds a different scroll, it is a different icon.
        return tab == Tab.LEARN ? "slot:" + row.inventorySlot() + ":" + row.id() + ":" + row.level()
            : row.id().toString();
    }

    public int scroll() { return scroll; }
    public void scroll(int s) { scroll = s; clamp(); }
    public int page() { return page; }
    public void page(int p) { page = p; clamp(); }
    public int pageCount() { return IconGrid.pageCount(rows.size(), rowsPerPage()); }
    public boolean dragging() { return drag.dragging(); }

    /** The row being dragged, or null. */
    @Nullable
    public Row draggedRow() {
        if (!drag.dragging()) return null;
        for (Row r : rows) if (key(r, tab).equals(drag.key())) return r;
        return null;
    }

    public void resetPosition() { scroll = 0; page = 0; }

    private int gridW() { return mode == Mode.SCROLL ? w - SCROLLBAR_W - 2 : w; }
    private int originX() { return x + Math.max(0, (gridW() - IconGrid.WIDTH) / 2); }
    private int originY() { return y + 2; }
    private int viewH() { return h - 2; }
    private int rowsPerPage() { return IconGrid.rowsPerPage(viewH()); }
    private int first() { return mode == Mode.PAGED ? IconGrid.pageStart(page, rowsPerPage()) : 0; }
    private int last() { return mode == Mode.PAGED ? IconGrid.pageEnd(page, rows.size(), rowsPerPage()) : rows.size(); }
    private int offsetY() { return mode == Mode.SCROLL ? scroll : 0; }

    private void clamp() {
        scroll = IconGrid.clampScroll(scroll, rows.size(), viewH());
        page = Math.max(0, Math.min(page, pageCount() - 1));
    }

    private boolean inArea(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    /** Index into {@code rows} under the point, or -1. */
    private int indexAt(double mx, double my) {
        if (!inArea(mx, my)) return -1;
        int local = IconGrid.indexAt(mx - originX(), my - originY() + offsetY(), last() - first());
        return local < 0 ? -1 : first() + local;
    }

    private int gapAt(double mx, double my) {
        return first() + IconGrid.insertionGap(mx - originX(), my - originY() + offsetY(), last() - first());
    }

    private int cellLeft(int index) { return originX() + IconGrid.cellX(index - first()); }
    private int cellTop(int index) { return originY() + IconGrid.cellY(index - first()) - offsetY(); }

    // ---- drawing ----------------------------------------------------------

    public void render(GuiGraphics g, Font font, int mx, int my) {
        this.mouseX = mx;
        this.mouseY = my;
        Row dragged = draggedRow();
        int hovered = drag.dragging() ? -1 : indexAt(mx, my);

        g.enableScissor(x, y, x + w, y + h);
        for (int i = first(); i < last(); i++) {
            int cx = cellLeft(i), cy = cellTop(i);
            if (cy + IconGrid.PITCH < y || cy > y + h) continue;
            Row row = rows.get(i);
            if (i == hovered) g.fill(cx + 2, cy + 2, cx + IconGrid.PITCH - 2, cy + IconGrid.PITCH - 2, style.hover());
            boolean faded = dragged != null && row == dragged;
            drawIcon(g, font, row, cx + INSET, cy + INSET, faded);
        }
        if (dragged != null && tab == Tab.INSTALLED && inArea(mx, my)) {
            int gap = gapAt(mx, my);
            int gx, gy;
            if (gap < last()) { gx = cellLeft(gap); gy = cellTop(gap); }
            else { gx = cellLeft(gap - 1) + IconGrid.PITCH; gy = cellTop(gap - 1); }
            g.fill(gx - 1, gy + 2, gx + 1, gy + IconGrid.PITCH - 2, style.marker());
        }
        g.disableScissor();

        if (mode == Mode.SCROLL) renderScrollbar(g);

        if (dragged != null) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            drawIcon(g, font, dragged, mx - IconGrid.ICON / 2, my - IconGrid.ICON / 2, false);
            g.pose().popPose();
        }
    }

    private void drawIcon(GuiGraphics g, Font font, Row row, int ix, int iy, boolean faded) {
        if (faded) g.setColor(1f, 1f, 1f, 0.35f);
        try {
            ResourceLocation icon = row.spell().getSpellIconResource();
            if (icon != null) g.blit(icon, ix, iy, 0f, 0f, IconGrid.ICON, IconGrid.ICON, IconGrid.ICON, IconGrid.ICON);
        } catch (Throwable ignored) {}
        if (faded) { g.setColor(1f, 1f, 1f, 1f); return; }

        if (row.locked()) {
            g.fill(ix, iy, ix + IconGrid.ICON, iy + IconGrid.ICON, style.lockTint());
            // a small padlock: shackle over a body, bottom-right
            int lx = ix + IconGrid.ICON - 6, ly = iy + IconGrid.ICON - 7;
            g.fill(lx + 1, ly, lx + 4, ly + 1, style.lockShackle());
            g.fill(lx + 1, ly, lx + 2, ly + 3, style.lockShackle());
            g.fill(lx + 3, ly, lx + 4, ly + 3, style.lockShackle());
            g.fill(lx, ly + 3, lx + 5, ly + 7, style.lockBody());
        }

        SpellTask task = CodexController.taskFor(row, tab);
        if (task != null) {
            int shade = (int) Math.ceil(IconGrid.ICON * (1 - task.progress()));
            if (shade > 0) g.fill(ix, iy, ix + IconGrid.ICON, iy + shade, style.progressShade());
        }

        if (tab == Tab.INSTALLED || tab == Tab.LEARN) {
            String badge = String.valueOf(row.level());
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.drawString(font, badge, ix + IconGrid.ICON + 1 - font.width(badge), iy + IconGrid.ICON - 7,
                style.badge(), true);
            g.pose().popPose();
        }
    }

    private void renderScrollbar(GuiGraphics g) {
        int max = IconGrid.maxScroll(rows.size(), viewH());
        int trackX = x + w - SCROLLBAR_W - 1;
        g.fill(trackX, y + 1, trackX + SCROLLBAR_W, y + h - 1, style.scrollTrack());
        if (max <= 0) return;
        int trackH = h - 2;
        int content = IconGrid.contentHeight(rows.size());
        int thumbH = Math.max(12, (int) ((long) trackH * trackH / Math.max(trackH, content)));
        int thumbY = y + 1 + (int) ((long) (trackH - thumbH) * scroll / max);
        g.fill(trackX, thumbY, trackX + SCROLLBAR_W, thumbY + thumbH, style.scrollThumb());
    }

    /** Name and level of the hovered icon; nothing while dragging. */
    public void renderTooltip(GuiGraphics g, Font font, int mx, int my) {
        if (drag.dragging()) return;
        int i = indexAt(mx, my);
        if (i < 0) return;
        Row row = rows.get(i);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(row.name()));
        String level = switch (tab) {
            case LEARN -> "Scroll Lv " + row.level();
            default -> "Lv " + row.level();
        };
        lines.add(Component.literal(level).withStyle(ChatFormatting.GRAY));
        if (row.locked())
            lines.add(IronsSpellsBridge.lockedMessage(row.spell()).copy().withStyle(ChatFormatting.RED));
        SpellTask task = CodexController.taskFor(row, tab);
        if (task != null)
            lines.add(Component.literal(CodexController.formatTicks(task.ticksLeft()) + " left")
                .withStyle(ChatFormatting.AQUA));
        g.renderComponentTooltip(font, lines, mx, my);
    }

    // ---- input ------------------------------------------------------------

    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return false;
        int i = indexAt(mx, my);
        if (i < 0) return false;
        // Teach icons have nowhere to go, so they never become a drag (spec: no drag on Teach).
        drag.press(key(rows.get(i), tab), mx, my, tab != Tab.TEACH);
        return true;
    }

    public boolean mouseDragged(double mx, double my, int button) {
        if (button != 0 || !drag.pressed()) return false;
        drag.move(mx, my);
        if (drag.dragging() && mode == Mode.SCROLL && mx >= x && mx < x + w) {
            if (my < y + 8) scroll(scroll - 4);
            else if (my > y + h - 8 && my < y + h + 16) scroll(scroll + 4);
        }
        return true;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        if (button != 0 || !drag.pressed()) return false;
        String key = drag.key();
        DragState.Result result = drag.release();
        int index = -1;
        for (int i = 0; i < rows.size(); i++) if (key(rows.get(i), tab).equals(key)) { index = i; break; }
        if (index < 0) return true;
        Row row = rows.get(index);
        if (result == DragState.Result.CLICK) listener.onClick(row, index);
        else if (result == DragState.Result.DROP) listener.onDrop(row, index, mx, my, gapAt(mx, my));
        return true;
    }

    public boolean mouseScrolled(double mx, double my, double dy) {
        if (mode != Mode.SCROLL || !inArea(mx, my)) return false;
        scroll(scroll - (int) (dy * IconGrid.PITCH));
        return true;
    }

    public boolean over(double mx, double my) { return inArea(mx, my); }
}
