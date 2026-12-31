/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/** Takes the parts of a drawn shape. Android and the tests on a PC make their own paths from the same text. */
interface Outline {
    void move(float x, float y);

    void line(float x, float y);

    void curve(float x1, float y1, float x2, float y2, float x, float y);

    void close();

    /** Reads a path as in an SVG file, but only with the letters M, L, C and Z, all numbers with a space or comma between. */
    static void read(String path, Outline to) {
        String[] parts = path.trim().split("[\\s,]+");
        int i = 0;
        while (i < parts.length) {
            String what = parts[i++];
            switch (what) {
                case "M": to.move(number(parts, i), number(parts, i + 1)); i += 2; break;
                case "L": to.line(number(parts, i), number(parts, i + 1)); i += 2; break;
                case "C":
                    to.curve(number(parts, i), number(parts, i + 1), number(parts, i + 2), number(parts, i + 3),
                            number(parts, i + 4), number(parts, i + 5));
                    i += 6;
                    break;
                case "Z": to.close(); break;
                default: throw new IllegalArgumentException("path: " + what);
            }
        }
    }

    private static float number(String[] parts, int i) {
        return Float.parseFloat(parts[i]);
    }

    /** How big a shape is, with its bends. */
    final class Bounds implements Outline {
        private static final int STEPS = 16;
        final float[] edges = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        private float x, y;

        @Override
        public void move(float x, float y) {
            this.x = x;
            this.y = y;
            edges[0] = Math.min(edges[0], x);
            edges[1] = Math.min(edges[1], y);
            edges[2] = Math.max(edges[2], x);
            edges[3] = Math.max(edges[3], y);
        }

        @Override
        public void line(float x, float y) {
            move(x, y);
        }

        @Override
        public void curve(float x1, float y1, float x2, float y2, float x3, float y3) {
            float x0 = x;
            float y0 = y;
            for (int i = 1; i <= STEPS; i++) {
                float t = (float) i / STEPS;
                float u = 1 - t;
                float a = u * u * u;
                float b = 3 * u * u * t;
                float c = 3 * u * t * t;
                float d = t * t * t;
                move(a * x0 + b * x1 + c * x2 + d * x3, a * y0 + b * y1 + c * y2 + d * y3);
            }
        }

        @Override
        public void close() {
        }
    }
}
