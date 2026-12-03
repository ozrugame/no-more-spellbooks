package com.nms.nomorespellbooks.logic;

import java.util.Set;

/**
 * Press / move / release tracking for the icon grid. A press turns into a drag only after the
 * pointer moves past {@link IconGrid#DRAG_THRESHOLD}, so a shaky click still opens the popup. The
 * dragged icon is held by key (spell id, or {@code slot:<n>} on the Learn tab) rather than list
 * index, so a sync that rebuilds the rows mid-drag cannot retarget it; if the key disappears the drag
 * is cancelled.
 */
public final class DragState {

    public enum Result { CLICK, DROP, NONE }

    private String key;
    private boolean pressed;
    private boolean dragging;
    private boolean draggable;
    private double startX, startY;

    public void press(String key, double x, double y) { press(key, x, y, true); }

    /** @param draggable false for icons that only open their popup (the Teach tab) */
    public void press(String key, double x, double y, boolean draggable) {
        this.key = key;
        this.draggable = draggable;
        this.pressed = true;
        this.dragging = false;
        this.startX = x;
        this.startY = y;
    }

    public void move(double x, double y) {
        if (pressed && draggable && !dragging && IconGrid.isDrag(x - startX, y - startY)) dragging = true;
    }

    public boolean pressed() { return pressed; }

    public boolean dragging() { return pressed && dragging; }

    /** The key of the icon last pressed (still readable after {@link #release()}). */
    public String key() { return key; }

    /** Ends the gesture: a click, a drop, or nothing when no press was live. */
    public Result release() {
        if (!pressed) return Result.NONE;
        pressed = false;
        return dragging ? Result.DROP : Result.CLICK;
    }

    /** Cancels the gesture when its icon is no longer among {@code liveKeys}. */
    public void retain(Set<String> liveKeys) {
        if (pressed && !liveKeys.contains(key)) cancel();
    }

    public void cancel() {
        pressed = false;
        dragging = false;
    }
}
