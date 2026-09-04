package com.nms.nomorespellbooks.client.ui;

/** Ink-on-parchment colours for the two-page written-book codex style. ARGB (0xAARRGGBB). */
public final class BookPalette {
    private BookPalette() {}

    // Text
    public static final int INK          = 0xFF3B2712; // dark brown ink (primary text)
    public static final int INK_SECOND   = 0xFF6B4A28; // lighter brown (detail text)
    public static final int INK_DISABLED = 0xFFB0A183; // faded ink

    // Leather cover
    public static final int COVER        = 0xFF5A3418; // leather brown
    public static final int COVER_EDGE   = 0xFF34200E; // darker cover outline

    // Parchment pages
    public static final int PAGE         = 0xFFF2E4C4; // parchment
    public static final int PAGE_EDGE    = 0xFFD9C39A; // page edge shading (near spine)
    public static final int SPINE        = 0xFF3E2410; // central binding
    public static final int DIVIDER      = 0xFFC3AC7E; // header/section rule

    // Interaction
    public static final int ROW_HOVER    = 0x22000000; // subtle darkening on hover
    public static final int TAB_SEL      = 0x33000000; // selected tab tint
    public static final int BTN_BORDER   = 0xFF6B4A28;
    public static final int INSERT_LINE  = 0xFF3B2712;
}
