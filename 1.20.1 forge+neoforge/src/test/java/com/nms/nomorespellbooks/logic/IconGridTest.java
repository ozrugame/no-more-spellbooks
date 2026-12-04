package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IconGridTest {

    @Test
    void rowsWrapAtTen() {
        assertEquals(0, IconGrid.rows(0));
        assertEquals(1, IconGrid.rows(10));
        assertEquals(2, IconGrid.rows(11));
    }

    @Test
    void cellPositions() {
        assertEquals(72, IconGrid.cellX(13));
        assertEquals(24, IconGrid.cellY(13));
    }

    @Test
    void indexUnderPoint() {
        assertEquals(1, IconGrid.indexAt(30, 5, 13));
        assertEquals(11, IconGrid.indexAt(30, 30, 13));
        assertEquals(-1, IconGrid.indexAt(100, 30, 13)); // cell 14 does not exist
        assertEquals(-1, IconGrid.indexAt(245, 5, 13));  // right of the tenth column
        assertEquals(-1, IconGrid.indexAt(-1, 5, 13));
        assertEquals(-1, IconGrid.indexAt(5, -1, 13));
    }

    @Test
    void insertionGapSplitsCellsInHalf() {
        assertEquals(0, IconGrid.insertionGap(5, 5, 13));
        assertEquals(1, IconGrid.insertionGap(20, 5, 13));
        assertEquals(13, IconGrid.insertionGap(230, 200, 13)); // below everything
        assertEquals(13, IconGrid.insertionGap(100, 30, 13));  // past the last icon on its row
        assertEquals(0, IconGrid.insertionGap(-10, -10, 13));
    }

    @Test
    void scrollRange() {
        assertEquals(24, IconGrid.maxScroll(60, 120));
        assertEquals(0, IconGrid.maxScroll(10, 120));
        assertEquals(24, IconGrid.clampScroll(99, 60, 120));
        assertEquals(0, IconGrid.clampScroll(-5, 60, 120));
    }

    @Test
    void dragNeedsMoreThanThreePixels() {
        assertFalse(IconGrid.isDrag(2, 2));
        assertFalse(IconGrid.isDrag(3, 0));
        assertTrue(IconGrid.isDrag(3, 1));
    }

    @Test
    void paging() {
        assertEquals(5, IconGrid.rowsPerPage(130));
        assertEquals(1, IconGrid.rowsPerPage(10));
        assertEquals(3, IconGrid.pageCount(120, 5));
        assertEquals(1, IconGrid.pageCount(0, 5));
        assertEquals(50, IconGrid.pageStart(1, 5));
        assertEquals(120, IconGrid.pageEnd(2, 120, 5));
        assertEquals(13, IconGrid.pageEnd(0, 13, 5));
    }
}
