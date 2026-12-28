/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.nio.FloatBuffer;

/**
 * Reads the answer of a YOLOX model that was exported without its last step. Each line belongs to one cell of three grids
 * (step 8, 16 and 32, row by row) and holds x, y, log width, log height, object, and one value for each class.
 * The model gives object and classes as 0 to 1 already. The same in Python: decode() in training/radar_train/detect.py.
 */
final class YoloxOutput {
    private static final int[] STEPS = {8, 16, 32};
    private static final int BEFORE_CLASSES = 5;
    /** Less sure answers are not handed on. Below the lowest value of the settings, see RadarSettings.minScore. */
    static final float FLOOR = 0.2f;
    /** Bigger sizes are far outside of every picture, and the exponential must stay a usable number. */
    private static final float MAX_LOG = 10;

    private final int inputWidth;
    private final int inputHeight;
    private final int lineLength;
    final int lines;

    YoloxOutput(int inputWidth, int inputHeight, int classes) {
        this.inputWidth = inputWidth;
        this.inputHeight = inputHeight;
        lineLength = BEFORE_CLASSES + classes;
        lines = lines(inputWidth, inputHeight);
    }

    static int lines(int width, int height) {
        int n = 0;
        for (int step : STEPS) n += (width / step) * (height / step);
        return n;
    }

    /**
     * @param answer read with absolute positions
     * @param width  the picture fills this much of the input from the left, in pixels
     * @param height the same from the top
     * @return how many entries of out are valid; the surest ones when there are more
     */
    int read(FloatBuffer answer, int width, int height, Detection[] out) throws DetectorException {
        if (answer.limit() != lines * lineLength) throw new DetectorException("output size");
        int found = 0;
        int line = 0;
        for (int step : STEPS) {
            int columns = inputWidth / step;
            int rows = inputHeight / step;
            for (int row = 0; row < rows; row++) {
                for (int column = 0; column < columns; column++, line++) {
                    int at = line * lineLength;
                    float object = answer.get(at + 4);
                    if (Float.isNaN(object)) throw new DetectorException("output values");
                    if (object < FLOOR) continue; // No class value is above 1.
                    int label = 0;
                    float best = Float.NEGATIVE_INFINITY;
                    for (int i = BEFORE_CLASSES; i < lineLength; i++) {
                        float v = answer.get(at + i);
                        if (v > best) {
                            best = v;
                            label = i - BEFORE_CLASSES;
                        }
                    }
                    float score = object * best;
                    if (!(score >= FLOOR)) continue;
                    int to = found;
                    if (found < out.length) {
                        found++;
                    } else {
                        to = weakest(out);
                        if (out[to].score >= score) continue;
                    }
                    put(out[to], answer, at, column, row, step, width, height, label, score);
                }
            }
        }
        return found;
    }

    private static int weakest(Detection[] out) {
        int at = 0;
        for (int i = 1; i < out.length; i++) {
            if (out[i].score < out[at].score) at = i;
        }
        return at;
    }

    private static void put(Detection d, FloatBuffer a, int at, int column, int row, int step, int width, int height,
            int label, float score) {
        float x = (a.get(at) + column) * step;
        float y = (a.get(at + 1) + row) * step;
        float w = (float) Math.exp(Math.min(a.get(at + 2), MAX_LOG)) * step / 2;
        float h = (float) Math.exp(Math.min(a.get(at + 3), MAX_LOG)) * step / 2;
        d.set(label, score, (x - w) / width, (y - h) / height, (x + w) / width, (y + h) / height);
    }
}
