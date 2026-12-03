package com.nms.nomorespellbooks.logic;

/**
 * Arithmetic for the codex icon grid, shared by both UI styles: ten icons per row on a fixed pitch.
 * Coordinates are relative to the grid's top-left corner, with any scroll already added to {@code y}.
 * Pure so it can be unit-tested without loading Minecraft.
 */
public final class IconGrid {
    private IconGrid() {}

    public static final int COLUMNS = 10;
    public static final int PITCH = 24;
    public static final int ICON = 16;
    /** A press only becomes a drag once the pointer has moved further than this. */
    public static final int DRAG_THRESHOLD = 3;
    public static final int WIDTH = COLUMNS * PITCH;

    public static int rows(int count) { return (Math.max(0, count) + COLUMNS - 1) / COLUMNS; }

    public static int cellX(int index) { return (index % COLUMNS) * PITCH; }

    public static int cellY(int index) { return (index / COLUMNS) * PITCH; }

    /** Index of the icon whose cell contains the point, or -1 when there is none. */
    public static int indexAt(double x, double y, int count) {
        if (x < 0 || y < 0 || x >= WIDTH) return -1;
        int index = (int) (y / PITCH) * COLUMNS + (int) (x / PITCH);
        return index < count ? index : -1;
    }

    /**
     * Where a dropped icon would be inserted, as an index into the list before the move (0..count):
     * the left half of cell {@code i} means "before i", the right half "after i", and anything past
     * the last icon means the end.
     */
    public static int insertionGap(double x, double y, int count) {
        if (count <= 0) return 0;
        int row = y < 0 ? 0 : (int) (y / PITCH);
        if (row >= rows(count)) return count;
        double cx = Math.max(0, x);
        int col = Math.min(COLUMNS, (int) (cx / PITCH));
        int gap = row * COLUMNS + col;
        if (col < COLUMNS && cx - col * PITCH >= PITCH / 2.0) gap++;
        return Math.min(gap, count);
    }

    public static int contentHeight(int count) { return rows(count) * PITCH; }

    public static int maxScroll(int count, int viewH) { return Math.max(0, contentHeight(count) - viewH); }

    public static int clampScroll(int scroll, int count, int viewH) {
        return Math.max(0, Math.min(scroll, maxScroll(count, viewH)));
    }

    public static boolean isDrag(double dx, double dy) {
        return dx * dx + dy * dy > DRAG_THRESHOLD * DRAG_THRESHOLD;
    }

    public static int rowsPerPage(int viewH) { return Math.max(1, viewH / PITCH); }

    public static int pageCount(int count, int rowsPerPage) {
        int rpp = Math.max(1, rowsPerPage);
        return Math.max(1, (rows(count) + rpp - 1) / rpp);
    }

    public static int pageStart(int page, int rowsPerPage) { return Math.max(0, page) * rowsPerPage * COLUMNS; }

    public static int pageEnd(int page, int count, int rowsPerPage) {
        return Math.min(count, pageStart(page, rowsPerPage) + rowsPerPage * COLUMNS);
    }
}
