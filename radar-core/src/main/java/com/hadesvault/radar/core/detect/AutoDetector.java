/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.util.Arrays;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * The detector with the fastest {@link Way} for this player. It starts with the way that was found before, or with the one
 * that is most likely the fastest. When it was never measured, or stays much slower than it was then, it compares it with the
 * others, with the ordinary looks of the detection, see {@link WayTrial}. Not while the player itself is slow for a moment: once
 * a trial in the first busy minutes has chosen the slower way, and the choice stayed. A way that fails is not used again; if it
 * ends the whole app, the next start knows it from the {@link ModelGuard}. There is never more than one network in the memory.
 */
public final class AutoDetector implements Detector {
    public interface Opener {
        Detector open(Way way, int width, int height) throws DetectorException;
    }

    /** So many looks together tell the present time of a look. */
    static final int RECENT = 25;
    /** Between two trials, and so long a way must have been slow before it is measured again: no busy moment lasts so long. */
    static final long AGAIN_MS = 10 * 60_000;
    private static final int MOST_TRIALS = 3;
    /** Compared with the shortest usual time since the start, the player is not busy now. */
    private static final float CALM = 1.25f;
    /** Compared with the time that was kept with the choice, something has changed. */
    static final float SLOWER = 1.5f;

    private final ModelGuard guard;
    private final WayStore store;
    private final Opener opener;
    private final LongSupplier clock;
    private final LongSupplier nanos;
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
    /** The shortest usual time with this way and shape in this start, 0 when not known yet. */
    private int leastMs;
    /** The usual time of the last looks, 0 when not known. */
    private int nowMs;
    /** Since when it is much slower than the kept time; 0 when it is not. */
    private long slowMs;
    private boolean change;

    private AutoDetector(ModelGuard guard, WayStore store, int cores, int width, int height, LongSupplier clock,
            LongSupplier nanos, Opener opener) {
        this.width = width;
        this.height = height;
        this.guard = guard;
        this.store = store;
        this.cores = cores;
        this.clock = clock;
        this.nanos = nanos;
        this.opener = opener;
    }

    /** On the thread of the detection. @param width and height: first shape of the input, see {@link #shape} */
    public static AutoDetector open(ModelGuard guard, WayStore store, int cores, int width, int height,
            LongSupplier clock, Opener opener) throws DetectorException {
        return open(guard, store, cores, width, height, clock, System::nanoTime, opener);
    }

    /** @param nanos measures the runs */
    static AutoDetector open(ModelGuard guard, WayStore store, int cores, int width, int height,
            LongSupplier clock, LongSupplier nanos, Opener opener) throws DetectorException {
        AutoDetector d = new AutoDetector(guard, store, cores, width, height, clock, nanos, opener);
        Way start = store.best();
        if (start == null) start = Way.first(cores);
        if (!store.isBad(start)) {
            try {
                d.use(start);
                return d;
            } catch (DetectorException | RuntimeException | LinkageError e) {
                store.bad(start);
            }
        }
        d.use(Way.SAFE);
        return d;
    }

    private void use(Way w) throws DetectorException {
        // First the old one: two at a time would need twice the memory.
        if (real != null) real.close();
        real = null;
        real = GuardedDetector.open(guard, w.toString(), () -> opener.open(w, width, height), nanos);
        way = w;
        recentCount = leastMs = nowMs = 0;
        slowMs = 0;
    }

    @Override
    public void shape(int width, int height) throws DetectorException {
        if (width == this.width && height == this.height && real != null) return;
        this.width = width;
        this.height = height;
        // Times for another shape cannot be compared. What is only tried now is not kept.
        Way back = trial == null ? way : trial.best();
        trial = null;
        change = false;
        use(back);
    }

    @Override
    public int threads() {
        return way.threads;
    }

    @Override
    public void calm(boolean now) {
        // The driver needs the detection most: whatever is open goes on, and the round begins again later.
        if (calm && !now && trial != null) {
            trial.interrupted();
            change = !trial.way().equals(way);
        }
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
            if (!trial.gaveUp()) store.best(trial.best(), trial.bestMs());
            trial = null;
        }
    }

    private boolean wanted() {
        if (nowMs == 0 || trials >= MOST_TRIALS || trials > 0 && clock.getAsLong() - trialMs < AGAIN_MS) return false;
        if (nowMs > CALM * leastMs) return false;
        return store.best() == null || slowMs != 0 && clock.getAsLong() - slowMs >= AGAIN_MS;
    }

    private void ran(int ms) {
        if (real.trusted()) store.good(way);
        if (trial != null) {
            if (calm && !change) change = trial.ran(ms);
            return;
        }
        recent[recentCount++] = ms;
        if (recentCount < RECENT) return;
        recentCount = 0;
        Arrays.sort(recent);
        nowMs = Math.max(1, recent[RECENT / 2]);
        if (leastMs == 0 || nowMs < leastMs) leastMs = nowMs;
        int kept = store.bestMs();
        if (kept == 0 || nowMs <= SLOWER * kept) slowMs = 0;
        else if (slowMs == 0) slowMs = Math.max(1, clock.getAsLong());
    }

    @Override
    public void close() {
        if (real != null) real.close();
        real = null;
    }
}
