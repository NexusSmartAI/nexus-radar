/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Translates the class numbers of a model. COCO models count in different ways (80 or 90 classes, from 0 or 1), so
 * the numbers come from the label file that belongs to the model: line n, counted from 0, names class n.
 */
public final class LabelMap {
    public static final int MAX_LABELS = 1000;
    private final Kind[] kinds;
    /** Walls, pillars and parked things are often called one of these, and with a high value. */
    private static final List<String> ODD = Arrays.asList("elephant", "bear", "zebra", "giraffe");
    private final String[] names;
    private final boolean[] odd;
    /**
     * Trained for the roads of this app, so its exact names can be believed. Others know no three-wheeler, call it a bus, and
     * are sure of it.
     */
    public final boolean knowsTheRoads;
    /** Whether it has any class for things that stand low in the way. */
    public final boolean knowsLowThings;

    private LabelMap(Kind[] kinds, String[] names) {
        this.kinds = kinds;
        this.names = names;
        odd = new boolean[names.length];
        for (int i = 0; i < odd.length; i++) odd[i] = ODD.contains(names[i].trim().toLowerCase(Locale.ROOT));
        knowsTheRoads = has(Kind.THREE_WHEELER) && has(Kind.VAN);
        knowsLowThings = has(Kind.CONE) || has(Kind.POLE) || has(Kind.KERB) || has(Kind.BARRIER);
    }

    /** @return null if the text is not a usable label list; without "person" it is surely the wrong file */
    public static LabelMap parse(String text) {
        String[] lines = text.split("\r?\n", -1);
        // The line break at the end of a file is not a class.
        if (lines[lines.length - 1].isEmpty()) lines = Arrays.copyOf(lines, lines.length - 1);
        if (lines.length > MAX_LABELS) return null;
        Kind[] kinds = new Kind[lines.length];
        boolean person = false;
        for (int i = 0; i < lines.length; i++) {
            kinds[i] = Kind.byName(lines[i]);
            person |= kinds[i] == Kind.PERSON;
        }
        return person ? new LabelMap(kinds, lines) : null;
    }

    /** Classes of the model, also those that the app does not use. */
    public int size() {
        return kinds.length;
    }

    public boolean has(Kind kind) {
        return Arrays.asList(kinds).contains(kind);
    }

    /** As it stands in the label file. */
    String name(int label) {
        return names[label];
    }

    /** Whether this animal is so rare on a road that a model for everything is mostly wrong about it. */
    boolean odd(int label) {
        return label >= 0 && label < odd.length && odd[label];
    }

    public Kind kind(int label) {
        return label >= 0 && label < kinds.length ? kinds[label] : null;
    }
}
