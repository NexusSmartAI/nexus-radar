/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.TypedValue;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.Watch;
import com.hadesvault.radar.host.R;

import java.util.Arrays;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The car from above for one surface and one thread. The ground is kept as a picture and is drawn again only when the state of a
 * camera, the alert, the scale or the size changes, so a new moment costs little on a slow player. The figures are made as
 * pictures on a thread of their own.
 */
public final class CarPainter {
    /** No text is smaller, in sp. */
    private static final float LEAST_SP = 18;
    /** The ground of the drawing in the first theme. */
    public static final int GROUND = Palette.GRAPHITE.top;
    /** The lines of the lane stay so long after the last time when both were seen, so that they do not blink. */
    private static final long LINES_MS = 1000;
    private static final CarState STILL = CarState.still(CarState.Say.NOTHING);
    /** One for all surfaces. It ends when it has nothing to do. */
    private static final Executor WORKER = worker();

    private final CanvasPen pen;
    private final CarDrawing drawing;
    private final Figures figures;
    /** Pictures of figures that are still being made. */
    private final AtomicInteger waiting = new AtomicInteger();
    /** How many have been made. */
    private final AtomicInteger made = new AtomicInteger();
    private final Placed things = new Placed();
    private Ring ring = new Ring();
    private final Stage.Choice choice = new Stage.Choice();
    private final Paint copy = new Paint();
    private final Rect band = new Rect();
    private final boolean words;
    private String theme;
    private float least;
    private Stage stage;
    private long linesMs = Long.MIN_VALUE;
    private Bitmap ground;
    // What the ground was drawn for.
    private CarState grounded;
    private boolean lined;
    private final int[] steps = new int[CarState.SIDES.length];

    /** @param words false where other views show the alert and the state */
    public CarPainter(Context c, boolean words) {
        this(c, words, WORKER);
    }

    private CarPainter(Context c, boolean words, Executor worker) {
        pen = new CanvasPen(c);
        this.words = words;
        figures = new Figures(CanvasPen.maker(c), r -> {
            waiting.incrementAndGet();
            worker.execute(() -> {
                try {
                    r.run();
                } finally {
                    made.incrementAndGet();
                    waiting.decrementAndGet();
                }
            });
        }, () -> { });
        drawing = new CarDrawing(texts(c), figures);
        least = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LEAST_SP, c.getResources().getDisplayMetrics());
    }

    /** For a picture that is drawn only once: it makes its figures while it is drawn. */
    public static CarPainter once(Context c) {
        return new CarPainter(c, false, Runnable::run);
    }

    /** With words, for a surface that is drawn so seldom that each picture has to be complete. */
    public static CarPainter seldom(Context c) {
        return new CarPainter(c, true, Runnable::run);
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
        for (Watch w : Watch.values()) if (w != Watch.YES) watch[w.ordinal()] = c.getString(Names.brief(w));
        return new CarDrawing.Texts(watch, c.getString(R.string.car_aid), c.getString(R.string.car_aid_brief), c.getString(R.string.car_moved),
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
        if (state.drive.lines) linesMs = now;
        boolean lines = linesMs != Long.MIN_VALUE && now - linesMs < LINES_MS && stage.scale != Stage.Scale.BACK;
        if (grounded == null || !state.looksLike(grounded) || lines != lined || state.drive.stands() != grounded.drive.stands() && stage.full
                || !sameLight()) {
            if (ground == null || ground.getWidth() != w || ground.getHeight() != h) {
                ground = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                ground.setHasAlpha(false);
            }
            pen.on(new Canvas(ground));
            drawing.ground(pen, stage, state, ring, lines);
            grounded = state;
            lined = lines;
            System.arraycopy(ring.steps, 0, steps, 0, steps.length);
        }
        c.drawBitmap(ground, 0, 0, copy);
        things.update(state, stage, now);
        pen.on(c);
        int before = made.get();
        drawing.live(pen, stage, state, things, ring);
        // A long vehicle behind the car reaches into the band, but the words stand before it.
        if (stage.cover < h) {
            band.set(0, stage.cover, w, h);
            c.drawBitmap(ground, band, band, copy);
        }
        drawing.message(pen, stage, state);
        return things.moving || ring.moving || lines != state.drive.lines || waiting.get() > 0 || made.get() != before;
    }

    private void stage(int w, int h, Stage.Scale scale) {
        if (stage != null && stage.width == w && stage.height == h && stage.scale == scale) return;
        stage = new Stage(w, h, least, words, scale);
        grounded = null;
    }

    /** The light of a view depends only on whether anybody has looked there lately. */
    private boolean sameLight() {
        for (int i = 0; i < steps.length; i++) if (steps[i] == 0 != (ring.steps[i] == 0)) return false;
        return true;
    }

    /** Only the car and its unlit cameras, at once into the canvas. */
    public void still(Canvas c, int w, int h) {
        stage(w, h, Stage.Scale.NEAR);
        ring.update(STILL, 0);
        things.update(STILL, stage, 0);
        pen.on(c);
        drawing.ground(pen, stage, STILL, ring, false);
        drawing.live(pen, stage, STILL, things, ring);
    }

    /** Frees all pictures while something else is shown. */
    public void rest() {
        ground = null;
        grounded = null;
        stage = null;
        ring = new Ring();
        figures.rest();
        Arrays.fill(steps, 0);
    }
}
