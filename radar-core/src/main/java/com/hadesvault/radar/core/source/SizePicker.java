/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/** Chooses camera picture sizes that are good enough and cheap. Sizes are pairs in one array: w, h, w, h. */
public final class SizePicker {
    private static final int MAX_W = 1280;
    private static final int MAX_H = 720;
    private static final int GOOD_AREA = 640 * 480;
    private static final int GOOD_RATE = 15;

    private SizePicker() {
    }

    /** The largest up to 1280x720, else the smallest one. @return index of the width, or -1 for an empty list */
    public static int preview(int[] sizes) {
        int best = -1;
        for (int i = 0; i + 1 < sizes.length; i += 2) {
            if (best < 0) {
                best = i;
                continue;
            }
            boolean fits = fits(sizes, i);
            boolean bestFits = fits(sizes, best);
            long diff = area(sizes, i) - area(sizes, best);
            if (fits != bestFits ? fits : fits ? diff > 0 : diff < 0) best = i;
        }
        return best;
    }

    /**
     * For detection: same shape as the preview, because another shape shows another part of the scene and the boxes
     * would be in the wrong place. Among those the one nearest to 640x480.
     */
    public static int analysis(int[] sizes, int previewW, int previewH) {
        int best = -1;
        for (int i = 0; i + 1 < sizes.length; i += 2) {
            if (best < 0) {
                best = i;
                continue;
            }
            boolean same = shapeError(sizes, i, previewW, previewH) < 0.02;
            boolean bestSame = shapeError(sizes, best, previewW, previewH) < 0.02;
            if (same != bestSame) {
                if (same) best = i;
            } else if (same) {
                if (Math.abs(area(sizes, i) - GOOD_AREA) < Math.abs(area(sizes, best) - GOOD_AREA)) best = i;
            } else if (shapeError(sizes, i, previewW, previewH) < shapeError(sizes, best, previewW, previewH)) {
                best = i;
            }
        }
        return best;
    }

    /**
     * The slowest rate that is still quick enough saves work for camera and memory. In the dark a camera may go below it,
     * so among equal ones the one with the lowest lower end is best.
     *
     * @param rates pairs of lowest and highest rate
     * @return index of the lowest one, or -1 when nothing fits
     */
    public static int rate(int[] rates) {
        int best = -1;
        for (int i = 0; i + 1 < rates.length; i += 2) {
            // Some old players write 15000 instead of 15.
            int top = rates[i + 1] >= 1000 ? rates[i + 1] / 1000 : rates[i + 1];
            if (top < GOOD_RATE) continue;
            if (best < 0 || rates[i + 1] < rates[best + 1] || rates[i + 1] == rates[best + 1] && rates[i] < rates[best]) {
                best = i;
            }
        }
        return best;
    }

    private static boolean fits(int[] s, int i) {
        return s[i] <= MAX_W && s[i + 1] <= MAX_H;
    }

    private static long area(int[] s, int i) {
        return (long) s[i] * s[i + 1];
    }

    private static double shapeError(int[] s, int i, int w, int h) {
        return Math.abs((double) s[i] * h / ((double) s[i + 1] * w) - 1);
    }
}
