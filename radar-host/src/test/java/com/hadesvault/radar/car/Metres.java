/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.around.AroundThing;
import com.hadesvault.radar.core.around.Lane;
import com.hadesvault.radar.core.around.Places;
import com.hadesvault.radar.core.around.Traffic;
import com.hadesvault.radar.core.around.Way;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import java.util.ArrayList;
import java.util.List;

/** Made-up things around the car in metres. */
final class Metres implements Places {
    final List<AroundThing> all = new ArrayList<>();
    final Scene[] scenes = new Scene[Place.values().length];
    Traffic side = Traffic.LEFT_HAND;
    boolean stands = true;
    /** When all views were looked at. */
    long answeredMs;
    final AlertLevel[] levels = new AlertLevel[Place.values().length];
    long look = 1;
    private int last;

    Metres() {
        for (int i = 0; i < scenes.length; i++) scenes[i] = new Scene();
        java.util.Arrays.fill(levels, AlertLevel.NONE);
    }

    AroundThing add(Kind k, double x, double y, Lane lane) {
        AroundThing t = new AroundThing();
        t.id = ++last;
        t.kind(k);
        t.x = t.aside = (float) x;
        t.y = (float) y;
        t.lane = lane;
        t.way = Way.SAME;
        t.exact = t.confirmed = true;
        t.state = AroundThing.State.SEEN;
        all.add(t);
        return t;
    }

    /** The mark of this thing in a picture. */
    Metres mark(Place p, AroundThing t, int track, AlertLevel level) {
        Cars.add(scenes[p.ordinal()], track, t.kind, 0.4f, 0.4f, 0.6f, 0.6f);
        scenes[p.ordinal()].levels[scenes[p.ordinal()].count - 1] = level;
        t.mark(p, track);
        if (level.compareTo(levels[p.ordinal()]) > 0) levels[p.ordinal()] = level;
        return this;
    }

    CarState state() {
        return state(CarState.Say.NOTHING, CarState.Drive.UNKNOWN);
    }

    CarState state(CarState.Say say, CarState.Drive drive) {
        List<CarState.Camera> c = new ArrayList<>();
        for (Place p : CarState.SIDES) {
            c.add(new CarState.Camera("rec:" + p, p, true, Watch.YES, scenes[p.ordinal()], false, levels[p.ordinal()], false, true,
                    answeredMs));
        }
        return new CarState(c, say, null, this, 0, drive);
    }

    @Override
    public int read(long now, AroundThing[] out) {
        for (int i = 0; i < all.size(); i++) out[i] = all.get(i);
        return all.size();
    }

    @Override
    public long look(long now) {
        return look;
    }

    @Override
    public Traffic traffic() {
        return side;
    }

    @Override
    public boolean stands(long now) {
        return stands;
    }
}
