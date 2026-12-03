package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeachRulesTest {

    @Test
    void clampsToTheTeachersOwnCap() {
        // Teacher knows it at 3, spell allows 10: asking for 7 teaches 3.
        assertEquals(3, TeachRules.clampTeachLevel(7, 1, 10, 3));
    }

    @Test
    void clampsToTheSpellsMaxLevel() {
        assertEquals(5, TeachRules.clampTeachLevel(9, 1, 5, 8));
    }

    @Test
    void clampsUpToTheSpellsMinLevel() {
        assertEquals(3, TeachRules.clampTeachLevel(1, 3, 10, 8));
    }

    @Test
    void capWinsWhenItIsBelowTheSpellMinimum() {
        // Degenerate: teacher's cap is under the spell's own minimum level.
        assertEquals(2, TeachRules.clampTeachLevel(5, 4, 10, 2));
    }

    @Test
    void teachesWhenTheLearnerGainsALevel() {
        assertTrue(TeachRules.canTeach(5, 2, 5));
    }

    @Test
    void refusesWhenTheLearnerAlreadyKnowsItThatWell() {
        assertFalse(TeachRules.canTeach(5, 5, 5));
        assertFalse(TeachRules.canTeach(5, 6, 5));
    }

    @Test
    void refusesWhenTheTeacherDoesNotKnowItThatWell() {
        assertFalse(TeachRules.canTeach(2, 0, 3));
    }

    @Test
    void refusesLevelZero() {
        assertFalse(TeachRules.canTeach(5, 0, 0));
    }

    @Test
    void rangeIncludesTheBoundary() {
        assertTrue(TeachRules.inRange(64.0, 8));   // exactly 8 blocks
        assertFalse(TeachRules.inRange(64.01, 8));
    }

    @Test
    void nonPositiveRangeMeansUnlimited() {
        assertTrue(TeachRules.inRange(1_000_000.0, 0));
        assertTrue(TeachRules.inRange(1_000_000.0, -1));
    }

    @Test
    void stillCoolingDownRightAfterADecline() {
        assertTrue(TeachRules.isDeclineCoolingDown(100L, 100L, 200));
        assertTrue(TeachRules.isDeclineCoolingDown(299L, 100L, 200));
    }

    @Test
    void noLongerCoolingDownExactlyAtTheCooldown() {
        // A decline exactly COOLDOWN ticks ago is no longer cooling down.
        assertFalse(TeachRules.isDeclineCoolingDown(300L, 100L, 200));
        assertFalse(TeachRules.isDeclineCoolingDown(1000L, 100L, 200));
    }

    @Test
    void keepsTheTabWhileItIsStillShown() {
        String[] shown = {"installed", "learned", "learn", "teach"};
        assertEquals("teach", TeachRules.keepIfShown("teach", shown));
        assertEquals("learn", TeachRules.keepIfShown("learn", new String[]{"installed", "learned", "learn"}));
    }

    @Test
    void fallsBackToTheFirstTabOnceTeachIsHidden() {
        // Teaching turned off while the codex sat on the Teach tab.
        assertEquals("installed", TeachRules.keepIfShown("teach", new String[]{"installed", "learned", "learn"}));
    }
}
