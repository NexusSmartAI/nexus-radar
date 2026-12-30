/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.util.List;
import java.util.function.LongSupplier;

/**
 * The detector with the fastest {@link Way} for this player. It starts with the way that was found before, or with the
 * safe one. When it was never measured, or has become much slower, it tries the others one after the other, with the
 * ordinary looks of the detection, see {@link WayTrial}. A way that fails is not used again; if it ends the whole app, the
 * next start knows it from the {@link ModelGuard}. There is never more than one network in the memory.
 */
public final class AutoDetector implements Detector {
    public interface Opener {
        Detector open(Way way, int width, int height) throws DetectorException;
    }

    /** So many looks in a row must be slower before the ways are measured again. */
    static final int RECENT = 25;
    static final long AGAIN_MS = 10 * 60_000;
    private static final int MOST_TRIALS = 3;

    private final ModelGuard guard;
    private final WayStore store;
    private final Opener opener;
    private final LongSupplier clock;
    private final int cores;
    private final int[] recent = new int[RECENT];
    private int recentCount;
    private GuardedDetector real;
    private int width;
    private int height;
    private Way way;
    private WayTrial trial;
    private int trials;
    private long trialMs;
    private boolean calm;
    /** The usual time with this way and shape, 0 when not known yet. */
    private int usualMs;
    private boolean change;

    private AutoDetector(ModelGuard guard, WayStore store, int cores, int width, int height, LongSupplier clock,
            Opener opener) {
        this.width = width;
        this.height = height;
        this.guard = guard;
        this.store = store;
        this.cores = cores;
        this.clock = clock;
        this.opener = opener;
    }

    /** On the thread of the detection. @param width and height: first shape of the input, see {@link #shape} */
    public static AutoDetector open(ModelGuard guard, WayStore store, int cores, int width, int height,
            LongSupplier clock, Opener opener) throws DetectorException {
        AutoDetector d = new AutoDetector(guard, store, cores, width, height, clock, opener);
        Way best = store.best();
        if (best != null) {
            try {
                d.use(best);
                return d;
            } catch (DetectorException | RuntimeException | LinkageError e) {
                store.bad(best);
            }
        }
        d.use(Way.SAFE);
        return d;
    }

    private void use(Way w) throws DetectorException {
        // First the old one: two at a time would need twice the memory.
        if (real != null) real.close();
        real = null;
        real = GuardedDetector.open(guard, w.toString(), () -> opener.open(w, width, height));
        way = w;
        recentCount = usualMs = 0;
    }

    @Override
    public void shape(int width, int height) throws DetectorException {
        if (width == this.width && height == this.height && real != null) return;
        this.width = width;
        this.height = height;
        trial = null; // Times for another shape cannot be compared.
        change = false;
        use(way);
    }

    @Override
    public int threads() {
        return way.threads;
    }

    @Override
    public void calm(boolean now) {
        calm = now;
    }

    @Override
    public String way() {
        return way.toString();
    }

    @Override
    public int inputWidth() {
        return real.inputWidth();
    }

    @Override
    public int inputHeight() {
        return real.inputHeight();
    }

    @Override
    public boolean keepsShape() {
        return real.keepsShape();
    }

    @Override
    public int detect(byte[] rgb, int width, int height, Detection[] out) throws DetectorException {
        if (real == null) use(Way.SAFE);
        if (calm) prepare();
        int n;
        try {
            n = real.detect(rgb, width, height, out);
        } catch (DetectorException | RuntimeException | LinkageError e) {
            if (!way.equals(Way.SAFE)) {
                store.bad(way);
                trial = null;
                change = false;
                use(Way.SAFE);
            }
            throw e;
        }
        ran(real.runMs());
        return n;
    }

    /** Opens the next way of a trial. It takes part of a second, so not while the driver needs the detection most. */
    private void prepare() throws DetectorException {
        if (trial == null && wanted()) {
            List<Way> others = Way.all(cores);
            others.removeIf(store::isBad);
            trial = new WayTrial(way, others);
            trials++;
            trialMs = clock.getAsLong();
        }
        while (change) {
            change = false;
            Way next = trial.way();
            try {
                use(next);
            } catch (DetectorException | RuntimeException | LinkageError e) {
                store.bad(next);
                if (next.equals(Way.SAFE)) throw e;
                change = trial.failed();
            }
        }
        if (trial != null && trial.over()) {
            store.best(trial.best(), trial.bestMs());
            trial = null;
        }
    }

    private boolean wanted() {
        if (store.best() == null) return trials < MOST_TRIALS;
        if (trials >= MOST_TRIALS || recentCount < RECENT || trials > 0 && clock.getAsLong() - trialMs < AGAIN_MS) return false;
        int now = WayTrial.middle(recent, RECENT);
        if (usualMs == 0) usualMs = now;
        return now > 2 * usualMs;
    }

    private void ran(int ms) {
        if (real.trusted()) store.good(way);
        if (trial != null) {
            if (calm && !change) change = trial.ran(ms);
            return;
        }
        if (recentCount == RECENT) System.arraycopy(recent, 1, recent, 0, --recentCount);
        recent[recentCount++] = ms;
    }

    @Override
    public void close() {
        if (real != null) real.close();
        real = null;
    }
}
