/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

public class WideViewTest {
    private static final Place[] VIEWS = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};

    private static Detection box(float l, float t, float r, float b) {
        return PostProcessTest.d(PostProcessTest.CAR, 0.9f, l, t, r, b);
    }

    @Test
    public void onlyTheFourViewsOfTheRecorderAreWide() {
        assertNull(WideView.of(Place.INSIDE));
        assertNull(WideView.of(Place.TOP));
    }

    /** The front camera looks down by 24 degrees; there the strip shows the middle of its picture. */
    @Test
    public void theMiddleOfTheLensStaysTheMiddle() {
        float row = (24 + 22) / 56f;
        Detection d = box(0.49f, row - 0.01f, 0.51f, row + 0.01f);
        WideView.of(Place.FRONT).toPicture(d);
        assertEquals(0.5f, (d.left + d.right) / 2, 0.001f);
        assertEquals(0.5f, (d.top + d.bottom) / 2, 0.002f);
        // A degree is 215 / 90 points of a picture that is 480 points wide.
        assertEquals(176 * 0.02 * Math.cos(Math.toRadians(24)) * 215 / 90 / 480, d.right - d.left, 0.0005f);
    }

    @Test
    public void leftStaysLeftAndUpStaysUp() {
        for (Place p : VIEWS) {
            Detection left = box(0.2f, 0.4f, 0.3f, 0.6f);
            Detection right = box(0.7f, 0.4f, 0.8f, 0.6f);
            Detection low = box(0.45f, 0.7f, 0.55f, 0.9f);
            for (Detection d : new Detection[]{left, right, low}) {
                WideView.of(p).toPicture(d);
                assertTrue(d.left < d.right && d.top < d.bottom);
            }
            assertTrue(left.right < low.left && low.right < right.left);
            assertTrue(low.top > left.top);
            assertEquals("both sides are the same", left.left, 1 - right.right, 0.001f);
        }
    }

    /** What is painted at a place of the picture comes to the place in the strip that belongs to it. */
    @Test
    public void theStripAndTheBoxesFitTogether() {
        for (Place p : VIEWS) {
            WideView w = WideView.of(p);
            Detection d = box(0.3f, 0.45f, 0.4f, 0.65f);
            w.toPicture(d);
            byte[] picture = new byte[WideView.FROM_W * WideView.FROM_H * 3];
            for (int y = (int) (d.top * WideView.FROM_H); y < d.bottom * WideView.FROM_H; y++) {
                for (int x = (int) (d.left * WideView.FROM_W); x < d.right * WideView.FROM_W; x++) {
                    int at = (y * WideView.FROM_W + x) * 3;
                    picture[at] = (byte) 200;
                    picture[at + 1] = 100;
                }
            }
            byte[] strip = new byte[WideView.W * WideView.H * 3];
            w.fill(picture, strip);
            int inside = (int) (0.55 * WideView.H) * WideView.W * 3 + (int) (0.35 * WideView.W) * 3;
            assertEquals(p + "", 200, strip[inside] & 0xFF);
            assertEquals(100, strip[inside + 1]);
            assertEquals(0, strip[inside + 2]);
            assertEquals(0, strip[(int) (0.55 * WideView.H) * WideView.W * 3 + (int) (0.7 * WideView.W) * 3]);
        }
    }

    @Test
    public void theOwnCarIsNoObject() {
        WideView left = WideView.of(Place.LEFT);
        WideView right = WideView.of(Place.RIGHT);
        assertTrue(left.ownCar(box(0.85f, 0.5f, 1, 1), Kind.CAR));
        assertFalse(right.ownCar(box(0.85f, 0.5f, 1, 1), Kind.CAR));
        assertTrue(right.ownCar(box(0, 0.5f, 0.15f, 1), Kind.CAR));
        assertFalse("a car that comes from the front reaches above the horizon", left.ownCar(box(0.85f, 0.2f, 1, 1), Kind.CAR));
        assertFalse("something near beside the door", left.ownCar(box(0.4f, 0.3f, 0.8f, 1), Kind.CAR));
        assertTrue("folded mirrors", right.ownCar(box(0, 0.396f, 0.24f, 0.993f), Kind.VEHICLE));
        assertFalse("a child can stand there", right.ownCar(box(0, 0.396f, 0.24f, 0.993f), Kind.PERSON));
        assertTrue(WideView.of(Place.REAR).ownCar(box(0.2f, 0.6f, 0.8f, 1), Kind.CAR));
        assertFalse(WideView.of(Place.REAR).ownCar(box(0.4f, 0.3f, 0.6f, 1), Kind.CAR));
        WideView front = WideView.of(Place.FRONT);
        assertTrue("the empty road", front.ownCar(box(0.05f, 0.3f, 0.95f, 1), Kind.CAR));
        assertFalse(front.ownCar(box(0.05f, 0.3f, 0.95f, 1), Kind.PERSON));
        assertFalse("a car right before the bumper", front.ownCar(box(0.05f, 0.1f, 0.95f, 1), Kind.CAR));
        assertFalse(front.ownCar(box(0.3f, 0.3f, 0.7f, 1), Kind.CAR));
        // -22 degrees is the top of the side strips, 36 the bottom.
        assertTrue("the left mirror folded in", left.ownCar(box(0.67f, 0.25f, 1, 1), Kind.CAR));
        assertFalse("a motorcycle can stand there", left.ownCar(box(0.67f, 0.25f, 1, 1), Kind.VEHICLE_OR_CYCLE));
        assertFalse("a real car is higher", left.ownCar(box(0.67f, 0.1f, 1, 1), Kind.CAR));
        assertTrue("the corner of the front is nobody", left.ownCar(box(0.8f, 0.38f, 1, 1), Kind.PERSON));
        assertFalse("somebody beside it is", left.ownCar(box(0.8f, 0.2f, 1, 1), Kind.PERSON));
    }

    /** Red lamps and the mirror look like somebody to the detector. */
    @Test
    public void theOwnLampIsNobody() {
        WideView rear = WideView.of(Place.REAR);
        assertTrue(rear.ownCar(box(0, 0.31f, 0.13f, 0.99f), Kind.PERSON));
        assertFalse(rear.ownCar(box(0, 0.31f, 0.13f, 0.99f), Kind.MOTORCYCLE));
        assertFalse("somebody taller", rear.ownCar(box(0, 0.2f, 0.13f, 0.99f), Kind.PERSON));
        assertFalse("not in the corner", rear.ownCar(box(0.05f, 0.31f, 0.15f, 0.99f), Kind.PERSON));
        assertFalse("further away", rear.ownCar(box(0, 0.31f, 0.13f, 0.9f), Kind.PERSON));
        assertFalse("at the other edge", rear.ownCar(box(0.87f, 0.31f, 1, 0.99f), Kind.PERSON));
        assertFalse(WideView.of(Place.FRONT).ownCar(box(0, 0.45f, 0.13f, 0.99f), Kind.PERSON));
        WideView left = WideView.of(Place.LEFT);
        assertTrue(left.ownCar(box(0.88f, 0.33f, 1, 1), Kind.PERSON));
        assertFalse(left.ownCar(box(0.88f, 0.33f, 1, 1), Kind.MOTORCYCLE));
        assertFalse(left.ownCar(box(0.84f, 0.09f, 0.99f, 0.95f), Kind.PERSON));
        assertFalse("in the other corner there is no car", left.ownCar(box(0, 0.33f, 0.12f, 1), Kind.PERSON));
    }

    /** From 22 degrees above the horizon to 34 below before the car, to 36 beside it, and from 16 to 42 behind it. */
    @Test
    public void onlyNearThingsAreInTheWay() {
        WideView front = WideView.of(Place.FRONT);
        WideView rear = WideView.of(Place.REAR);
        assertTrue("2 m before the bumper", front.inTheWay(box(0.45f, 0.5f, 0.55f, (22 + 19) / 56f)));
        assertFalse("5 m", front.inTheWay(box(0.45f, 0.5f, 0.55f, (22 + 8) / 56f)));
        assertFalse("beside the way", front.inTheWay(box(0.05f, 0.5f, 0.15f, (22 + 19) / 56f)));
        assertTrue("behind the middle of the car", rear.inTheWay(box(0.45f, 0.4f, 0.55f, (16 + 30) / 58f)));
        assertFalse(rear.inTheWay(box(0.45f, 0.4f, 0.55f, (16 + 15) / 58f)));
        for (Place p : new Place[]{Place.LEFT, Place.RIGHT}) {
            WideView w = WideView.of(p);
            assertTrue("before a door", w.inTheWay(box(0.45f, 0.4f, 0.55f, (22 + 34) / 58f)));
            assertFalse("along the road", w.inTheWay(box(0.45f, 0.4f, 0.55f, (22 + 20) / 58f)));
        }
    }

    @Test
    public void eachSourceGetsItsOwnLens() {
        SourceConfig c = SourceConfig.recorder(Place.LEFT);
        assertTrue(WideView.of(c).measured);
        c.laid = true;
        assertNull("nobody knows its lens", WideView.of(c));
        c.lens = LensShape.NORMAL.toString();
        assertNull("nothing to make straight", WideView.of(c));
        for (LensShape l : new LensShape[]{LensShape.WIDE, LensShape.FISHEYE}) {
            c.lens = l.toString();
            assertFalse(WideView.of(c).measured);
        }
        SourceConfig camera = new SourceConfig("cam:0");
        camera.place = Place.FRONT;
        assertNull("as before", WideView.of(camera));
        camera.lens = LensShape.WIDE.toString();
        assertFalse(WideView.of(camera).measured);
    }

    /** The ready fisheye must come near the lens that was measured, else it would be no help for others of that kind. */
    @Test
    public void theReadyFisheyeIsNearTheMeasuredOne() {
        for (Place p : VIEWS) {
            Detection a = box(0.3f, 0.45f, 0.4f, 0.65f);
            Detection b = box(0.3f, 0.45f, 0.4f, 0.65f);
            WideView.of(p).toPicture(a);
            WideView.of(LensShape.FISHEYE, p, 16 / 9f).toPicture(b);
            assertEquals(a.left, b.left, 0.05f);
            assertEquals(a.right, b.right, 0.05f);
            assertEquals(a.top, b.top, 0.08f);
            assertEquals(a.bottom, b.bottom, 0.08f);
        }
    }

    /** An upright pole beside the road is bent in the picture; in the strip it stands upright for each ready lens. */
    @Test
    public void uprightThingsStandUpright() {
        for (LensShape l : new LensShape[]{LensShape.WIDE, LensShape.FISHEYE, LensShape.WIDE.with(75, 20)}) {
            for (Place p : VIEWS) {
                WideView w = WideView.of(l, p, 0);
                byte[] picture = new byte[WideView.FROM_W * WideView.FROM_H * 3];
                Detection thin = box(0.25f, 0.4f, 0.26f, 0.42f);
                Detection low = box(0.25f, 0.68f, 0.26f, 0.7f);
                w.toPicture(thin);
                w.toPicture(low);
                float above = (thin.left + thin.right) / 2;
                float below = (low.left + low.right) / 2;
                assertTrue(l + " " + p + " " + above + " " + below, below > above + 0.005f);
                assertTrue(thin.left > 0 && low.bottom < 1);
            }
        }
    }

    @Test
    public void aLensIsKeptAsAFewWords() {
        for (LensShape l : new LensShape[]{LensShape.NORMAL, LensShape.WIDE, LensShape.FISHEYE, LensShape.FISHEYE.with(95, 30),
                LensShape.WIDE.with(70, 0)}) {
            assertEquals(l, LensShape.read(l.toString()));
        }
        for (String bad : new String[]{null, "", "round", "wide,x,y", "fisheye,1"}) {
            assertTrue(bad, LensShape.read(bad).half() <= 100);
        }
        assertEquals(LensShape.NORMAL, LensShape.read("something else"));
        assertEquals("not wider than any lens", 115, LensShape.FISHEYE.with(400, 0).half());
        assertEquals(24, LensShape.FISHEYE.down(Place.FRONT));
        assertEquals(30, LensShape.FISHEYE.with(95, 30).down(Place.LEFT));
    }
}
