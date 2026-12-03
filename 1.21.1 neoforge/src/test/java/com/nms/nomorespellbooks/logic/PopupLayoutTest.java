package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PopupLayoutTest {

    @Test
    void noPlayersStillMakesOnePage() {
        assertEquals(1, PopupLayout.pageCount(0, 5));
    }

    @Test
    void exactlyOneFullPage() {
        assertEquals(1, PopupLayout.pageCount(5, 5));
    }

    @Test
    void oneOverAFullPageAddsAPage() {
        assertEquals(2, PopupLayout.pageCount(6, 5));
        assertEquals(3, PopupLayout.pageCount(11, 5));
    }

    @Test
    void clampPageKeepsItInRange() {
        assertEquals(0, PopupLayout.clampPage(-1, 11, 5));
        assertEquals(2, PopupLayout.clampPage(7, 11, 5));
        assertEquals(1, PopupLayout.clampPage(1, 11, 5));
    }

    @Test
    void clampPageSnapsBackWhenTheListShrinks() {
        // Was on page 3 of 3, a player left: only 2 pages remain.
        assertEquals(1, PopupLayout.clampPage(2, 10, 5));
    }

    @Test
    void pageSlicesCoverTheListWithoutGaps() {
        assertEquals(0, PopupLayout.pageStart(0, 5));
        assertEquals(5, PopupLayout.pageEnd(0, 11, 5));
        assertEquals(5, PopupLayout.pageStart(1, 5));
        assertEquals(10, PopupLayout.pageEnd(1, 11, 5));
        assertEquals(10, PopupLayout.pageStart(2, 5));
        assertEquals(11, PopupLayout.pageEnd(2, 11, 5));
    }

    @Test
    void widthGrowsWithTheContent() {
        // 300px of text + 2 * 10 padding, above the 220 minimum, on a wide screen.
        assertEquals(320, PopupLayout.fitWidth(300, 10, 220, 800, 20));
    }

    @Test
    void widthNeverShrinksBelowTheMinimum() {
        assertEquals(220, PopupLayout.fitWidth(50, 10, 220, 800, 20));
    }

    @Test
    void widthNeverExceedsTheScreenLessItsMargin() {
        assertEquals(407, PopupLayout.fitWidth(600, 10, 220, 427, 20));
    }

    @Test
    void tinyScreenBeatsTheMinimum() {
        // A screen narrower than the minimum still gets a panel that fits on it.
        assertEquals(180, PopupLayout.fitWidth(50, 10, 220, 200, 20));
    }
}
