package com.nms.nomorespellbooks.client.ui;

/**
 * Colours the icon grid draws with, so one {@link SpellGrid} serves both UI styles. ARGB.
 *
 * @param hover          fill behind the hovered icon
 * @param badge          level number in the icon corner
 * @param lockTint       wash over an icon whose spell is still locked
 * @param progressShade  shade over the part of a running task not done yet
 * @param marker         the bar showing where a reordered icon will land
 * @param target         outline on tab buttons that accept the current drag
 * @param warning        over-budget slot count
 * @param text           primary text (slot line)
 * @param textSecond     secondary text (footer reasons)
 * @param scrollTrack    scrollbar track (scroll mode)
 * @param scrollThumb    scrollbar thumb (scroll mode)
 */
public record GridStyle(int hover, int badge, int lockTint, int progressShade, int marker, int target,
                        int warning, int text, int textSecond, int scrollTrack, int scrollThumb) {

    public static final GridStyle PANEL = new GridStyle(
        Palette.ROW_HOVER, Palette.TEXT_HEADER, 0xA0101010, 0xB0000000, Palette.BORDER, Palette.ACCENT,
        0xFFFF6B6B, Palette.TEXT_HEADER, Palette.TEXT_SECOND, 0x40000000, Palette.SUB_BORDER);

    public static final GridStyle BOOK = new GridStyle(
        BookPalette.ROW_HOVER, 0xFFFFFFFF, 0xA0E8DCC0, 0x90000000, BookPalette.INK, BookPalette.INK,
        0xFFB02020, BookPalette.INK, BookPalette.INK_SECOND, 0x30000000, BookPalette.INK_SECOND);
}
