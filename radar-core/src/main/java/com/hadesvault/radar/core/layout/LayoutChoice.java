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
 * views, but a view counts only after the user has said its side: when the recorder shows the sides in an unusual order, a
 * guess is wrong as often as right. A side without a view is not watched, and Radar has to say so. Main thread.
 */
public final class LayoutChoice {
    /** The sides of a car, in the order in which most recorders show them. */
    public static final Place[] SIDES = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};
    /** What the usual order counts against the movement, which counts up to 1. */
    private static final float USUAL = 0.35f;
    /** With fewer pairs the movement counts less. */
    private static final float ENOUGH_PAIRS = 6;
    /** Less movement says nothing. In tests with one car nearly all above it were right, but few views come so far. */
    private static final float SEEN = 0.6f;
    /** Below this a view gets no guess at all. */
    private static final float LEAST = 0.3f;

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
        boolean other = false;
        for (int i = 0; i < n; i++) for (int k = 0; k < SIDES.length; k++) other |= score[i][k] > 0 && k != usual(i);
        // One view at another place than usual: then the order of the others is not known either.
        for (int i = 0; i < n && !other; i++) if (usual(i) >= 0) score[i][usual(i)] += USUAL;
        int[] best = new int[n];
        most = -1;
        choose(score, 0, 0, 0, new int[n], best);
        for (int i = 0; i < n; i++) if (best[i] >= 0) views.get(i).guess = SIDES[best[i]];
    }

    /** Place of this view in the usual order, or -1 when there is none for so many. */
    private int usual(int view) {
        int all = layout.views.size() + layout.empty.size();
        // A single camera can as well be the one for reversing.
        if (all > 4 || all == 1) return -1;
        // The black places count too: the third view stays the third.
        int at = view;
        ViewPart p = layout.views.get(view);
        for (ViewPart e : layout.empty) if (e.top < p.top || e.top == p.top && e.left < p.left) at++;
        return all == 3 && at == 2 ? -1 : at;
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
        for (int k = 0; k < SIDES.length; k++) if (score[k] < SEEN) score[k] = 0;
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
            if ((used & 1 << side) != 0 || score[view][side] < LEAST) continue;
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
