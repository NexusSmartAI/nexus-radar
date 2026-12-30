/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BoxMoverTest {
    private static final int W = 320, H = 180;
    private final BoxMover mover = new BoxMover(W, H);

    /** Quiet ground and one thing with a pattern. */
    private static byte[] scene(int x, int y, int light) {
        byte[] g = new byte[W * H];
        for (int i = 0; i < g.length; i++) g[i] = (byte) (90 + (i % W * 7 + i / W * 3) % 5 + light);
        for (int j = 0; j < 50; j++) {
            for (int i = 0; i < 40; i++) {
                int at = (y + j) * W + x + i;
                if (x + i >= 0 && x + i < W && y + j < H) g[at] = (byte) (40 + (i / 7 * 53 + j / 9 * 97) % 160 + light);
            }
        }
        return g;
    }

    private static Detection at(int x, int y) {
        return PostProcessTest.d(PostProcessTest.CAR, 0.9f, (float) x / W, (float) y / H, (x + 40f) / W, (y + 50f) / H);
    }

    @Test
    public void followsAThing() {
        for (int[] go : new int[][]{{0, 0}, {5, 0}, {-11, 3}, {17, -8}, {-22, 14}, {1, 1}}) {
            Detection d = at(100, 60);
            mover.move(scene(100, 60, 0), scene(100 + go[0], 60 + go[1], 0), d);
            assertEquals(go[0] + "", (100f + go[0]) / W, d.left, 0.5f / W);
            assertEquals((60f + go[1]) / H, d.top, 0.5f / H);
            assertEquals(40f / W, d.right - d.left, 0.001f);
        }
    }

    /** The same thing from nearer: its pattern is a tenth bigger around its middle. */
    @Test
    public void aThingThatComesNearerGetsABiggerBox() {
        byte[] near = scene(-100, 0, 0);
        byte[] far = scene(100, 60, 0);
        for (int y = 57; y < 114; y++) {
            for (int x = 97; x < 143; x++) {
                int fromX = Math.round(119.5f + (x - 119.5f) / 1.1f), fromY = Math.round(84.5f + (y - 84.5f) / 1.1f);
                if (fromX >= 100 && fromX < 140 && fromY >= 60 && fromY < 110) near[y * W + x] = far[fromY * W + fromX];
            }
        }
        Detection d = at(100, 60);
        mover.move(far, near, d);
        assertFalse(mover.lost);
        assertEquals(44f / W, d.right - d.left, 0.5f / W);
        assertEquals(55f / H, d.bottom - d.top, 0.5f / H);
        assertEquals("around its middle", 120f / W, (d.left + d.right) / 2, 1.5f / W);
        mover.move(near, far, d);
        assertEquals("and back", 40f / W, d.right - d.left, 1f / W);
    }

    /** A place outside of the picture fits to nothing, so it must not look better than the empty road. */
    @Test
    public void aThingThatIsGoneIsNotLookedForOutside() {
        assertFalse(mover.find(scene(5, 60, 0), scene(200, 60, 0), 5f / W, 60f / H, 45f / W, 110f / H));
        assertTrue(mover.lost);
        Detection d = at(5, 60);
        mover.move(scene(5, 60, 0), scene(-9, 60, 0), d);
        assertEquals("it can leave the picture", 0, d.left, 0.001f);
        assertEquals(31f / W, d.right, 2f / W);
    }

    @Test
    public void staysWhenTheAnswerIsNotClear() {
        Detection d = at(100, 60);
        mover.move(scene(100, 60, 0), scene(200, 100, 0), d);
        assertEquals("the thing is gone", 100f / W, d.left, 0.001f);
        byte[] flat = new byte[W * H];
        mover.move(flat, scene(110, 60, 0), d);
        assertEquals("nothing to follow", 100f / W, d.left, 0.001f);
        d = at(5, 5);
        d.right = d.left + 0.001f;
        mover.move(scene(5, 5, 0), scene(9, 5, 0), d);
        assertEquals("too small", 5f / W, d.left, 0.001f);
    }

    @Test
    public void aNewAnswerThatWasLostOnTheWayIsLeftOut() {
        Detection gone = at(200, 60);
        gone.score = 0.8f;
        PostProcess p = new PostProcess();
        p.run(new Detection[]{at(100, 60), gone}, 2, PostProcessTest.LABELS, 0.5f);
        assertEquals(2, p.count);
        byte[] before = scene(100, 60, 0);
        byte[] other = scene(200, 60, 0);
        // Both things in one picture; later only the left one is there, a bit further.
        for (int i = 0; i < before.length; i++) if (i % W >= 200) before[i] = other[i];
        mover.move(before, scene(106, 60, 0), p);
        assertEquals(1, p.count);
        assertEquals(106f / W, p.found[0].left, 0.5f / W);
    }

    /** A road as bright as the middle of the thing misses each point by just the detail of the thing. That is no thing any more. */
    @Test
    public void anEmptyRoadIsNotTheThing() {
        byte[] stripes = new byte[W * H];
        byte[] road = new byte[W * H];
        for (int i = 0; i < road.length; i++) {
            stripes[i] = (byte) (i / W % 2 == 0 ? 80 : 120);
            road[i] = 100;
        }
        assertFalse(mover.find(stripes, road, 0.4f, 0.4f, 0.6f, 0.8f));
        assertTrue(mover.lost);
        for (int i = 0; i < road.length; i++) road[i] = (byte) (i / W % 2 == 0 ? 88 : 112);
        assertFalse(mover.find(stripes, road, 0.4f, 0.4f, 0.6f, 0.8f));
        assertFalse("only less light", mover.lost);
    }

    /** "It has not moved" and "nobody knows" are two answers. */
    @Test
    public void tellsWhetherAThingClearlyStaysWhereItIs() {
        Tracker t = new Tracker();
        PostProcess p = new PostProcess();
        p.run(new Detection[]{at(100, 60)}, 1, PostProcessTest.LABELS, 0.5f);
        t.update(p, 0, 1000, 0.5f);
        mover.move(scene(100, 60, 0), scene(100, 60, 0), t);
        assertTrue(t.tracks[0].still);
        mover.move(scene(100, 60, 0), scene(100, 60, 4), t);
        assertTrue("a little more light", t.tracks[0].still);
        mover.move(scene(100, 60, 0), scene(106, 60, 0), t);
        assertFalse("it moves", t.tracks[0].still);
        byte[] dark = new byte[W * H];
        mover.move(dark, dark, t);
        assertFalse("nothing can be seen", t.tracks[0].still || t.tracks[0].lost);
    }

    @Test
    public void nothingBreaksAtTheEdges() {
        for (int x : new int[]{-10, 0, 275, 300}) {
            Detection d = at(x, 125);
            d.left = PostProcess.clamp(d.left);
            d.right = PostProcess.clamp(d.right);
            mover.move(scene(x, 125, 0), scene(x + 4, 129, 0), d);
            assertTrue(d.left >= 0 && d.right <= 1 && d.bottom <= 1);
        }
    }

    @Test
    public void movesTheKnownObjects() {
        Tracker t = new Tracker();
        PostProcess p = new PostProcess();
        p.run(new Detection[]{at(100, 60)}, 1, PostProcessTest.LABELS, 0.5f);
        t.update(p, 0, 1000, 0.5f);
        long seen = t.tracks[0].lastMs;
        for (int i = 0; i < 5; i++) mover.move(scene(100 + i * 6, 60, 0), scene(106 + i * 6, 60, 0), t);
        assertEquals(130f / W, t.tracks[0].left, 1f / W);
        assertEquals("moving is not seeing", seen, t.tracks[0].lastMs);
        assertFalse(t.count == 0);
    }
}
