package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PaidLevelsTest {

    @Test
    void noEntryMeansFullyPaid() {
        assertEquals(5, PaidLevels.paid(null, 5));
    }

    @Test
    void entryIsThePaidLevel() {
        assertEquals(3, PaidLevels.paid(3, 5));
    }

    @Test
    void taughtANewSpellPaysNothing() {
        assertEquals(0, PaidLevels.afterTaught(null, 0, 3));
    }

    @Test
    void taughtAboveAScrollKeepsTheScrollLevel() {
        assertEquals(5, PaidLevels.afterTaught(null, 5, 8));
    }

    @Test
    void taughtTwiceKeepsTheFirstPaidLevel() {
        assertEquals(5, PaidLevels.afterTaught(5, 8, 10));
    }

    @Test
    void scrollAfterTeachingFullyPays() {
        // Taught to 3 (paid 0), then a Lv 5 scroll: everything up to 5 is paid.
        assertNull(PaidLevels.afterPaidLearn(0, 3, 5, 5));
    }

    @Test
    void scrollBelowTheTaughtLevelPaysPartly() {
        assertEquals(5, PaidLevels.afterPaidLearn(0, 8, 5, 8));
    }

    @Test
    void paidLearnWithoutAnEntryStaysFullyPaid() {
        assertNull(PaidLevels.afterPaidLearn(null, 5, 7, 7));
    }

    @Test
    void aLowerScrollNeverLowersThePaidLevel() {
        assertEquals(6, PaidLevels.afterPaidLearn(6, 9, 4, 9));
    }
}
