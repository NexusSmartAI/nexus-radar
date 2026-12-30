/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class StirTest {
    private final Stir stir = new Stir();

    private static byte[] ground(int light, int x) {
        byte[] g = new byte[Sight.GREY_W * Sight.GREY_H];
        Arrays.fill(g, (byte) light);
        for (int y = 60; y < 120; y++) Arrays.fill(g, y * Sight.GREY_W + x, y * Sight.GREY_W + x + 30, (byte) (light + 60));
        return g;
    }

    @Test
    public void seesSomethingThatComes() {
        assertFalse("the first picture", stir.look(ground(80, 40), 0));
        assertFalse(stir.look(ground(80, 40), 100));
        assertFalse("noise", stir.look(ground(84, 40), 200));
        assertTrue(stir.look(ground(84, 70), 300));
    }

    @Test
    public void knowsWhetherAnotherLookWouldTellSomethingNew() {
        stir.look(ground(80, 40), 0);
        assertFalse("never looked at", stir.still());
        stir.looked(ground(80, 40));
        stir.look(ground(80, 40), 100);
        assertTrue(stir.still());
        stir.look(ground(84, 40), 200);
        assertTrue("noise", stir.still());
        // Too slow to be a movement from one picture to the next, but it adds up.
        for (int x = 41; x < 56; x++) stir.look(ground(80, x), 200 + 40 * x);
        assertFalse(stir.still());
        stir.look(ground(80, 40), 3000);
        assertTrue("as before", stir.still());
        stir.look(ground(150, 40), 3100);
        assertFalse("a light went on", stir.still());
    }

    /** At night less is enough: a person in the dark is hardly brighter than the wall behind him. */
    @Test
    public void isStricterInTheDark() {
        for (int light : new int[]{15, 90}) {
            Stir s = new Stir();
            byte[] empty = new byte[Sight.GREY_W * Sight.GREY_H];
            Arrays.fill(empty, (byte) light);
            byte[] person = empty.clone();
            for (int y = 60; y < 120; y++) Arrays.fill(person, y * Sight.GREY_W + 40, y * Sight.GREY_W + 64, (byte) (light + 8));
            s.look(empty, 0);
            s.looked(empty);
            s.look(empty, 100);
            assertTrue(s.still());
            s.look(person, 200);
            assertEquals(light == 90, s.still());
        }
    }

    @Test
    public void changedLightAndLongStopsAreNoNews() {
        stir.look(ground(80, 40), 0);
        assertFalse(stir.look(ground(150, 40), 100));
        assertFalse(stir.look(ground(150, 90), 5000));
    }
}
