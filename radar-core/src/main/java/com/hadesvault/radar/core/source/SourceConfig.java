/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import com.hadesvault.radar.core.Zone;

import java.util.Locale;
import java.util.Map;

/**
 * One source as the user has set it up. The engine and the hub get copies; change only your own copy and give it to
 * RadarSettings. Values from a file are checked, because an old or damaged file must not stop the app.
 */
public final class SourceConfig {
    /** "cam:" and the camera ID of Android. */
    public static final String CAMERA = "cam:";
    /** "screen:" and a number: a part of the screen. */
    public static final String SCREEN = "screen:";
    /** "rec:" and the place: one of the views in the videos that the player's recorder writes. */
    public static final String RECORDER = "rec:";
    /** The four views of the first player, in the order of the picture: front and rear above, left and right below. */
    public static final Place[] RECORDER_PLACES = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};
    public static final int MAX_ID = 72;
    private static final int MAX_TEXT = 200;
    /** Smallest side of a screen part, in thousandths of the screen. */
    public static final int MIN_PART = 50;
    /** A line that is not drawn. */
    public static final int NO_LINE = -1;

    public final String id;
    public Place place = Place.REAR;
    /** Extra clockwise turn: 0, 90, 180, 270. */
    public int turn;
    public boolean mirror;
    /** The user has confirmed the place, and that left and right are not swapped. */
    public boolean checked;
    /** Part of the screen, or of the recorder's picture, in thousandths. Not used by cameras. */
    public int partLeft, partTop, partRight = 1000, partBottom = 1000;
    /** Screen part: a small place that always looks the same while the 360 picture is shown, in thousandths too. */
    public int anchorLeft = 450, anchorTop = 450, anchorRight = 550, anchorBottom = 550;
    /** How that place looks, see {@link Anchor}. Empty: not learned, and then the part cannot be confirmed. */
    public String anchor = "";
    /** Watched zone in percent of the picture. */
    public int zoneCenter = 50, zoneWidth = 60, zoneTop = 40;
    /** Not a fisheye picture: straight things look straight. */
    public boolean straight;
    /** Rows in percent of the picture height, or NO_LINE: the horizon, and the ground five metres before the car. */
    public int horizon = NO_LINE, markRow = NO_LINE;
    /**
     * View of the recorder: the user has said where it lies, whether it is mirrored and what lens it has. Else it is one of
     * the four views of the first player, whose numbers are measured.
     */
    public boolean laid;
    /** Which videos these are, see RecorderLink.series; "" only for videos with the names of the first player. */
    public String series = "";
    /** A lens that is not the measured one, see LensShape; "" when nothing is known about it. */
    public String lens = "";
    /** Width of the view compared with its height, in hundredths; 0 when not known. */
    public int shape;

    public SourceConfig(String id) {
        this.id = id;
    }

    /** First values for a camera that was just chosen. */
    public static SourceConfig of(CameraInfo camera) {
        SourceConfig c = new SourceConfig(CAMERA + camera.id);
        // Android shows a "front" camera like a mirror. A camera on a car must not swap left and right.
        c.mirror = camera.side == CameraInfo.Side.FRONT;
        return c;
    }

    /** A view of the recorder. Its place is known, so there is nothing to confirm. */
    public static SourceConfig recorder(Place place) {
        SourceConfig c = new SourceConfig(RECORDER + place.name().toLowerCase(Locale.ROOT));
        c.checked = true;
        // The wide pictures show the ground around the car nearly from edge to edge.
        c.zoneWidth = 80;
        c.zoneTop = 30;
        c.clean();
        return c;
    }

    /** A view of the recorder at another place in the picture than usual, or with another lens. */
    static SourceConfig recorder(PictureLayout.Part part) {
        SourceConfig c = recorder(part.place);
        c.laid = true;
        c.series = part.series;
        c.lens = part.lens;
        c.shape = part.shape;
        c.partLeft = part.left;
        c.partTop = part.top;
        c.partRight = part.right;
        c.partBottom = part.bottom;
        c.mirror = part.mirror;
        c.clean();
        return c;
    }

    public boolean isCamera() {
        return id.startsWith(CAMERA);
    }

    public boolean isRecorder() {
        return id.startsWith(RECORDER);
    }

    public boolean isScreen() {
        return id.startsWith(SCREEN);
    }

    /** The lens and the mounting are the measured ones of the first player, so metres mean something. */
    public boolean measured() {
        return isRecorder() && !laid;
    }

    /** Which view of the recorder this ID means, or null. */
    private static Place recorderPlace(String id) {
        for (Place p : RECORDER_PLACES) if (id.equals(RECORDER + p.name().toLowerCase(Locale.ROOT))) return p;
        return null;
    }

    /** Only for {@link #isCamera()}. */
    public String cameraId() {
        return id.substring(CAMERA.length());
    }

    public Zone zone() {
        return new Zone(zoneCenter / 100f, zoneWidth / 100f, zoneTop / 100f);
    }

    /** The fixed place as a screen part of its own, so that both can be moved and read in the same way. */
    public SourceConfig anchorArea() {
        SourceConfig a = new SourceConfig(id);
        a.partLeft = anchorLeft;
        a.partTop = anchorTop;
        a.partRight = anchorRight;
        a.partBottom = anchorBottom;
        return a;
    }

    /** Another place looks different, so it must be learned again. */
    public void anchorArea(SourceConfig area) {
        anchorLeft = area.partLeft;
        anchorTop = area.partTop;
        anchorRight = area.partRight;
        anchorBottom = area.partBottom;
        anchor = "";
    }

    /** @return null when the entry is not usable */
    public static SourceConfig read(Map<String, ?> m, String key) {
        Object id = m.get(key + "id");
        if (!(id instanceof String) || !validId((String) id)) return null;
        Object place = m.get(key + "place");
        SourceConfig c = new SourceConfig((String) id);
        boolean known = false;
        for (Place p : Place.values()) {
            if (!p.name().equals(place)) continue;
            c.place = p;
            known = true;
        }
        c.turn = number(m, key + "turn", 0);
        c.mirror = flag(m, key + "mirror");
        c.checked = known && flag(m, key + "checked");
        c.partLeft = number(m, key + "left", c.partLeft);
        c.partTop = number(m, key + "top", c.partTop);
        c.partRight = number(m, key + "right", c.partRight);
        c.partBottom = number(m, key + "bottom", c.partBottom);
        c.anchorLeft = number(m, key + "anchor_left", c.anchorLeft);
        c.anchorTop = number(m, key + "anchor_top", c.anchorTop);
        c.anchorRight = number(m, key + "anchor_right", c.anchorRight);
        c.anchorBottom = number(m, key + "anchor_bottom", c.anchorBottom);
        Object anchor = m.get(key + "anchor");
        if (anchor instanceof String) c.anchor = (String) anchor;
        c.zoneCenter = number(m, key + "zone_center", c.zoneCenter);
        c.zoneWidth = number(m, key + "zone_width", c.zoneWidth);
        c.zoneTop = number(m, key + "zone_top", c.zoneTop);
        c.straight = flag(m, key + "straight");
        c.horizon = number(m, key + "horizon", c.horizon);
        c.markRow = number(m, key + "mark", c.markRow);
        c.laid = flag(m, key + "laid");
        c.series = text(m, key + "series");
        c.lens = text(m, key + "lens");
        c.shape = number(m, key + "shape", 0);
        c.clean();
        return c;
    }

    public void write(Map<String, Object> m, String key) {
        m.put(key + "id", id);
        m.put(key + "place", place.name());
        m.put(key + "turn", turn);
        m.put(key + "mirror", mirror);
        m.put(key + "checked", checked);
        m.put(key + "left", partLeft);
        m.put(key + "top", partTop);
        m.put(key + "right", partRight);
        m.put(key + "bottom", partBottom);
        m.put(key + "anchor_left", anchorLeft);
        m.put(key + "anchor_top", anchorTop);
        m.put(key + "anchor_right", anchorRight);
        m.put(key + "anchor_bottom", anchorBottom);
        m.put(key + "anchor", anchor);
        m.put(key + "zone_center", zoneCenter);
        m.put(key + "zone_width", zoneWidth);
        m.put(key + "zone_top", zoneTop);
        m.put(key + "straight", straight);
        m.put(key + "horizon", horizon);
        m.put(key + "mark", markRow);
        m.put(key + "laid", laid);
        m.put(key + "series", series);
        m.put(key + "lens", lens);
        m.put(key + "shape", shape);
    }

    /** Brings all values into their limits. */
    public void clean() {
        turn = Geometry.norm(turn) / 90 * 90;
        partLeft = limit(partLeft, 0, 1000 - MIN_PART);
        partTop = limit(partTop, 0, 1000 - MIN_PART);
        partRight = limit(partRight, partLeft + MIN_PART, 1000);
        partBottom = limit(partBottom, partTop + MIN_PART, 1000);
        anchorLeft = limit(anchorLeft, 0, 1000 - MIN_PART);
        anchorTop = limit(anchorTop, 0, 1000 - MIN_PART);
        anchorRight = limit(anchorRight, anchorLeft + MIN_PART, 1000);
        anchorBottom = limit(anchorBottom, anchorTop + MIN_PART, 1000);
        if (!isScreen() || Anchor.read(anchor) == null) anchor = "";
        if (isRecorder()) {
            place = recorderPlace(id);
            turn = 0;
            if (!laid) usual();
        } else {
            laid = false;
            series = "";
        }
        if (series.length() > MAX_TEXT) series = "";
        if (lens.length() > MAX_TEXT) lens = "";
        shape = limit(shape, 0, 1000);
        // Without it nobody could tell the 360 picture from anything else at this place.
        if (isScreen() && anchor.isEmpty()) checked = false;
        zoneCenter = limit(zoneCenter, 20, 80);
        zoneWidth = limit(zoneWidth, 20, 100);
        zoneTop = limit(zoneTop, 0, 80);
        horizon = limit(horizon, NO_LINE, 90);
        markRow = limit(markRow, NO_LINE, 100);
        // The ground is below the horizon.
        if (horizon == NO_LINE || markRow <= horizon) markRow = NO_LINE;
    }

    /** The places and the lenses of the first player. */
    private void usual() {
        // The recorder keeps the picture as the camera sees it; everywhere here the right edge of the rear is the right side.
        mirror = place == Place.REAR;
        partLeft = place == Place.REAR || place == Place.RIGHT ? 500 : 0;
        partTop = place == Place.LEFT || place == Place.RIGHT ? 500 : 0;
        partRight = partLeft + 500;
        partBottom = partTop + 500;
        series = lens = "";
        shape = 0;
    }

    public SourceConfig copy() {
        SourceConfig c = new SourceConfig(id);
        c.place = place;
        c.turn = turn;
        c.mirror = mirror;
        c.checked = checked;
        c.partLeft = partLeft;
        c.partTop = partTop;
        c.partRight = partRight;
        c.partBottom = partBottom;
        c.anchorLeft = anchorLeft;
        c.anchorTop = anchorTop;
        c.anchorRight = anchorRight;
        c.anchorBottom = anchorBottom;
        c.anchor = anchor;
        c.zoneCenter = zoneCenter;
        c.zoneWidth = zoneWidth;
        c.zoneTop = zoneTop;
        c.straight = straight;
        c.horizon = horizon;
        c.markRow = markRow;
        c.laid = laid;
        c.series = series;
        c.lens = lens;
        c.shape = shape;
        return c;
    }

    public boolean same(SourceConfig o) {
        return id.equals(o.id) && place == o.place && turn == o.turn && mirror == o.mirror && checked == o.checked
                && partLeft == o.partLeft && partTop == o.partTop && partRight == o.partRight
                && partBottom == o.partBottom && anchorLeft == o.anchorLeft && anchorTop == o.anchorTop
                && anchorRight == o.anchorRight && anchorBottom == o.anchorBottom && anchor.equals(o.anchor) && zoneCenter == o.zoneCenter && zoneWidth == o.zoneWidth
                && zoneTop == o.zoneTop && straight == o.straight && horizon == o.horizon && markRow == o.markRow
                && laid == o.laid && series.equals(o.series) && lens.equals(o.lens) && shape == o.shape;
    }

    private static boolean validId(String id) {
        return id.length() <= MAX_ID && (id.startsWith(CAMERA) && id.length() > CAMERA.length()
                || id.startsWith(SCREEN) && id.length() > SCREEN.length() || recorderPlace(id) != null);
    }

    private static boolean flag(Map<String, ?> m, String key) {
        return Boolean.TRUE.equals(m.get(key));
    }

    private static String text(Map<String, ?> m, String key) {
        Object v = m.get(key);
        return v instanceof String ? (String) v : "";
    }

    private static int number(Map<String, ?> m, String key, int def) {
        Object v = m.get(key);
        return v instanceof Integer ? (Integer) v : def;
    }

    private static int limit(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
