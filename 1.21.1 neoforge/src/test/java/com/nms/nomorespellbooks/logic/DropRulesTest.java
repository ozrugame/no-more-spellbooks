package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;

import static com.nms.nomorespellbooks.logic.DropRules.Action.*;
import static com.nms.nomorespellbooks.logic.DropRules.Source.*;
import static com.nms.nomorespellbooks.logic.DropRules.Target.*;
import static com.nms.nomorespellbooks.logic.DropRules.of;
import static org.junit.jupiter.api.Assertions.assertEquals;

class DropRulesTest {

    @Test
    void installedReordersInItsOwnGridUnlessSearching() {
        assertEquals(REORDER, of(INSTALLED, GRID, false));
        assertEquals(DropRules.Action.NONE, of(INSTALLED, GRID, true));
    }

    @Test
    void installedUninstallsOnTheLearnedTabOrOutside() {
        assertEquals(UNINSTALL, of(INSTALLED, TAB_LEARNED, false));
        assertEquals(UNINSTALL, of(INSTALLED, OUTSIDE, true));
    }

    @Test
    void learnedInstallsOnTheInstalledTab() {
        assertEquals(INSTALL, of(LEARNED, TAB_INSTALLED, false));
    }

    @Test
    void learnScrollLearnsOnTheLearnedTab() {
        assertEquals(DropRules.Action.LEARN, of(DropRules.Source.LEARN, TAB_LEARNED, false));
    }

    @Test
    void everythingElseDoesNothing() {
        assertEquals(DropRules.Action.NONE, of(LEARNED, OUTSIDE, false));
        assertEquals(DropRules.Action.NONE, of(LEARNED, GRID, false));
        assertEquals(DropRules.Action.NONE, of(INSTALLED, TAB_INSTALLED, false));
        assertEquals(DropRules.Action.NONE, of(DropRules.Source.LEARN, TAB_INSTALLED, false));
        assertEquals(DropRules.Action.NONE, of(INSTALLED, DropRules.Target.NONE, false));
        for (DropRules.Target t : DropRules.Target.values()) {
            assertEquals(DropRules.Action.NONE, of(TEACH, t, false));
        }
    }
}
