package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.logic.UiColors;

/**
 * Colours the icon grid draws with, so one {@link SpellGrid} serves both UI styles. ARGB.
 *
 * @param hover          fill behind the hovered icon
 * @param badge          level number in the icon corner
 * @param lockTint       wash over an icon whose spell is still locked
 * @param lockShackle    padlock shackle on a locked icon
 * @param lockBody       padlock body
 * @param progressShade  shade over the part of a running task not done yet
 * @param marker         the bar showing where a reordered icon will land
 * @param target         outline on tab buttons that accept the current drag
 * @param warning        over-budget slot count
 * @param scrollTrack    scrollbar track (scroll mode)
 * @param scrollThumb    scrollbar thumb (scroll mode)
 */
public record GridStyle(int hover, int badge, int lockTint, int lockShackle, int lockBody, int progressShade,
                        int marker, int target, int warning, int scrollTrack, int scrollThumb) {

    public static GridStyle PANEL, BOOK;

    /** Runs after both palettes loaded: several colours follow theirs unless a pack sets them. */
    static void load(UiColors c) {
        PANEL = load(c, "panel.", Palette.ROW_HOVER, 0xFFFFFFFF, 0xA0101010, 0xB0000000, Palette.BORDER, Palette.ACCENT,
            0xFFFF6B6B, 0x40000000, Palette.SUB_BORDER);
        BOOK = load(c, "book.", BookPalette.ROW_HOVER, 0xFFFFFFFF, 0xA0E8DCC0, 0x90000000, BookPalette.INK, BookPalette.INK,
            0xFFB02020, 0x30000000, BookPalette.INK_SECOND);
    }

    private static GridStyle load(UiColors c, String section, int hover, int badge, int lockTint, int progressShade,
                                  int marker, int target, int warning, int scrollTrack, int scrollThumb) {
        return new GridStyle(hover, c.get(section + "badge", badge), c.get(section + "lock_tint", lockTint),
            c.get(section + "lock_shackle", 0xFF202020), c.get(section + "lock_body", 0xFFE0C040),
            c.get(section + "progress_shade", progressShade), marker, target, c.get(section + "warning", warning),
            c.get(section + "scroll_track", scrollTrack), c.get(section + "scroll_thumb", scrollThumb));
    }

    static { load(new UiColors(java.util.Map.of())); }
}
