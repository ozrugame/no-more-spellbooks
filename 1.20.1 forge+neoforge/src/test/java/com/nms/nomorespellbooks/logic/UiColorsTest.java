package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class UiColorsTest {
    @Test void sixDigitsAreOpaque() { assertEquals(0xFF35D0E8, UiColors.parse("#35D0E8")); }

    @Test void eightDigitsCarryAlpha() { assertEquals(0x22aBcDeF, UiColors.parse("#22aBcDeF")); }

    @Test void anythingElseIsRefused() {
        for (String s : new String[] {null, "", "#", "#FFF", "35D0E8", "#35D0EG", "#35D0E81", "#-5D0E81", "#+35D0E8", " #35D0E8"})
            assertNull(UiColors.parse(s), String.valueOf(s));
    }

    @Test void missingKeyKeepsTheDefault() {
        UiColors c = new UiColors(Map.of("panel.text", 1));
        assertEquals(1, c.get("panel.text", 7));
        assertEquals(7, c.get("panel.border", 7));
    }

    @Test void reportsKeysNothingAskedFor() {
        UiColors c = new UiColors(Map.of("panel.text", 1, "panel.txet", 2));
        c.get("panel.text", 0);
        assertEquals(Set.of("panel.txet"), c.unknown());
    }
}
