package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SlotCostTest {

    private static final NavigableMap<Integer, Integer> RANGES = new TreeMap<>(Map.of(1, 1, 4, 2, 7, 3));

    @Test
    void unlistedSpellCostsOne() {
        assertEquals(1, SlotCost.costAt(null, null, 5));
    }

    @Test
    void flatCostIsTheSameAtEveryLevel() {
        assertEquals(2, SlotCost.costAt(2, null, 1));
        assertEquals(2, SlotCost.costAt(2, null, 9));
        assertEquals(0, SlotCost.costAt(0, null, 4));
    }

    @Test
    void rangesStartAtTheirKeyAndLastUntilTheNext() {
        assertEquals(1, SlotCost.costAt(null, RANGES, 3));
        assertEquals(2, SlotCost.costAt(null, RANGES, 4));
        assertEquals(3, SlotCost.costAt(null, RANGES, 10));
    }

    @Test
    void rangesWinOverFlat() {
        assertEquals(3, SlotCost.costAt(5, RANGES, 8));
    }

    @Test
    void levelsBelowTheFirstRangeCostOne() {
        assertEquals(1, SlotCost.costAt(null, new TreeMap<>(Map.of(3, 4)), 2));
    }

    @Test
    void budgetIsTheFlooredAttributeNeverNegative() {
        assertEquals(2, SlotCost.budget(2.9));
        assertEquals(0, SlotCost.budget(-3));
    }

    @Test
    void disabledSlotsAlwaysFit() {
        assertTrue(SlotCost.fitsInstall(false, 0, 99, 5));
        assertTrue(SlotCost.fitsLevelChange(false, 0, 99, 1, 5));
    }

    @Test
    void installMustFitTheBudget() {
        assertTrue(SlotCost.fitsInstall(true, 5, 3, 2));   // boundary: exactly full
        assertFalse(SlotCost.fitsInstall(true, 5, 4, 2));
        assertFalse(SlotCost.fitsInstall(true, 5, 3 + 2, 1)); // a pending timed install counts as used
    }

    @Test
    void zeroBudgetMeansZeroSlots() {
        assertFalse(SlotCost.fitsInstall(true, 0, 0, 1));
        assertTrue(SlotCost.fitsInstall(true, 0, 0, 0)); // a free spell still fits
    }

    @Test
    void overBudgetPlayersMayLowerOrKeepButNotRaise() {
        assertTrue(SlotCost.fitsLevelChange(true, 5, 7, 2, 1));
        assertTrue(SlotCost.fitsLevelChange(true, 5, 7, 2, 2));
        assertFalse(SlotCost.fitsLevelChange(true, 5, 7, 2, 3));
    }

    @Test
    void raisingALevelMustFit() {
        assertFalse(SlotCost.fitsLevelChange(true, 5, 5, 1, 2));
        assertTrue(SlotCost.fitsLevelChange(true, 6, 5, 1, 2));
    }

    @Test
    void parsesRangeKeysAsLevels() {
        assertEquals(new TreeMap<>(Map.of(1, 1, 4, 2)), SlotCost.parseRanges(Map.of("1", 1, "4", 2)));
    }

    @Test
    void rejectsBadRanges() {
        assertThrows(IllegalArgumentException.class, () -> SlotCost.parseRanges(Map.of("x", 2)));
        assertThrows(IllegalArgumentException.class, () -> SlotCost.parseRanges(Map.of("0", 2)));
        assertThrows(IllegalArgumentException.class, () -> SlotCost.parseRanges(Map.of("2", -1)));
    }

    @Test
    void rejectsNegativeFlatCost() {
        assertThrows(IllegalArgumentException.class, () -> SlotCost.checkCost(-1));
        assertEquals(0, SlotCost.checkCost(0));
    }
}
