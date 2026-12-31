/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Random;
import org.junit.Test;

/** What the pictures say about the own car. They must never say that it stands when it drives, or when nothing is to be seen. */
public class OwnStillTest {
    private static final int WIDE = 320, HIGH = 180;
    /** From the slowest to the fastest pictures that a source gives. */
    private static final int[] APART = {60, 100, 150, 200, 300, 400, 500};
    private final int[] noise = new int[99_991];
    private int next;

    public OwnStillTest() {
        Random random = new Random(3);
        for (int i = 0; i < noise.length; i++) noise[i] = (int) Math.round(random.nextGaussian());
    }

    /** Bright bars on a dark road, with the noise of a camera. */
    private byte[] picture(int bars, int high, double way) {
        byte[] g = new byte[WIDE * HIGH];
        for (int y = 0; y < HIGH; y++) {
            for (int x = 0; x < WIDE; x++) {
                int v = 14;
                int u = (int) (x + way) % WIDE;
                if (bright(u, bars) && y > 60 && y < 60 + high) v = 70;
                v += noise[next++ % noise.length];
                g[y * WIDE + x] = (byte) Math.max(0, Math.min(255, v));
            }
        }
        return g;
    }

    /** Not at equal distances: such bars would come to lie on each other again, which no road does. One bar is a single lamp. */
    private static boolean bright(int u, int bars) {
        if (bars == 1) return u > 100 && u < 112;
        for (int i = 0, from = 0; i < bars; i++, from += 11 + i * 7 % 17) if (u >= from && u < from + 5 + i * 3 % 7) return true;
        return false;
    }

    /** @return whether it ever said that the car stands. @param speed points in a second */
    private boolean stands(int apart, int bars, int high, double speed, int views) {
        OwnStill own = new OwnStill(4);
        boolean ever = false;
        for (int k = 0; k < 40; k++) {
            long ms = 1000 + (long) k * apart;
            for (int v = 0; v < views; v++) ever |= own.look(v, picture(bars, high, speed * k * apart / 1000), ms + v);
        }
        return ever;
    }

    @Test
    public void aStandingCarIsSeen() {
        for (int apart : APART) assertTrue(apart + " ms", stands(apart, 16, 60, 0, 4));
    }

    @Test
    public void inTheDarkOrInFogNothingIsSaid() {
        for (int apart : APART) assertFalse(apart + " ms", stands(apart, 0, 0, 0, 4));
        assertFalse("one lamp", stands(200, 1, 8, 0, 4));
    }

    /** The slowest: 1 m/s moves what is a few metres away by some ten points in a second. */
    @Test
    public void aSlowCarDoesNotStand() {
        for (int apart : APART) for (int speed : new int[]{12, 40, 110}) assertFalse(apart + " ms, " + speed, stands(apart, 16, 60, speed, 4));
    }

    @Test
    public void oneViewAloneSaysNothing() {
        assertFalse(stands(200, 16, 60, 0, 1));
    }

    /** A recorder that hangs gives the same picture again and again while the car drives. */
    @Test
    public void theSamePictureAgainSaysNothing() {
        OwnStill own = new OwnStill(4);
        byte[] one = picture(16, 60, 0);
        for (int k = 0; k < 40; k++) for (int v = 0; v < 4; v++) assertFalse(own.look(v, one, 1000 + k * 200));
    }

    @Test
    public void itSaysSoWhenTheCarSetsOff() {
        OwnStill own = new OwnStill(4);
        boolean says = false;
        long ms = 0;
        for (int k = 0; k < 20; k++, ms += 200) for (int v = 0; v < 4; v++) says = own.look(v, picture(16, 60, 0), ms);
        assertTrue(says);
        for (int k = 0; k < 8; k++, ms += 200) for (int v = 0; v < 4; v++) says = own.look(v, picture(16, 60, 8 * k), ms);
        assertFalse(says);
    }
}
