/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/**
 * A coarse print of a small place on the screen that always looks the same while the 360 picture is shown: a button, a
 * logo, the drawn car. It tells whether that picture is still there. Free of Android.
 */
final class Anchor {
    /** Size of the grey sample; each cell of the print is the average of CELL x CELL of its points. */
    static final int W = 48, H = 32;
    private static final int CELL = 4;
    private static final int COLUMNS = W / CELL;
    static final int LENGTH = COLUMNS * (H / CELL);
    /** Smallest spread of a print that can be told from an even area. */
    private static final double MIN_SPREAD = 12;
    private static final double MIN_LIKENESS = 0.88;
    /** Average difference of the cells, in brightness steps. */
    private static final double MAX_DIFFERENCE = 20;

    private Anchor() {
    }

    static byte[] print(byte[] grey) {
        byte[] out = new byte[LENGTH];
        for (int i = 0; i < LENGTH; i++) {
            int at = i / COLUMNS * CELL * W + i % COLUMNS * CELL;
            int sum = 0;
            for (int y = 0; y < CELL; y++) {
                for (int x = 0; x < CELL; x++) sum += grey[at + y * W + x] & 0xFF;
            }
            out[i] = (byte) (sum / (CELL * CELL));
        }
        return out;
    }

    /** An even area fits to nearly everything, so it cannot be used. */
    static boolean clear(byte[] print) {
        return Math.sqrt(product(print, mean(print), print, mean(print)) / LENGTH) >= MIN_SPREAD;
    }

    /** Both the pattern and the brightness must be nearly the same. */
    static boolean fits(byte[] a, byte[] b) {
        double meanA = mean(a);
        double meanB = mean(b);
        double both = Math.sqrt(product(a, meanA, a, meanA) * product(b, meanB, b, meanB));
        if (both == 0 || product(a, meanA, b, meanB) / both < MIN_LIKENESS) return false;
        double difference = 0;
        for (int i = 0; i < LENGTH; i++) difference += Math.abs((a[i] & 0xFF) - (b[i] & 0xFF));
        return difference / LENGTH <= MAX_DIFFERENCE;
    }

    private static double mean(byte[] p) {
        double sum = 0;
        for (byte v : p) sum += v & 0xFF;
        return sum / p.length;
    }

    private static double product(byte[] a, double meanA, byte[] b, double meanB) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) sum += ((a[i] & 0xFF) - meanA) * ((b[i] & 0xFF) - meanB);
        return sum;
    }

    /** For the settings. */
    static String write(byte[] print) {
        StringBuilder s = new StringBuilder(LENGTH * 2);
        for (byte v : print) s.append(Character.forDigit(v >> 4 & 15, 16)).append(Character.forDigit(v & 15, 16));
        return s.toString();
    }

    /** @return null when the text is not a usable print */
    static byte[] read(String text) {
        if (text == null || text.length() != LENGTH * 2) return null;
        byte[] out = new byte[LENGTH];
        for (int i = 0; i < LENGTH; i++) {
            int high = Character.digit(text.charAt(i * 2), 16);
            int low = Character.digit(text.charAt(i * 2 + 1), 16);
            if (high < 0 || low < 0) return null;
            out[i] = (byte) (high << 4 | low);
        }
        return clear(out) ? out : null;
    }
}
