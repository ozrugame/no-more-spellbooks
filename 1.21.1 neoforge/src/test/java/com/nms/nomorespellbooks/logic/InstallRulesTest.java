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

    @Test
    void isLearnable_lockedSpellIsNeverLearnable() {
        assertFalse(InstallRules.isLearnable(true, 0, 5));   // even a big upgrade
        assertFalse(InstallRules.isLearnable(true, 4, 5));
    }

    @Test
    void isLearnable_unlockedSpellFollowsTheScrollRule() {
        assertTrue(InstallRules.isLearnable(false, 0, 1));   // new spell
        assertTrue(InstallRules.isLearnable(false, 2, 3));   // strict upgrade
        assertFalse(InstallRules.isLearnable(false, 3, 3));  // same level
        assertFalse(InstallRules.isLearnable(false, 4, 3));  // downgrade
    }

    @Test
    void fitsInstallCap_alreadyInstalledAlwaysFits() {
        assertTrue(InstallRules.fitsInstallCap(3, 3, true));  // at cap, but re-levelling
        assertTrue(InstallRules.fitsInstallCap(1, 9, true));  // over cap, still allowed
    }

    @Test
    void fitsInstallCap_zeroOrLessMeansUnlimited() {
        assertTrue(InstallRules.fitsInstallCap(0, 999, false));
        assertTrue(InstallRules.fitsInstallCap(-1, 999, false));
    }

    @Test
    void fitsInstallCap_rejectsANewSpellAtOrOverTheCap() {
        assertFalse(InstallRules.fitsInstallCap(3, 3, false)); // boundary
        assertFalse(InstallRules.fitsInstallCap(3, 4, false));
    }

    @Test
    void fitsInstallCap_allowsANewSpellBelowTheCap() {
        assertTrue(InstallRules.fitsInstallCap(3, 2, false));  // boundary: one slot left
        assertTrue(InstallRules.fitsInstallCap(3, 0, false));
    }

    @Test
    void installLevel_withoutAChoiceIsTheEffectiveCap() {
        assertEquals(5, InstallRules.installLevel(null, 1, 10, 5));
    }

    @Test
    void installLevel_clampsTheChosenLevel() {
        assertEquals(3, InstallRules.installLevel(3, 1, 10, 5));
        assertEquals(5, InstallRules.installLevel(9, 1, 10, 5));
        assertEquals(2, InstallRules.installLevel(1, 2, 10, 5));
    }
}
