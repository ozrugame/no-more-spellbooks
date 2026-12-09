package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PresetRulesTest {

    @Test
    void namesAreOneToTwentyFourCharactersAfterTrimming() {
        assertTrue(PresetRules.validName("Fire"));
        assertFalse(PresetRules.validName("  "));
        assertFalse(PresetRules.validName(null));
        assertFalse(PresetRules.validName("x".repeat(25)));
        assertTrue(PresetRules.validName(" " + "x".repeat(24) + " "));
    }

    @Test
    void defaultNameCountsFromOne() {
        assertEquals("Preset 1", PresetRules.defaultName(0));
        assertEquals("Preset 3", PresetRules.defaultName(2));
    }

    @Test
    void swapIsInstantUnlessBothRulesSayItTakesTime() {
        assertEquals(0, PresetRules.swapTicks(false, true, 100, List.of("a", "b"), List.of()));
        assertEquals(0, PresetRules.swapTicks(true, false, 100, List.of("a", "b"), List.of()));
    }

    @Test
    void onlySpellsNotAlreadyInstalledCostTime() {
        assertEquals(200, PresetRules.swapTicks(true, true, 100, List.of("a", "b", "c"), List.of("c")));
        assertEquals(0, PresetRules.swapTicks(true, true, 100, List.of("a"), List.of("a")));
    }

    @Test
    void selectionKeepsItsPositionOrFallsToTheLastSpell() {
        assertEquals(2, PresetRules.selectionAfterSwap(2, 5));
        assertEquals(1, PresetRules.selectionAfterSwap(4, 2));
        assertEquals(0, PresetRules.selectionAfterSwap(3, 0));
        assertEquals(0, PresetRules.selectionAfterSwap(-1, 3));
    }

    @Test
    void moveSwapsWithTheNeighbourAndIgnoresMovesOffTheEnds() {
        assertEquals(List.of("b", "a", "c"), PresetRules.move(List.of("a", "b", "c"), 0, 1));
        assertEquals(List.of("a", "b", "c"), PresetRules.move(List.of("a", "b", "c"), 0, -1));
        assertEquals(List.of("a", "c", "b"), PresetRules.move(List.of("a", "b", "c"), 2, -1));
        assertEquals(List.of("a", "b", "c"), PresetRules.move(List.of("a", "b", "c"), 2, 1));
        assertEquals(List.of("a", "b", "c"), PresetRules.move(List.of("a", "b", "c"), 5, -1));
    }
}
