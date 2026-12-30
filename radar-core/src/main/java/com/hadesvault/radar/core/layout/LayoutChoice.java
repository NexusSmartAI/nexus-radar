/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

import com.hadesvault.radar.core.detect.LensShape;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Which view shows which side of the car, whether it is mirrored, and through what lens. It has a {@link View#guess} for some
 * views, but a view counts only after the user has said its side. The order that many recorders have is no reason for a guess:
 * for one with another order nearly all of it would be wrong. A side without a view is not watched, and Radar has to say so. Main thread.
 */
public final class LayoutChoice {
    /** The sides of a car. */
    public static final Place[] SIDES = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};
    /** With fewer pairs the movement counts less. */
    private static final float ENOUGH_PAIRS = 6;
    /** Less movement says nothing, up to 1. In tests with one car 56 hints of 65 above it were right, and most views got none. */
    private static final float SEEN = 0.7f;

    public static final class View {
        public final ViewPart part;
        private Place guess;
        private Place place;
        private boolean mirror;
        private boolean mirrorChosen;
        private LensShape lens = LensShape.NORMAL;

        private View(ViewPart part) {
            this.part = part;
        }

        /** Only a hint for the question to the user, or null. */
        public Place guess() {
            return guess;
        }

        /** What the user has said. Null: nothing yet, or not used, for example a view from above. */
        public Place place() {
            return place;
        }

        /** Left and right change their sides, so that the right edge of the rear view is the right side of the car. */
        public boolean mirror() {
            return mirror;
        }

        public LensShape lens() {
            return lens;
        }
    }

    public final Layout layout;
    private String series = "";
    private int width;
    private int height;
    public final List<View> views = new ArrayList<>();

    /** @param sense what moved in the same layout, or null */
    public LayoutChoice(Layout layout, MoveSense sense) {
        this.layout = layout;
        for (ViewPart p : layout.views) views.add(new View(p));
        int n = Math.min(views.size(), 8);
        float[][] score = new float[n][SIDES.length];
        for (int i = 0; i < n; i++) {
            if (sense != null) moved(sense, i, score[i]);
        }
        int[] best = new int[n];
        most = -1;
        choose(score, 0, 0, 0, new int[n], best);
        for (int i = 0; i < n; i++) if (best[i] >= 0) views.get(i).guess = SIDES[best[i]];
    }

    /** Which video this choice was made for, and the size of its picture. */
    void of(String series, int width, int height) {
        this.series = series;
        this.width = width;
        this.height = height;
    }

    /** See {@link SourceConfig#series}. */
    public String series() {
        return series;
    }

    /** The same for the video that this choice was made for, whatever is followed now. */
    public List<SourceConfig> confirmed() {
        return confirmed(series, width, height);
    }

    private static void moved(MoveSense s, int view, float[] score) {
        float sure = Math.min(1, s.pairs(view) / ENOUGH_PAIRS);
        float out = s.outward(view) * sure;
        float right = s.toRight(view) * sure;
        // Along the side of the car all goes one way; before and behind it the two halves go against each other.
        score[0] = out - Math.abs(right) / 2;
        score[1] = -out - Math.abs(right) / 2;
        score[2] = -right;
        score[3] = right;
    }

    private float most;

    /** Tries all ways to give each side to one view at the most. */
    private void choose(float[][] score, int view, int used, float sum, int[] now, int[] best) {
        if (view == score.length) {
            if (sum <= most) return;
            most = sum;
            System.arraycopy(now, 0, best, 0, now.length);
            return;
        }
        for (int side = 0; side < SIDES.length; side++) {
            if ((used & 1 << side) != 0 || score[view][side] < SEEN) continue;
            now[view] = side;
            choose(score, view + 1, used | 1 << side, sum + score[view][side], now, best);
        }
        now[view] = -1;
        choose(score, view + 1, used, sum, now, best);
    }

    /** Something else that says which side it is, for example the name of the video. */
    public void hint(View v, Place place) {
        v.guess = place;
    }

    /** The user's choice. The view that had this side before gets the other one. @param place null: do not use this view */
    public void place(View v, Place place) {
        if (place != null && !Arrays.asList(SIDES).contains(place)) throw new IllegalArgumentException("place");
        Place old = v.place;
        if (place != null) for (View o : views) if (o != v && o.place == place) set(o, old);
        set(v, place);
    }

    private static void set(View v, Place place) {
        v.place = place;
        // Most recorders keep the picture as the camera sees it, and only the rear camera looks against the driver.
        if (!v.mirrorChosen) v.mirror = place == Place.REAR;
    }

    public void mirror(View v, boolean mirror) {
        v.mirror = mirror;
        v.mirrorChosen = true;
    }

    public void lens(View v, LensShape lens) {
        v.lens = lens;
    }

    /** The sides that no view shows. */
    public List<Place> notWatched() {
        List<Place> out = new ArrayList<>(Arrays.asList(SIDES));
        for (View v : views) out.remove(v.place);
        return out;
    }

    /** The same for sources that are set up already. */
    public static List<Place> notWatched(List<SourceConfig> sources) {
        List<Place> out = new ArrayList<>(Arrays.asList(SIDES));
        for (SourceConfig c : sources) if (c.checked) out.remove(c.place);
        return out;
    }

    /** The user has said the side of at least one view. */
    public boolean usable() {
        return notWatched().size() < SIDES.length;
    }

    /**
     * Only the views whose side the user has said.
     *
     * @param series which videos it is, see {@link SourceConfig#series}
     * @param width  and height: size of the whole picture of the video
     */
    public List<SourceConfig> confirmed(String series, int width, int height) {
        List<SourceConfig> out = new ArrayList<>();
        for (View v : views) {
            if (v.place == null) continue;
            SourceConfig c = SourceConfig.recorder(v.place);
            c.laid = true;
            c.series = series;
            int[] part = v.part.thousandths();
            c.partLeft = part[0];
            c.partTop = part[1];
            c.partRight = part[2];
            c.partBottom = part[3];
            c.mirror = v.mirror;
            c.lens = v.lens.toString();
            c.shape = Math.round(100 * v.part.shape(width, height));
            c.clean();
            out.add(c);
        }
        return out;
    }
}
