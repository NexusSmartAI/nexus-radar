/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

/** One raw answer of a detector. Objects are reused from frame to frame. */
public final class Detection {
    /** Class number of the model; {@link LabelMap} gives it a meaning. */
    public int label;
    public float score;
    /** Box as a share of the upright picture, 0 to 1. */
    public float left, top, right, bottom;

    public void set(int label, float score, float left, float top, float right, float bottom) {
        this.label = label;
        this.score = score;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    public static Detection[] array(int size) {
        Detection[] all = new Detection[size];
        for (int i = 0; i < size; i++) all[i] = new Detection();
        return all;
    }
}
