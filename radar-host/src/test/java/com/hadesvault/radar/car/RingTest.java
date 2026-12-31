/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

/** How long ago Radar has looked at a side. */
public class RingTest {
    private static CarState.Camera seen(Place p, Watch w, long answeredMs) {
        return new CarState.Camera("rec:" + p + answeredMs, p, true, w, new Scene(), false, AlertLevel.NONE, false, true, answeredMs);
    }

    @Test
    public void itGetsShorterWithTheAgeOfTheAnswer() {
        long now = 100_000;
        int[][] steps = {{0, 4}, {1200, 4}, {1201, 3}, {1800, 3}, {2400, 2}, {3000, 1}, {3001, 0}, {60_000, 0}};
        for (int[] s : steps) assertEquals(s[0] + " ms", s[1], Ring.step(now - s[0], now));
        assertEquals("no answer yet", 0, Ring.step(0, 500));
    }

    @Test
    public void aSideThatIsNotWatchedIsNeverBlue() {
        for (Watch w : new Watch[]{Watch.NOT, Watch.STARTING}) {
            assertEquals(0, Ring.step(Cars.state(seen(Place.REAR, w, 1000)).side(Place.REAR), 1000));
        }
        assertEquals("no camera", 0, Ring.step(Cars.state(seen(Place.REAR, Watch.YES, 1000)).side(Place.LEFT), 1000));
    }

    @Test
    public void theOlderOfTwoCamerasCountsAndTheViewFromAboveIsForTheOthers() {
        CarState s = Cars.state(seen(Place.REAR, Watch.YES, 5000), seen(Place.REAR, Watch.YES, 3000), seen(Place.TOP, Watch.YES, 4000));
        assertEquals(3000, s.side(Place.REAR).answeredMs);
        assertEquals(4000, s.side(Place.LEFT).answeredMs);
        s = Cars.state(seen(Place.REAR, Watch.YES, 5000), seen(Place.REAR, Watch.YES, 0));
        assertEquals("one has never answered", 0, s.side(Place.REAR).answeredMs);
    }

    @Test
    public void itFillsInAMomentAndGetsShorterAtOnce() {
        Ring r = new Ring();
        CarState old = Cars.state(seen(Place.REAR, Watch.YES, 1000));
        r.update(old, 1500);
        int rear = Place.REAR.ordinal();
        assertEquals("there at once", 1, r.shares[rear], 0);
        assertFalse(r.moving);
        r.update(old, 3300);
        assertEquals(0.5f, r.shares[rear], 0);
        assertFalse("nothing to draw until the next step", r.moving);
        CarState anew = Cars.state(seen(Place.REAR, Watch.YES, 3300));
        r.update(anew, 3350);
        assertTrue(r.moving && r.shares[rear] > 0.5f && r.shares[rear] < 1);
        r.update(anew, 3500);
        assertEquals(1, r.shares[rear], 0);
        assertFalse(r.moving);
    }

    /** Else a calm road would be drawn again at each look. */
    @Test
    public void onlyAStepNeedsANewDrawing() {
        CarState a = new CarState(java.util.Collections.singletonList(seen(Place.REAR, Watch.YES, 1000)), CarState.Say.NOTHING, null, null, 1100);
        CarState.Camera c = a.cameras.get(0);
        CarState b = new CarState(java.util.Collections.singletonList(new CarState.Camera(c.id, c.place, true, c.watch, c.scene, false,
                AlertLevel.NONE, false, true, 2000)), CarState.Say.NOTHING, null, null, 2900);
        assertTrue(a.same(b));
        CarState late = new CarState(b.cameras, CarState.Say.NOTHING, null, null, 3300);
        assertFalse(b.same(late));
        assertTrue("but the ground is the same", b.looksLike(late));
    }
}
