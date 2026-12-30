/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import com.hadesvault.radar.core.detect.LensShape;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Which camera views are in one picture of the recorder: one to four parts, each with its side of the car. It is only a
 * proposal until the owner has looked at it, see AutoSetUp.useLayout. Never changes; free of Android.
 */
public final class PictureLayout {
    /** The simple forms, in the order in which they are offered. The usual order of sides goes with them as a first guess. */
    public enum Form {
        ONE(Place.FRONT), SIDE_BY_SIDE(Place.FRONT, Place.REAR), STACKED(Place.FRONT, Place.REAR),
        FOUR(Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT);

        private final Place[] usual;

        Form(Place... usual) {
            this.usual = usual;
        }
    }

    /** One view. Left, top, right and bottom are thousandths of the picture. */
    public static final class Part {
        public final int left, top, right, bottom;
        /** Its side of the car, or null: there is no camera in this part. */
        public final Place place;
        /** Left and right must be swapped before it is shown. */
        public final boolean mirror;
        /** As in {@link SourceConfig}; they stay with this part of the picture, whatever side it shows. */
        final String lens, series;
        final int shape;

        public Part(int left, int top, int right, int bottom, Place place, boolean mirror) {
            this(left, top, right, bottom, place, mirror, usualLens(right - left, bottom - top), "", 0);
        }

        private Part(int left, int top, int right, int bottom, Place place, boolean mirror, String lens, String series,
                int shape) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.place = place;
            this.mirror = mirror;
            this.lens = lens;
            this.series = series;
            this.shape = shape;
        }

        private static Part of(SourceConfig c) {
            String lens = c.laid ? c.lens : usualLens(c.partRight - c.partLeft, c.partBottom - c.partTop);
            return new Part(c.partLeft, c.partTop, c.partRight, c.partBottom, c.place, c.mirror, lens, c.series, c.shape);
        }

        /**
         * Four views in one picture are the way of 360 systems, whose lenses are all very wide. One or two larger views are
         * taken for ordinary cameras. A guess, not a measurement.
         */
        private static String usualLens(int width, int height) {
            return (width == 500 && height == 500 ? LensShape.FISHEYE : LensShape.NORMAL).toString();
        }

        public boolean same(Part o) {
            return at(o) && place == o.place && mirror == o.mirror;
        }

        boolean at(Part o) {
            return left == o.left && top == o.top && right == o.right && bottom == o.bottom;
        }

        Part with(Place side, boolean swapped) {
            return new Part(left, top, right, bottom, side, swapped, lens, series, shape);
        }
    }

    /** One to four, in the order of the picture. */
    public final List<Part> parts;

    /** @throws IllegalArgumentException for parts that no picture can have, or two views of one side */
    public PictureLayout(List<Part> parts) {
        if (parts.isEmpty() || parts.size() > SourceConfig.RECORDER_PLACES.length) throw new IllegalArgumentException("parts");
        Set<Place> seen = EnumSet.noneOf(Place.class);
        for (Part p : parts) {
            boolean inside = p.left >= 0 && p.top >= 0 && p.right <= 1000 && p.bottom <= 1000
                    && p.right - p.left >= SourceConfig.MIN_PART && p.bottom - p.top >= SourceConfig.MIN_PART;
            boolean side = p.place == null || Arrays.asList(SourceConfig.RECORDER_PLACES).contains(p.place) && seen.add(p.place);
            if (!inside || !side) throw new IllegalArgumentException("part");
        }
        this.parts = Collections.unmodifiableList(new ArrayList<>(parts));
    }

    public static PictureLayout of(Form form) {
        int columns = form == Form.SIDE_BY_SIDE || form == Form.FOUR ? 2 : 1;
        int rows = form == Form.STACKED || form == Form.FOUR ? 2 : 1;
        List<Part> out = new ArrayList<>();
        for (int i = 0; i < form.usual.length; i++) {
            int w = 1000 / columns, h = 1000 / rows, x = i % columns * w, y = i / columns * h;
            out.add(new Part(x, y, x + w, y + h, form.usual[i], form.usual[i] == Place.REAR));
        }
        return new PictureLayout(out);
    }

    /** The form with the same parts, whatever sides they show; or null. */
    public Form form() {
        for (Form f : Form.values()) {
            List<Part> usual = of(f).parts;
            boolean same = usual.size() == parts.size();
            for (int i = 0; same && i < usual.size(); i++) {
                same = usual.get(i).at(parts.get(i));
            }
            if (same) return f;
        }
        return null;
    }

    /**
     * Another side for one part. The part that had this side gets the one of this part, so no side is there twice.
     *
     * @param side null when no camera is in this part
     */
    public PictureLayout withPlace(int part, Place side) {
        List<Part> out = new ArrayList<>(parts);
        Place before = parts.get(part).place;
        for (int i = 0; i < out.size(); i++) {
            Part p = out.get(i);
            if (i == part) out.set(i, p.with(side, side == before ? p.mirror : side == Place.REAR));
            else if (side != null && p.place == side) out.set(i, p.with(before, before == Place.REAR));
        }
        return new PictureLayout(out);
    }

    public PictureLayout withMirror(int part, boolean mirror) {
        List<Part> out = new ArrayList<>(parts);
        out.set(part, parts.get(part).with(parts.get(part).place, mirror));
        return new PictureLayout(out);
    }

    /** The views to show or to save; parts without a camera are left out. */
    public List<SourceConfig> sources() {
        List<SourceConfig> out = new ArrayList<>();
        for (Part p : parts) {
            if (p.place == null) continue;
            SourceConfig c = SourceConfig.recorder(p), usual = SourceConfig.recorder(p.place);
            boolean same = c.partLeft == usual.partLeft && c.partTop == usual.partTop && c.partRight == usual.partRight
                    && c.partBottom == usual.partBottom && c.mirror == usual.mirror && c.series.isEmpty()
                    && c.lens.equals(LensShape.FISHEYE.toString());
            // A view at its usual place, in the videos of the first player, stays what it was: its numbers are measured.
            out.add(same ? usual : c);
        }
        return out;
    }

    /** What the settings have now, or null without a view of the recorder. A view that was taken out is a part without a camera. */
    public static PictureLayout of(List<SourceConfig> sources) {
        List<Part> found = new ArrayList<>();
        for (SourceConfig c : sources) {
            if (c.isRecorder()) found.add(Part.of(c));
        }
        if (found.isEmpty()) return null;
        for (Form f : Form.values()) {
            List<Part> slots = new ArrayList<>();
            int fits = 0;
            for (Part slot : of(f).parts) {
                Part in = slot.with(null, false);
                for (Part p : found) {
                    if (!p.at(slot)) continue;
                    in = p;
                    fits++;
                }
                slots.add(in);
            }
            if (fits == found.size()) return new PictureLayout(slots);
        }
        return new PictureLayout(found);
    }
}
