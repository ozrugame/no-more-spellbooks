package com.nms.nomorespellbooks.logic;

/** Pure layout arithmetic for the teaching popups: paging a player list and sizing a panel. */
public final class PopupLayout {
    private PopupLayout() {}

    /** Pages needed for {@code items}; an empty list is still one (empty) page. */
    public static int pageCount(int items, int perPage) {
        return Math.max(1, (items + perPage - 1) / perPage);
    }

    /** {@code page} pulled into range — e.g. after players leave and the last page disappears. */
    public static int clampPage(int page, int items, int perPage) {
        return Math.max(0, Math.min(page, pageCount(items, perPage) - 1));
    }

    /** First index shown on {@code page}. */
    public static int pageStart(int page, int perPage) {
        return page * perPage;
    }

    /** One past the last index shown on {@code page}. */
    public static int pageEnd(int page, int items, int perPage) {
        return Math.min(items, (page + 1) * perPage);
    }

    /**
     * Panel width that fits {@code contentW} plus {@code padding} on each side, never below
     * {@code minW}, and never wider than the screen less {@code margin} — the screen wins over the
     * minimum, so a panel is never cut off.
     */
    public static int fitWidth(int contentW, int padding, int minW, int screenW, int margin) {
        int want = Math.max(minW, contentW + 2 * padding);
        return Math.min(want, screenW - margin);
    }
}
