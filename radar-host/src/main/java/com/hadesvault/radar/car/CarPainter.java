/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.TypedValue;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.host.R;

/**
 * The car from above for one surface and one thread. The ground with the cones is kept as a picture and is drawn again only
 * when a camera or the size changes, so a new moment costs little on a slow player.
 */
public final class CarPainter {
    /** No text is smaller, in sp. */
    private static final float LEAST_SP = 18;
    /** The ground of the drawing, the same by day and night. */
    public static final int GROUND = CarDrawing.GROUND;
    private static final CarState STILL = CarState.still(CarState.Say.NOTHING);

    private final CanvasPen pen;
    private final CarDrawing drawing;
    private final Things sides = new Things();
    /** For cameras that give places in metres. Made with the first of them. */
    private Things placed;
    private boolean metres;
    private final Paint copy = new Paint();
    private final boolean words;
    private float least;
    private Stage stage;
    private Bitmap ground;
    private CarState grounded;

    /** @param words false where other views show the alert and the state */
    public CarPainter(Context c, boolean words) {
        pen = new CanvasPen(c);
        this.words = words;
        drawing = new CarDrawing(texts(c));
        least = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LEAST_SP, c.getResources().getDisplayMetrics());
    }

    private static CarDrawing.Texts texts(Context c) {
        String[][] sides = new String[Watch.values().length][];
        String[] brief = new String[sides.length];
        for (Watch w : Watch.values()) {
            if (w == Watch.YES) continue;
            brief[w.ordinal()] = c.getString(Names.brief(w));
            sides[w.ordinal()] = new String[Place.values().length];
            for (Place p : Place.values()) sides[w.ordinal()][p.ordinal()] = Names.side(c, p, w);
        }
        String[] kinds = new String[Kind.values().length];
        for (Kind k : Kind.values()) kinds[k.ordinal()] = c.getString(Names.of(k));
        return new CarDrawing.Texts(sides, brief, kinds, c.getString(R.string.car_aid), c.getString(R.string.car_aid_brief),
                c.getString(R.string.car_moved));
    }

    /** For a canvas that is not shown pixel by pixel. */
    public void leastText(float pixels) {
        if (least != pixels) stage = null;
        least = pixels;
    }

    /**
     * @param now a clock in milliseconds that only goes on
     * @return true while something found is still on its way to its place, so that it should be drawn again soon
     */
    public boolean draw(Canvas c, int w, int h, CarState state, long now) {
        if (stage == null || stage.width != w || stage.height != h || metres != (state.places != null)) {
            metres = state.places != null;
            stage = new Stage(w, h, least, words, metres);
            grounded = null;
        }
        if (!state.looksLike(grounded)) {
            if (ground == null || ground.getWidth() != w || ground.getHeight() != h) {
                ground = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                ground.setHasAlpha(false);
            }
            pen.on(new Canvas(ground));
            drawing.ground(pen, stage, state);
            grounded = state;
        }
        c.drawBitmap(ground, 0, 0, copy);
        if (metres && placed == null) placed = new Placed();
        Things things = metres ? placed : sides;
        things.update(state, stage, now);
        pen.on(c);
        CarDrawing.signal(pen, stage, state, now);
        drawing.live(pen, stage, state, things);
        return things.moving;
    }

    /** Only the car and its unlit cameras, at once into the canvas. */
    public void still(Canvas c, int w, int h) {
        if (stage == null || stage.width != w || stage.height != h) stage = new Stage(w, h, least, false);
        pen.on(c);
        drawing.ground(pen, stage, STILL);
    }

    /** Frees the picture of the ground while something else is shown. */
    public void rest() {
        ground = null;
        grounded = null;
        stage = null;
    }
}
