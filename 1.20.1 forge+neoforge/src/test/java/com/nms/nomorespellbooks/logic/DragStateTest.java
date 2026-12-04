package com.nms.nomorespellbooks.logic;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DragStateTest {

    @Test
    void aSmallWobbleIsStillAClick() {
        DragState d = new DragState();
        d.press("a", 10, 10);
        d.move(12, 12);
        assertFalse(d.dragging());
        assertEquals(DragState.Result.CLICK, d.release());
        assertEquals("a", d.key());
    }

    @Test
    void movingFurtherStartsADragThatDrops() {
        DragState d = new DragState();
        d.press("a", 10, 10);
        d.move(14, 10);
        assertTrue(d.dragging());
        assertEquals(DragState.Result.DROP, d.release());
        assertEquals("a", d.key());
    }

    @Test
    void aDragStaysADragEvenIfThePointerComesBack() {
        DragState d = new DragState();
        d.press("a", 10, 10);
        d.move(20, 10);
        d.move(10, 10);
        assertEquals(DragState.Result.DROP, d.release());
    }

    @Test
    void theDraggedSpellVanishingCancelsTheDrag() {
        DragState d = new DragState();
        d.press("a", 10, 10);
        d.move(14, 10);
        d.retain(Set.of("b"));
        assertFalse(d.dragging());
        assertEquals(DragState.Result.NONE, d.release());
    }

    @Test
    void retainKeepsALiveDrag() {
        DragState d = new DragState();
        d.press("a", 10, 10);
        d.move(14, 10);
        d.retain(Set.of("a", "b"));
        assertTrue(d.dragging());
    }

    @Test
    void releaseWithoutPressDoesNothing() {
        DragState d = new DragState();
        assertEquals(DragState.Result.NONE, d.release());
        assertNull(d.key());
    }

    @Test
    void aNonDraggableIconOnlyEverClicks() {
        DragState d = new DragState();
        d.press("a", 10, 10, false);
        d.move(40, 40);
        assertFalse(d.dragging());
        assertEquals(DragState.Result.CLICK, d.release());
    }
}
