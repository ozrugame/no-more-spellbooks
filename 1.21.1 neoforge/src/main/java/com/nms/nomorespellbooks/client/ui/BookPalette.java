package com.nms.nomorespellbooks.client.ui;

import com.nms.nomorespellbooks.logic.UiColors;

/** Ink-on-parchment colours for the two-page written-book codex style. ARGB (0xAARRGGBB). */
public final class BookPalette {
    private BookPalette() {}

    // Text
    public static int INK; // dark brown ink (primary text)
    public static int INK_SECOND; // lighter brown (detail text)
    public static int INK_DISABLED; // faded ink

    // Leather cover
    public static int COVER; // leather brown
    public static int COVER_EDGE; // darker cover outline

    // Parchment pages
    public static int PAGE; // parchment
    public static int PAGE_EDGE; // page edge shading (near spine)
    public static int DIVIDER; // header/section rule

    // Interaction
    public static int ROW_HOVER; // subtle darkening on hover
    public static int TAB_SEL; // selected tab tint
    public static int BTN_BORDER;
    public static int INSET;     // behind the preset name box

    /** Sets every colour: the resource packs' where given, else the built-in one here. */
    static void load(UiColors c) {
        INK = c.get("book.text", 0xFF3B2712);
        INK_SECOND = c.get("book.text_second", 0xFF6B4A28);
        INK_DISABLED = c.get("book.text_disabled", 0xFFB0A183);
        COVER = c.get("book.cover", 0xFF5A3418);
        COVER_EDGE = c.get("book.cover_edge", 0xFF34200E);
        PAGE = c.get("book.page", 0xFFF2E4C4);
        PAGE_EDGE = c.get("book.page_edge", 0xFFD9C39A);
        DIVIDER = c.get("book.divider", 0xFFC3AC7E);
        ROW_HOVER = c.get("book.row_hover", 0x22000000);
        TAB_SEL = c.get("book.tab_selected", 0x33000000);
        BTN_BORDER = c.get("book.button_border", 0xFF6B4A28);
        INSET = c.get("book.inset", 0x22000000);
    }

    static { load(new UiColors(java.util.Map.of())); }
}
