package com.nms.nomorespellbooks.logic;

import com.nms.nomorespellbooks.logic.NineSlice.Rect;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NineSliceTest {
    /** Every target pixel is covered exactly once, and no source rect leaves the texture. */
    private static void assertCovers(List<Rect> rects, int w, int h, int texW, int texH) {
        int[][] hits = new int[h][w];
        for (Rect r : rects) {
            assertTrue(r.u() >= 0 && r.v() >= 0 && r.u() + r.w() <= texW && r.v() + r.h() <= texH, r.toString());
            for (int y = r.y(); y < r.y() + r.h(); y++) for (int x = r.x(); x < r.x() + r.w(); x++) hits[y][x]++;
        }
        for (int[] row : hits) for (int n : row) assertEquals(1, n);
    }

    @Test void cornersKeepTheirPlace() {
        List<Rect> r = NineSlice.slices(50, 30, 24, 16, 4, 4, 4, 4);
        assertCovers(r, 50, 30, 24, 16);
        assertTrue(r.contains(new Rect(0, 0, 4, 4, 0, 0)));
        assertTrue(r.contains(new Rect(46, 0, 4, 4, 20, 0)));
        assertTrue(r.contains(new Rect(0, 26, 4, 4, 0, 12)));
        assertTrue(r.contains(new Rect(46, 26, 4, 4, 20, 12)));
    }

    @Test void edgesRepeatAndTheLastOneIsCut() {
        List<Rect> r = NineSlice.slices(50, 16, 24, 16, 4, 4, 4, 4);
        // 42 px of top edge from a 16 px tile: 16 + 16 + 10.
        assertTrue(r.contains(new Rect(4, 0, 16, 4, 4, 0)));
        assertTrue(r.contains(new Rect(20, 0, 16, 4, 4, 0)));
        assertTrue(r.contains(new Rect(36, 0, 10, 4, 4, 0)));
    }

    @Test void bordersShrinkWhenTheTargetIsSmaller() {
        assertCovers(NineSlice.slices(5, 3, 24, 16, 4, 4, 4, 4), 5, 3, 24, 16);
        assertCovers(NineSlice.slices(1, 1, 24, 16, 4, 4, 4, 4), 1, 1, 24, 16);
        // The right corner still comes from the texture's right edge.
        assertTrue(NineSlice.slices(6, 16, 24, 16, 4, 4, 4, 4).contains(new Rect(3, 0, 3, 4, 21, 0)));
    }

    @Test void unevenBorders() {
        assertCovers(NineSlice.slices(70, 40, 32, 32, 2, 10, 7, 3), 70, 40, 32, 32);
    }

    @Test void noBordersTiles() {
        List<Rect> r = NineSlice.slices(20, 10, 8, 8, 0, 0, 0, 0);
        assertEquals(6, r.size());
        assertCovers(r, 20, 10, 8, 8);
    }

    @Test void nothingToDraw() {
        assertTrue(NineSlice.slices(0, 10, 8, 8, 2, 2, 2, 2).isEmpty());
        assertTrue(NineSlice.slices(10, -1, 8, 8, 2, 2, 2, 2).isEmpty());
    }

    @Test void validBorders() {
        assertTrue(NineSlice.valid(24, 16, 4, 4, 4, 4));
        assertTrue(NineSlice.valid(8, 8, 0, 0, 0, 0));
        assertFalse(NineSlice.valid(8, 8, 4, 0, 4, 0)); // no centre left to repeat
        assertFalse(NineSlice.valid(0, 8, 0, 0, 0, 0));
        assertFalse(NineSlice.valid(8, 8, -1, 0, 0, 0));
        int huge = 1 << 30; // two of these overflow an int
        assertFalse(NineSlice.valid(8, 8, huge, 0, huge, 0));
        assertFalse(NineSlice.valid(8, 8, 0, huge, 0, huge));
    }
}
