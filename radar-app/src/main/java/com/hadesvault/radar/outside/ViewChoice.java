/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import com.hadesvault.radar.core.source.Place;

import java.util.ArrayList;
import java.util.List;

/**
 * Which views widget, panel and window show. The inside view is never among them: widget and panel pictures go to
 * another app, and the floating window is seen by everybody in the car.
 */
final class ViewChoice {
    static final class View {
        final String id;
        final Place place;
        final boolean live;

        View(String id, Place place, boolean live) {
            this.id = id;
            this.place = place;
            this.live = live;
        }
    }

    private static final int LEAST_WIDTH = 160;

    private ViewChoice() {
    }

    /** @return at most max positions in the list, in its order */
    static List<Integer> pick(List<View> views, String alertId, boolean reversing, int max) {
        List<Integer> out = new ArrayList<>();
        for (int rank = 0; rank <= 4; rank++) {
            for (int i = 0; i < views.size() && out.size() < max; i++) {
                if (views.get(i).place != Place.INSIDE && rank(views.get(i), alertId, reversing) == rank) out.add(i);
            }
        }
        out.sort(null);
        return out;
    }

    private static int rank(View v, String alertId, boolean reversing) {
        if (v.live && v.id.equals(alertId)) return 0;
        // Also without a picture: another view must not take the place of the rear one while reversing.
        if (reversing && v.place == Place.REAR) return 1;
        if (!v.live) return 4;
        return v.place == Place.TOP ? 2 : 3;
    }

    /** How many views, at most four, are still big enough to see something. */
    static int room(int width, int height) {
        int n = 4;
        while (n > 1 && picture(n, columns(n, width, height), width, height) < LEAST_WIDTH) n--;
        return n;
    }

    /** The number of columns that gives the biggest pictures; with equal ones fewer columns. */
    static int columns(int count, int width, int height) {
        int best = 1;
        for (int i = 2; i <= count; i++) {
            if (picture(count, i, width, height) > picture(count, best, width, height)) best = i;
        }
        return best;
    }

    /** Width of a usual 4:3 picture in one of the places. */
    private static float picture(int count, int columns, int width, int height) {
        return Math.min((float) width / columns, (float) height / rows(count, columns) * 4 / 3);
    }

    static int rows(int count, int columns) {
        return Math.max(1, (count + columns - 1) / columns);
    }
}
