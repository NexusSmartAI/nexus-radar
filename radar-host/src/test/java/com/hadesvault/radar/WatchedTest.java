/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.Watched.Title;
import com.hadesvault.radar.core.Banner;
import com.hadesvault.radar.core.Outage;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** The title must never sound better than what Radar sees. */
public class WatchedTest {
    private static final Place[] SIDES = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};

    /** One camera for each side, in the order front, rear, left, right. */
    private static Watched of(Watch... sides) {
        Watched w = new Watched();
        for (int i = 0; i < sides.length; i++) w.add(SIDES[i], sides[i] == Watch.YES, sides[i]);
        return w;
    }

    @Test
    public void onlyALivePictureWithDetectionIsWatched() {
        for (Banner b : Banner.values()) {
            assertNotEquals("without a picture: " + b, Watch.YES, Watch.of(false, b));
            assertEquals(b.name(), b.live(), Watch.of(true, b) == Watch.YES);
        }
        assertEquals(Watch.STARTING, Watch.of(false, Banner.OPENING));
        assertEquals(Watch.STARTING, Watch.of(true, Banner.STARTING));
        for (Banner b : new Banner[]{Banner.TOO_SLOW, Banner.SELDOM, Banner.DETECTION_OFF, Banner.STOPPED, Banner.NOT_AVAILABLE, Banner.CAMERA_STOPPED}) {
            assertEquals(b.name(), Watch.NOT, Watch.of(true, b));
        }
    }

    @Test
    public void runningIsSaidOnlyWhenAllFourSidesAreWatched() {
        for (int bits = 0; bits < 81; bits++) {
            Watch[] w = new Watch[4];
            boolean all = true;
            for (int i = 0, rest = bits; i < 4; i++, rest /= 3) {
                w[i] = rest % 3 == 0 ? Watch.YES : rest % 3 == 1 ? Watch.NOT : Watch.STARTING;
                all &= w[i] == Watch.YES;
            }
            assertEquals(Arrays.toString(w), all, of(w).title() == Title.RUNNING);
        }
        assertNotEquals("a side without a camera", Title.RUNNING, of(Watch.YES, Watch.YES, Watch.YES).title());
    }

    @Test
    public void theTitleNamesTheSides() {
        Watched w = of(Watch.NOT, Watch.YES, Watch.NOT, Watch.YES);
        assertEquals(Title.NOT, w.title());
        assertEquals(Arrays.asList(Place.FRONT, Place.LEFT), w.named());
        w = of(Watch.NOT, Watch.YES);
        assertEquals("shorter than the names of three", Title.ONLY, w.title());
        assertEquals(Collections.singletonList(Place.REAR), w.named());
        w = of(Watch.YES, Watch.YES, Watch.YES, Watch.YES);
        w.add(Place.REAR, false, Watch.NOT);
        assertEquals(Title.PARTLY, w.title());
        assertEquals(Collections.singletonList(Place.REAR), w.named());
        assertTrue(of(Watch.YES, Watch.YES, Watch.YES, Watch.YES).named().isEmpty());
    }

    @Test
    public void aFaultIsNotHiddenBehindTheStart() {
        assertEquals(Title.STARTING, of(Watch.YES, Watch.STARTING, Watch.YES, Watch.YES).title());
        Watched w = of(Watch.YES, Watch.STARTING, Watch.NOT, Watch.YES);
        assertEquals(Title.NOT, w.title());
        assertEquals(Arrays.asList(Place.REAR, Place.LEFT), w.named());
        assertEquals(Title.STARTING, of(Watch.STARTING, Watch.STARTING, Watch.NOT, Watch.NOT).title());
    }

    @Test
    public void withoutAPictureAndWithoutDetectionAreNotTheSame() {
        assertEquals(Title.NO_PICTURES, of(Watch.NOT, Watch.NOT, Watch.NOT, Watch.NOT).title());
        Watched w = new Watched();
        for (Place p : SIDES) w.add(p, true, Watch.NOT);
        assertEquals(Title.NO_SIDE, w.title());
        w = new Watched();
        w.add(Place.INSIDE, true, Watch.YES);
        assertEquals("the inside is no side of the car", Title.NO_SIDE, w.title());
    }

    /** One video of each camera: only what is true for the whole recorder may be said without a name. */
    @Test
    public void oneFaultForAllIsNotTwoFaults() {
        for (Banner b : new Banner[]{Banner.NO_STICK, Banner.CAMERA_BLOCKED, Banner.NOT_RECORDING, Banner.RECORDER_PAUSED, Banner.STICK_BUSY, Banner.STICK_SLOW,
                Banner.STICK_FULL, Banner.STICK_EMPTY, Banner.RECORDER_NOT_STARTED}) {
            assertTrue(b.name(), Watched.same(b, "dvr/@_f", "dvr/@_b"));
        }
        for (Banner b : new Banner[]{Banner.SOURCE_UNAVAILABLE, Banner.CAMERA_FAILED, Banner.CAMERA_STOPPED}) {
            assertFalse(b.name(), Watched.same(b, "dvr/@_f", "dvr/@_b"));
            assertTrue(b.name(), Watched.same(b, "dvr/@", "dvr/@"));
            assertTrue("the first player: " + b, Watched.same(b, "", ""));
        }
        for (Banner b : new Banner[]{Banner.SELDOM, Banner.TOO_SLOW, Banner.WATCHING}) assertFalse(b.name(), Watched.same(b, "", ""));
    }

    /** The recorder has stopped: all sides at once, one sign, and no other word until a picture is there again. */
    @Test
    public void theLargeSignWaitsForTheOutageAndStaysUntilItsEnd() {
        Watched w = of(Watch.NOT, Watch.NOT, Watch.NOT, Watch.NOT);
        w.outage(Outage.State.NONE);
        assertEquals("a slow stick", Title.NO_SIDE, w.title());
        w.outage(Outage.State.NO_PICTURES);
        assertEquals(Title.NO_PICTURES, w.title());
        w = of(Watch.STARTING, Watch.STARTING, Watch.STARTING, Watch.STARTING);
        w.outage(Outage.State.NO_PICTURES);
        assertEquals("Radar tries again", Title.NO_PICTURES, w.title());
        w.outage(Outage.State.STARTING);
        assertEquals("the recorder comes late after the start of the player", Title.STARTING, w.title());
        w = of(Watch.NOT, Watch.NOT);
        w.outage(Outage.State.STARTING);
        assertEquals("a fault is not hidden behind the start", Title.NO_PICTURES, w.title());
        w = of(Watch.YES, Watch.STARTING, Watch.STARTING, Watch.STARTING);
        w.outage(Outage.State.NO_PICTURES);
        assertEquals("the first picture is there", Title.STARTING, w.title());
    }

    /** The detector has stopped while driving, and the pictures go on. */
    @Test
    public void picturesThatNobodyLooksAtGetTheLargeSignToo() {
        Watched w = new Watched();
        for (Place p : SIDES) w.add(p, true, Watch.NOT);
        assertFalse("for a moment only", w.lost());
        w.outage(Outage.State.NOT_WATCHED);
        assertEquals(Title.NO_SIDE, w.title());
        assertTrue(w.lost());
        w = new Watched();
        for (Place p : SIDES) w.add(p, true, Watch.STARTING);
        w.outage(Outage.State.NOT_WATCHED);
        assertEquals("the detector is tried again", Title.NO_SIDE, w.title());
        assertTrue(w.lost());
        w = new Watched();
        w.add(Place.FRONT, true, Watch.YES);
        w.outage(Outage.State.NOT_WATCHED);
        assertEquals("the first answer is there", Title.ONLY, w.title());
        assertFalse(w.lost());
    }

    @Test
    public void theViewFromAboveIsForSidesWithoutACameraOfTheirOwn() {
        Watched w = new Watched();
        w.add(Place.TOP, true, Watch.YES);
        assertEquals(Title.RUNNING, w.title());
        w.add(Place.REAR, false, Watch.NOT);
        assertEquals(Title.NOT, w.title());
        assertEquals(Collections.singletonList(Place.REAR), w.named());
        assertTrue(w.camera(Place.TOP) && w.camera(Place.REAR));
        assertFalse(w.camera(Place.LEFT));
        assertEquals("never the inside", Watch.NOT, w.side(Place.INSIDE));
    }
}
