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
    /** What it is, by all values of the model together; null when the detector gives only one class number. */
    public Kind kind;
    /** For a person: the two-wheeler that was seen below, too weakly to be a thing of its own; or null. */
    Kind cycle;
    /** Named after that two-wheeler; the box is still the one of the person. */
    boolean rider;
    /** Called something that hardly stands beside a road, see {@link LabelMap#odd}. */
    boolean odd;
    /** So many classes with the highest values are remembered, for {@link UnsureLog}. */
    static final int BEST = 3;
    /** Their numbers, the best first; -1 when not known. */
    final int[] best = {-1, -1, -1};
    final float[] bestValues = new float[BEST];
    /** So much surer than others it must be to begin something new. Set by {@link PostProcess}. */
    float doubt;
    /** Its size rules out a car, or a bus and a lorry. */
    public boolean notCar, notBig;
    /** See {@link Track#still}. */
    boolean still;
    /** Box as a share of the upright picture, 0 to 1. */
    public float left, top, right, bottom;
    /** Number of the thing in the {@link Tracker} of its view that took this answer, 0 when none did. */
    public int track;

    public void set(int label, float score, float left, float top, float right, float bottom) {
        this.label = label;
        kind = cycle = null;
        doubt = 0;
        track = 0;
        notCar = notBig = rider = odd = still = false;
        best[0] = -1;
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
