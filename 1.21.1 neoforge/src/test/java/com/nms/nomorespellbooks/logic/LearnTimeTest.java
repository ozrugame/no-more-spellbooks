package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LearnTimeTest {

    @Test
    void level1CostsTheBase() {
        assertEquals(400, LearnTime.ticks(400, 200, 999, 999, 1));
    }

    @Test
    void higherLevelsAddPerLevelForEachLevelAboveOne() {
        assertEquals(600, LearnTime.ticks(400, 200, 999, 999, 2));
        assertEquals(1200, LearnTime.ticks(400, 200, 999, 999, 5));
    }

    @Test
    void inheritFallsBackPerFieldIndependently() {
        // base inherits, perLevel explicit
        assertEquals(1000 + 50, LearnTime.ticks(LearnTime.INHERIT, 50, 1000, 200, 2));
        // perLevel inherits, base explicit
        assertEquals(400 + 200, LearnTime.ticks(400, LearnTime.INHERIT, 1000, 200, 2));
        // both inherit
        assertEquals(1000 + 200, LearnTime.ticks(LearnTime.INHERIT, LearnTime.INHERIT, 1000, 200, 2));
    }

    @Test
    void levelBelowOneIsTreatedAsLevelOne() {
        assertEquals(400, LearnTime.ticks(400, 200, 999, 999, 0));
        assertEquals(400, LearnTime.ticks(400, 200, 999, 999, -5));
    }

    @Test
    void negativeResolvedValuesClampToZero() {
        assertEquals(0, LearnTime.ticks(-9, -9, -9, -9, 3));
        assertEquals(0, LearnTime.ticks(0, 0, 0, 0, 10));
    }
}
