package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InkRefundTest {

    @Test
    void halfLevel_halvesWithIntegerDivision() {
        assertEquals(3, InkRefund.halfLevel(6));
        assertEquals(5, InkRefund.halfLevel(10));
        assertEquals(2, InkRefund.halfLevel(5)); // 5/2 = 2, rounds down
    }

    @Test
    void halfLevel_neverDropsBelowOne() {
        assertEquals(1, InkRefund.halfLevel(1));
        assertEquals(1, InkRefund.halfLevel(2));
        assertEquals(1, InkRefund.halfLevel(3));
    }

    @Test
    void halfLevel_clampsNonPositiveInputToOne() {
        assertEquals(1, InkRefund.halfLevel(0));
        assertEquals(1, InkRefund.halfLevel(-4));
    }
}
