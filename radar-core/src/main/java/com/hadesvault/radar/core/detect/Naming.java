/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * Makes one word out of all values that the model gives for one place. The classes of a group are added up: something that is
 * half a car and half a truck is surely a vehicle. The exact name is only taken when it is clearly ahead inside of its group.
 * One thread; takes no memory after the start.
 */
final class Naming {
    /** Share of its group that a class needs for its exact name. */
    static final float CLEAR = 0.7f;
    /** A single group is preferred to two together that are only so much surer. */
    private static final float SINGLE = 0.1f;
    /** With less than this for all classes that the app knows, the model sees a thing but cannot say which. */
    static final float UNKNOWN = 0.25f;
    /** So sure must it be then that there is a thing at all. */
    static final float THING = 0.4f;
    private static final int GROUPS = Kind.Group.values().length;
    private static final int PERSON = Kind.Group.PERSON.ordinal(), CYCLE = Kind.Group.CYCLE.ordinal(),
            VEHICLE = Kind.Group.VEHICLE.ordinal();

    private final Kind[] kinds;
    private final int[] groups;
    private final float[] sums = new float[GROUPS];
    private final float[] bests = new float[GROUPS];
    private final int[] labels = new int[GROUPS];
    /** Numbers of the classes that are two-wheelers. */
    private final int[] cycles;
    /** Results of the last call: null when it is nothing that the app uses, and how sure that is, 0 to 1. */
    Kind kind;
    float sure;
    /** The class with the highest value of the named group. */
    int label;

    Naming(LabelMap map) {
        kinds = new Kind[map.size()];
        groups = new int[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            kinds[i] = map.kind(i);
            // Long walls look like trains to the present model, so a train says nothing about other vehicles.
            groups[i] = kinds[i] == null || kinds[i] == Kind.TRAIN ? -1 : kinds[i].group.ordinal();
        }
        int n = 0;
        int[] all = new int[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            if (groups[i] == CYCLE) all[n++] = i;
        }
        cycles = Arrays.copyOf(all, n);
    }

    /** Asks only whether it can be a two-wheeler, and leaves the likelier one in kind and label. @return how sure that is, 0 to 1 */
    float cycle(FloatBuffer values, int at) {
        float sum = 0;
        float most = -1;
        for (int i : cycles) {
            float v = values.get(at + i);
            sum += v;
            if (!(v > most)) continue;
            most = v;
            label = i;
        }
        kind = most < 0 ? null : kinds[label];
        return Math.min(1, sum);
    }

    /** @param at place of the first class value; @param object how sure the model is that there is any thing */
    void read(FloatBuffer values, int at, float object) {
        Arrays.fill(sums, 0);
        Arrays.fill(bests, 0);
        float train = 0;
        int trainLabel = 0;
        float all = 0;
        for (int i = 0; i < groups.length; i++) {
            float v = values.get(at + i);
            if (Float.isNaN(v)) {
                take(null, 0, 0);
                return;
            }
            if (v <= 0) continue;
            int g = groups[i];
            if (g < 0) {
                if (kinds[i] == null || v <= train) continue;
                train = v;
                trainLabel = i;
                continue;
            }
            all += v;
            sums[g] += v;
            if (v > bests[g]) {
                bests[g] = v;
                labels[g] = i;
            }
        }
        choose();
        if (train > sure) take(Kind.TRAIN, train, trainLabel);
        if (all >= UNKNOWN || train >= UNKNOWN) return;
        if (object >= THING) take(Kind.OBJECT, 1, -1);
        else kind = null;
    }

    /** Remembers the classes with the highest values, whatever they mean here. */
    void best(FloatBuffer values, int at, Detection to) {
        int[] best = to.best;
        float[] most = to.bestValues;
        Arrays.fill(best, -1);
        Arrays.fill(most, 0);
        for (int i = 0; i < kinds.length; i++) {
            float v = values.get(at + i);
            if (!(v > most[most.length - 1])) continue;
            int k = most.length - 1;
            for (; k > 0 && v > most[k - 1]; k--) {
                most[k] = most[k - 1];
                best[k] = best[k - 1];
            }
            most[k] = v;
            best[k] = i;
        }
    }

    private void choose() {
        float rolls = Math.min(1, sums[VEHICLE] + sums[CYCLE]);
        float rider = Math.min(1, sums[PERSON] + sums[CYCLE]);
        float most = Math.max(rolls, rider);
        for (float s : sums) most = Math.max(most, Math.min(1, s));
        int group = -1;
        for (int g = 0; g < GROUPS; g++) {
            if (sums[g] > 0 && sums[g] >= most - SINGLE && (group < 0 || sums[g] > sums[group])) group = g;
        }
        // No group alone: a rider, whose two-wheeler gives the name when it is the surer part, or something between car and two-wheeler.
        if (group < 0 && rider > rolls) group = sums[CYCLE] >= sums[PERSON] ? CYCLE : PERSON;
        if (group < 0) {
            take(Kind.VEHICLE_OR_CYCLE, most, labels[sums[CYCLE] > sums[VEHICLE] ? CYCLE : VEHICLE]);
            return;
        }
        boolean rolling = group == CYCLE || group == VEHICLE;
        float whole = rolling ? sums[VEHICLE] + sums[CYCLE] : sums[group];
        Kind best = whole > 0 ? kinds[labels[group]] : null;
        if (best != null && bests[group] < CLEAR * whole) {
            boolean mixed = rolling && sums[VEHICLE] < CLEAR * whole;
            best = mixed ? Kind.VEHICLE_OR_CYCLE : Kind.plain(best.group);
        }
        take(best, most, labels[group]);
    }

    private void take(Kind kind, float sure, int label) {
        this.kind = kind;
        this.sure = sure;
        this.label = label;
    }
}
