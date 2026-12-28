/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.util.Random;

/** Whether the 360 picture is still at its place on the screen. */
public class AnchorTest {
    /** A drawn screen in the given size; seed 0 has the logo, others show soft shapes like a map. */
    private static ByteBuffer screen(int w, int h, int seed, int light) {
        ByteBuffer b = ByteBuffer.allocate(w * h * 4);
        double[] r = new Random(seed).doubles(6).toArray();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double u = (double) x / w;
                double v = (double) y / h;
                boolean logo = Math.abs(Math.hypot((u - 0.2) * 1.6, v - 0.2) - 0.05) < 0.02 || Math.abs(u - v) < 0.012;
                double map = 120 + 90 * Math.sin(u * 40 * (r[0] + 0.3) + r[1] * 6) * Math.cos(v * 40 * (r[2] + 0.3) + r[3] * 6);
                int value = Math.min(255, (seed == 0 ? logo ? 220 : 40 : (int) map) + light);
                for (int i = 0; i < 3; i++) b.put((y * w + x) * 4 + i, (byte) value);
            }
        }
        return b;
    }

    private static SourceConfig part() {
        SourceConfig c = new SourceConfig("screen:1");
        SourceConfig area = c.anchorArea();
        area.partLeft = area.partTop = 100;
        area.partRight = area.partBottom = 300;
        c.anchorArea(area);
        return c;
    }

    private static boolean look(AnchorWatch a, SourceConfig c, int w, int h, int seed, int light, long now) {
        return a.look(screen(w, h, seed, light), w * 4, 4, w, h, c, now);
    }

    private static SourceConfig learned() {
        AnchorWatch a = new AnchorWatch();
        SourceConfig c = part();
        assertTrue(look(a, c, 640, 360, 0, 0, 0));
        assertNull("too early", a.learned());
        look(a, c, 640, 360, 0, 0, AnchorWatch.LEARN_MS);
        SourceConfig ready = c.copy();
        ready.anchor = a.learned();
        ready.checked = true;
        ready.clean();
        assertTrue(ready.checked);
        return ready;
    }

    @Test
    public void knowsThePictureAgain() {
        SourceConfig c = learned();
        AnchorWatch a = new AnchorWatch();
        assertTrue(look(a, c, 640, 360, 0, 0, 0));
        assertTrue("another capture size", look(a, c, 960, 540, 0, 0, 0));
        assertTrue("a little lighter", look(a, c, 640, 360, 0, 10, 0));
        assertNull("nothing new is learned", a.learned());
    }

    @Test
    public void anythingElseIsNotThePicture() {
        SourceConfig c = learned();
        AnchorWatch a = new AnchorWatch();
        for (int seed = 1; seed <= 300; seed++) assertFalse("map " + seed, look(a, c, 640, 360, seed, 0, 0));
        assertFalse("a black window", a.look(ByteBuffer.allocate(640 * 360 * 4), 640 * 4, 4, 640, 360, c, 0));
        assertTrue("and it comes back", look(a, c, 640, 360, 0, 0, 0));
    }

    @Test
    public void learnsOnlyAClearPlaceThatStays() {
        AnchorWatch a = new AnchorWatch();
        SourceConfig c = part();
        for (int i = 0; i < 20; i++) {
            look(a, c, 320, 180, i % 2 + 1, 0, i * 500L);
            assertNull("it changes", a.learned());
        }
        for (int i = 0; i < 20; i++) {
            a.look(ByteBuffer.allocate(320 * 180 * 4), 320 * 4, 4, 320, 180, c, 20_000 + i * 500L);
            assertNull("it is even", a.learned());
        }
    }

    @Test
    public void aPartWithoutAFixedPlaceIsNotConfirmed() {
        SourceConfig c = part();
        c.checked = true;
        c.clean();
        assertFalse(c.checked);
        c = learned();
        assertNotNull(Anchor.read(c.anchor));
        assertEquals(c.anchor, Anchor.write(Anchor.read(c.anchor)));
        c.anchor = c.anchor.replace(c.anchor.charAt(0), 'z');
        c.clean();
        assertFalse("damaged", c.checked);
        c = learned();
        c.anchorArea(c.anchorArea());
        c.clean();
        assertFalse("a moved place must be learned again", c.checked);
        SourceConfig camera = new SourceConfig("cam:0");
        camera.checked = true;
        camera.clean();
        assertTrue(camera.checked);
    }
}
