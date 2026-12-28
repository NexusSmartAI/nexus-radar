/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import java.util.Arrays;

/** What one picture says about the lens. Dirt that only covers a small part is not noticed. */
final class LensCheck {
    /** NOTHING_FOUND does not mean that the lens is clean. */
    enum Finding { NOTHING_FOUND, DARK, COVERED, DAZZLED, BLURRED }

    private final int[] counts = new int[256];
    private final int[] edges = new int[256];

    /** @param lowerFrom row, as a share, below which there is no sky */
    Finding look(byte[] grey, float lowerFrom) {
        Arrays.fill(counts, 0);
        Arrays.fill(edges, 0);
        int first = Math.round(Math.max(0.4f, Math.min(0.8f, lowerFrom)) * Sight.GREY_H);
        int white = 0;
        for (int y = 0; y < Sight.GREY_H; y++) {
            int before = grey[y * Sight.GREY_W] & 0xFF;
            for (int x = 0; x < Sight.GREY_W; x++) {
                int v = grey[y * Sight.GREY_W + x] & 0xFF;
                counts[v]++;
                edges[Math.abs(v - before)]++;
                if (y >= first && v >= Thresholds.LENS_WHITE) white++;
                before = v;
            }
        }
        int n = grey.length;
        double sum = 0;
        double squares = 0;
        for (int v = 0; v < 256; v++) {
            sum += (double) v * counts[v];
            squares += (double) v * v * counts[v];
        }
        double mean = sum / n;
        double spread = Math.sqrt(Math.max(0, squares / n - mean * mean));
        if (mean < Thresholds.LENS_DARK_MEAN && top(counts, n / 20) < Thresholds.LENS_DARK_BRIGHT) return Finding.DARK;
        if (white >= Thresholds.LENS_WHITE_SHARE * (Sight.GREY_H - first) * Sight.GREY_W) return Finding.DAZZLED;
        if (spread < Thresholds.LENS_FLAT) return Finding.COVERED;
        if (spread >= Thresholds.LENS_BLUR_SPREAD && top(edges, n / 500) < Thresholds.LENS_BLUR_EDGE) return Finding.BLURRED;
        return Finding.NOTHING_FOUND;
    }

    /** The value that only so many points exceed. */
    private static int top(int[] counts, int points) {
        int v = 255;
        int n = counts[v];
        while (v > 0 && n <= points) n += counts[--v];
        return v;
    }
}
