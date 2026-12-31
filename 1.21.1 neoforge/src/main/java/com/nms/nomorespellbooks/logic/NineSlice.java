package com.nms.nomorespellbooks.logic;

import java.util.ArrayList;
import java.util.List;

/** Where to draw which part of a texture so its corners stay whole and its edges and centre repeat. */
public final class NineSlice {
    private NineSlice() {}

    /** A {@code w}×{@code h} piece of the texture at {@code u,v}, drawn unscaled at {@code x,y}. */
    public record Rect(int x, int y, int w, int h, int u, int v) {}

    /** Whether the borders leave at least one pixel of centre to repeat. */
    public static boolean valid(int texW, int texH, int left, int top, int right, int bottom) {
        return left >= 0 && top >= 0 && right >= 0 && bottom >= 0 && (long) left + right < texW && (long) top + bottom < texH;
    }

    /** Borders shrink when the target is too small for them; all borders 0 simply tiles the texture. */
    public static List<Rect> slices(int w, int h, int texW, int texH, int left, int top, int right, int bottom) {
        List<Rect> out = new ArrayList<>();
        if (w <= 0 || h <= 0) return out;
        int l = Math.min(left, w / 2), r = Math.min(right, w - l), t = Math.min(top, h / 2), b = Math.min(bottom, h - t);
        // Each axis is {target start, target length, texture start, texture length} for its three parts.
        int[][] xs = {{0, l, 0, l}, {l, w - l - r, left, texW - left - right}, {w - r, r, texW - r, r}};
        int[][] ys = {{0, t, 0, t}, {t, h - t - b, top, texH - top - bottom}, {h - b, b, texH - b, b}};
        for (int[] row : ys) for (int[] col : xs) {
            for (int y = 0; y < row[1]; y += row[3]) for (int x = 0; x < col[1]; x += col[3])
                out.add(new Rect(col[0] + x, row[0] + y, Math.min(col[3], col[1] - x), Math.min(row[3], row[1] - y),
                    col[2], row[2]));
        }
        return out;
    }
}
