/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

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
    public void changedLightAndLongStopsAreNoNews() {
        stir.look(ground(80, 40), 0);
        assertFalse(stir.look(ground(150, 40), 100));
        assertFalse(stir.look(ground(150, 90), 5000));
    }
}
