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
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.host.R;

import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The car on its road for one surface and one thread. The ground is kept as a picture and is drawn again only when the state of a
 * camera, the view or the size changes, not for an alert, so a new moment costs little on a slow player. The figures are made as
 * pictures on a thread of their own.
 */
public final class CarPainter {
    /** No text is smaller, in sp. */
    private static final float LEAST_SP = 18;
    /** The ground of the drawing in the first theme. */
    public static final int GROUND = Palette.GRAPHITE.top;
    private static final CarState STILL = CarState.still(CarState.Say.NOTHING);
    /** One for all surfaces. It ends when it has nothing to do. */
    private static final Executor WORKER = worker();

    private final CanvasPen pen;
    private final CarDrawing drawing;
    private final Figures figures;
    private final Shortage shortage = new Shortage();
    /** Pictures of figures that are still being made. */
    private final AtomicInteger waiting = new AtomicInteger();
    /** How many have been made. */
    private final AtomicInteger made = new AtomicInteger();
    private final Placed things = new Placed(new Seats());
    private Ring ring = new Ring();
    private final Stage.Choice choice = new Stage.Choice();
    private final Paint copy = new Paint();
    private final Drawn drawn = new Drawn();
    private final boolean words;
    private String theme;
    private float least;
    private Stage stage;
    /** Null before the first drawing, and while there is no memory for it: then the ground is drawn anew each time. */
    private Bitmap ground;
    // What the ground was drawn for.
    private CarState grounded;
    private boolean lined;

    /** @param words false where other views show the alert and the state */
    public CarPainter(Context c, boolean words) {
        this(c, words, WORKER);
    }

    private CarPainter(Context c, boolean words, Executor worker) {
        pen = new CanvasPen();
        this.words = words;
        figures = new Figures(CanvasPen.maker(), r -> {
            waiting.incrementAndGet();
            worker.execute(() -> {
                try {
                    r.run();
                } finally {
                    made.incrementAndGet();
                    waiting.decrementAndGet();
                }
            });
        }, () -> { }, shortage);
        drawing = new CarDrawing(texts(c), figures);
        least = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LEAST_SP, c.getResources().getDisplayMetrics());
    }

    /** For a picture that is drawn only once: it makes its figures while it is drawn. */
    public static CarPainter once(Context c) {
        return new CarPainter(c, false, Runnable::run);
    }

    /** Some figures are still their plain forms, because their pictures are being made. */
    public boolean waits() {
        return waiting.get() > 0;
    }

    /**
     * Whether this state would look different now only because time has passed since the last drawing. Any thread.
     *
     * @param now on the clock of {@link #draw}
     */
    public boolean differs(CarState state, long now) {
        return drawn.differs(state, now);
    }

    private static Executor worker() {
        ThreadPoolExecutor e = new ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(r, "radar-figures");
            t.setPriority(Thread.MIN_PRIORITY + 1);
            return t;
        });
        e.allowCoreThreadTimeOut(true);
        return e;
    }

    private static CarDrawing.Texts texts(Context c) {
        String[] watch = new String[Watch.values().length];
        String[] above = new String[watch.length];
        for (Watch w : Watch.values()) {
            if (w == Watch.YES) continue;
            watch[w.ordinal()] = c.getString(Names.brief(w));
            above[w.ordinal()] = Names.side(c, Place.TOP, w);
        }
        String[] sides = new String[CarState.SIDES.length];
        for (Place p : CarState.SIDES) sides[p.ordinal()] = Names.begin(c.getString(Names.of(p)));
        return new CarDrawing.Texts(sides, watch, above, c.getString(R.string.car_aid), c.getString(R.string.car_aid_brief), c.getString(R.string.car_moved),
                c.getString(R.string.car_seen), c.getString(R.string.car_expected), c.getString(R.string.car_not_sure),
                c.getString(R.string.car_last_look));
    }

    /** For a canvas that is not shown pixel by pixel. */
    public void leastText(float pixels) {
        if (least != pixels) stage = null;
        least = pixels;
    }

    /** @param name of the launcher's theme; the first one for null and for names that this version does not know */
    public void theme(String name) {
        if (name == null ? theme == null : name.equals(theme)) return;
        theme = name;
        drawing.theme(name);
        grounded = null;
    }

    /**
     * @param now a clock in milliseconds that only goes on, the one of the state
     * @return true while something is still on its way to its place, so that it should be drawn again soon
     */
    public boolean draw(Canvas c, int w, int h, CarState state, long now) {
        stage(w, h, choice.of(state.drive.back, state.drive.kmh, now));
        ring.update(state, now);
        memory(now);
        boolean lines = drawn.lines(state, stage.scale == Stage.Scale.BACK, now);
        drawn.drawn(state, choice.dueMs, now);
        if (grounded == null || !state.sameGround(grounded) || lines != lined) {
            if (ground == null || ground.getWidth() != w || ground.getHeight() != h) {
                // The old one first, so that there is never room needed for two.
                forgetGround();
                if (!shortage.lasts(now)) ground = shortage.make(() -> Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888));
                if (ground != null) ground.setHasAlpha(false);
                else memory(now);
            }
            if (ground != null) {
                pen.on(new Canvas(ground));
                drawing.ground(pen, stage, state, lines);
                grounded = state;
                lined = lines;
            }
        }
        if (ground != null) {
            c.drawBitmap(ground, 0, 0, copy);
        } else {
            pen.on(c);
            drawing.ground(pen, stage, state, lines);
        }
        things.update(state, stage, now);
        pen.on(c);
        int before = made.get();
        drawing.live(pen, stage, state, things, ring);
        drawing.message(pen, stage, state);
        return things.moving || ring.moving || waiting.get() > 0 || made.get() != before;
    }

    /** Frees the pictures when there was no memory for one of them. */
    private void memory(long now) {
        if (figures.time(now)) forgetGround();
    }

    private void forgetGround() {
        ground = null;
        grounded = null;
    }

    private void stage(int w, int h, Stage.Scale scale) {
        if (stage != null && stage.width == w && stage.height == h && stage.scale == scale) return;
        stage = new Stage(w, h, least, words, scale);
        grounded = null;
    }

    /** Only the car on its road, at once into the canvas. */
    public void still(Canvas c, int w, int h) {
        stage(w, h, Stage.Scale.DRIVE);
        ring.update(STILL, 0);
        things.update(STILL, stage, 0);
        pen.on(c);
        drawing.ground(pen, stage, STILL, false);
        drawing.live(pen, stage, STILL, things, ring);
    }

    /** Frees all pictures while something else is shown. */
    public void rest() {
        forgetGround();
        stage = null;
        ring = new Ring();
        figures.rest();
        drawn.forget();
    }
}
