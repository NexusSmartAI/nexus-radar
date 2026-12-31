/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import com.hadesvault.radar.core.Banner;
import com.hadesvault.radar.core.Outage;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.source.Place;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Which sides of the car are watched now, and the one title that follows from it. "Radar is running" stands there only when
 * all four sides are watched, because a driver would else take a quiet side for an empty one. No Android classes.
 */
public final class Watched {
    public enum Title {
        /** All sides are watched. */
        RUNNING,
        STARTING,
        /** One of two cameras of the named sides is not watched. */
        PARTLY,
        /** The named sides are not watched. */
        NOT,
        /** Only the named side is watched. */
        ONLY,
        /** There are pictures, but nothing looks at them; or there has been none for a moment only. */
        NO_SIDE,
        /** Radar runs and has not one live picture. */
        NO_PICTURES
    }

    /** The four sides, in the order of Place. */
    private static final Place[] SIDES = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};

    private final Watch[] own = new Watch[Place.values().length];
    private boolean picture;
    private boolean starting;
    /** Null when nobody knows how long no side has been watched. */
    private Outage.State outage;

    public static Watched of(RadarState s) {
        Watched w = new Watched();
        for (SourceView v : s.sources) w.add(v.config.place, v.live(), Watch.of(v.live(), v.banner));
        w.outage(s.outage);
        return w;
    }

    /** One of the sources when all have the same fault, and the user can understand it without knowing which one it is. */
    static SourceView same(List<SourceView> all) {
        SourceView first = null;
        for (SourceView v : all) {
            if (first == null) first = v;
            if (!v.config.isRecorder() || v.banner != first.banner || !same(v.banner, v.config.series, first.config.series)) return null;
        }
        return first;
    }

    /**
     * Two views with this fault have it for the same reason. With one video for each camera each can have a fault of its own,
     * for example a kind that cannot be read; only the stick, the permission and the recorder itself are the same for all.
     */
    static boolean same(Banner b, String series, String other) {
        if (b.compareTo(Banner.NOT_AVAILABLE) >= 0) return false;
        boolean recorder = b.compareTo(Banner.NOT_RECORDING) >= 0 && b.compareTo(Banner.RECORDER_NOT_STARTED) <= 0;
        return series.equals(other) || b == Banner.NO_STICK || b == Banner.CAMERA_BLOCKED || recorder;
    }

    /** One more camera. @param live its picture is live */
    public void add(Place p, boolean live, Watch watch) {
        Watch before = own[p.ordinal()];
        own[p.ordinal()] = before == null ? watch : before.and(watch);
        picture |= live;
        starting |= watch == Watch.STARTING;
    }

    /** How long no side has been watched, see Outage. */
    public void outage(Outage.State now) {
        outage = now;
    }

    /** A side has a camera of its own. For the view from above: there is one. */
    public boolean camera(Place p) {
        return own[p.ordinal()] != null;
    }

    /** The view from above shows all sides that have no camera of their own. */
    public Watch side(Place p) {
        Watch w = own[p.ordinal()];
        if (w == null && p != Place.INSIDE) w = own[Place.TOP.ordinal()];
        return w == null ? Watch.NOT : w;
    }

    public Title title() {
        if (!picture) {
            // While Radar tries again by itself the sign stays.
            if (outage == Outage.State.NO_PICTURES) return Title.NO_PICTURES;
            if (starting) return Title.STARTING;
            // A slow stick can hold the recorder up for a moment. That is true for all sides, but no reason for the large sign.
            return outage == Outage.State.NONE ? Title.NO_SIDE : Title.NO_PICTURES;
        }
        int missing = sides(false).size();
        if (missing == SIDES.length && outage == Outage.State.NOT_WATCHED) return Title.NO_SIDE;
        if (missing == 0) return sides(Watch.PARTLY).isEmpty() ? Title.RUNNING : Title.PARTLY;
        // Shortly after the start. When one side has a fault, that is more important.
        if (starting && sides(Watch.NOT).isEmpty()) return Title.STARTING;
        return missing == SIDES.length ? starting ? Title.STARTING : Title.NO_SIDE : missing == 3 ? Title.ONLY : Title.NOT;
    }

    /** Radar sees nothing at all, for longer than a moment. That gets the large sign. */
    public boolean lost() {
        Title t = title();
        return t == Title.NO_PICTURES || t == Title.NO_SIDE && outage == Outage.State.NOT_WATCHED;
    }

    /** The sides that the title names; empty when it names none. */
    public List<Place> named() {
        switch (title()) {
            case PARTLY: return sides(Watch.PARTLY);
            case NOT: return sides(false);
            case ONLY: return sides(true);
            default: return Collections.emptyList();
        }
    }

    /** @param watched at least partly */
    private List<Place> sides(boolean watched) {
        List<Place> out = new ArrayList<>();
        for (Place p : SIDES) if (side(p).watched() == watched) out.add(p);
        return out;
    }

    private List<Place> sides(Watch w) {
        List<Place> out = new ArrayList<>();
        for (Place p : SIDES) if (side(p) == w) out.add(p);
        return out;
    }
}
