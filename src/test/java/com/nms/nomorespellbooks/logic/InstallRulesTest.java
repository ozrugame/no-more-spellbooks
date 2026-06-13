package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InstallRulesTest {

    @Test
    void clampLevel_clampsBetweenSpellMinAndLearnedCap() {
        assertEquals(7, InstallRules.clampLevel(9, 1, 10, 7)); // above cap -> cap
        assertEquals(1, InstallRules.clampLevel(0, 1, 10, 7)); // below min -> min
        assertEquals(5, InstallRules.clampLevel(5, 1, 10, 7)); // in range -> unchanged
    }

    @Test
    void clampLevel_capNeverExceedsSpellMax() {
        assertEquals(10, InstallRules.clampLevel(99, 1, 10, 99));
    }

    @Test
    void canInstall_requiresLearnedCapAtLeastOne() {
        assertTrue(InstallRules.canInstall(7));
        assertFalse(InstallRules.canInstall(0));
    }

    @Test
    void mergeLearned_keepsHigherLevel() {
        assertEquals(7, InstallRules.mergeLearned(0, 7));
        assertEquals(7, InstallRules.mergeLearned(7, 5));
        assertEquals(9, InstallRules.mergeLearned(7, 9));
    }

    @Test
    void isScrollLearnable_onlyWhenScrollLevelExceedsLearned() {
        assertTrue(InstallRules.isScrollLearnable(0, 1));
        assertTrue(InstallRules.isScrollLearnable(5, 7));
        assertFalse(InstallRules.isScrollLearnable(7, 7));
        assertFalse(InstallRules.isScrollLearnable(7, 3));
    }
}
