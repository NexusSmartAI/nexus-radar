/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.Nap;

import java.util.Arrays;
import java.util.Locale;

/**
 * Measures how many looks in a second this player can do within Radar's share of the processor, and chooses its
 * {@link PlayerSpeed}. The first minutes after a start do not count, because the player is busy then; nor does a hot player.
 * One odd minute changes nothing: several results in a row must agree, more for the way up than for the way down. Any thread.
 */
public final class SpeedMeter {
    static final long WARM_UP_MS = 5 * 60_000;
    /** Looks for one result. */
    static final int LOOKS = 40;
    static final int DOWN = 2, UP = 3;
    /** So much beyond the limit a result must lie. */
    private static final float MARGIN = 0.1f;

    /** Cores that Radar may use all the time. */
    private final float allowed;
    private final float[] costs = new float[LOOKS];
    private int count;
    private long beganMs = -1;
    private PlayerSpeed speed;
    private float looks;
    private PlayerSpeed other;
    private int agree;

    /**
     * @param cores of the player
     * @param share that Radar may use of all of them
     * @param known what {@link #toString} has given before, or null. It belongs to one model and one version of the app
     */
    public SpeedMeter(int cores, float share, String known) {
        allowed = Math.max(0.1f, Math.max(1, cores) * share);
        read(known);
    }

    private void read(String text) {
        String[] p = text == null ? new String[0] : text.split(",");
        if (p.length != 2) return;
        try {
            float l = Float.parseFloat(p[1]);
            if (!(l > 0 && l < 1000)) return;
            for (PlayerSpeed s : PlayerSpeed.values()) if (s.name().equals(p[0])) speed = s;
            if (speed != null) looks = l;
        } catch (NumberFormatException e) {
            // Then it is measured again.
        }
    }

    /**
     * One look is over.
     *
     * @param cpuMs    what all threads of the app have worked for it, below 0 when not known
     * @param threads  of the detector
     * @param strained the player is hot or short of memory
     * @return whether the speed has changed; then {@link #toString} should be kept
     */
    public synchronized boolean look(long startMs, long endMs, long cpuMs, int threads, boolean strained) {
        long took = endMs - startMs;
        if (took <= 0 || took > Nap.SLEPT_MS) return false;
        if (beganMs < 0) beganMs = startMs;
        if (startMs - beganMs < WARM_UP_MS) return false;
        if (strained) {
            count = 0;
            return false;
        }
        costs[count++] = Math.max(took, (cpuMs >= 0 ? cpuMs : took * threads) / allowed);
        if (count < LOOKS) return false;
        count = 0;
        Arrays.sort(costs);
        float now = 1000 / costs[LOOKS / 2];
        PlayerSpeed old = speed();
        boolean up = PlayerSpeed.of(now).compareTo(old) > 0;
        // Just beyond the limit it stays as it is, or it would go to and fro.
        PlayerSpeed found = PlayerSpeed.of(up ? now * (1 - MARGIN) : now * (1 + MARGIN));
        if (up ? found.compareTo(old) < 0 : found.compareTo(old) > 0) found = old;
        if (found == speed) {
            looks += (now - looks) * 0.2f;
            agree = 0;
            return false;
        }
        agree = found == other ? agree + 1 : 1;
        other = found;
        if (agree < (up ? UP : DOWN)) return false;
        speed = found;
        looks = now;
        agree = 0;
        return true;
    }

    /** MIDDLE until it is known. */
    public synchronized PlayerSpeed speed() {
        return speed == null ? PlayerSpeed.MIDDLE : speed;
    }

    /** Possible looks in a second at all views together, 0 when not known. */
    public synchronized float looks() {
        return looks;
    }

    /** For the settings; "" when nothing is known. */
    @Override
    public synchronized String toString() {
        return speed == null ? "" : speed.name() + String.format(Locale.ROOT, ",%.2f", looks);
    }
}
