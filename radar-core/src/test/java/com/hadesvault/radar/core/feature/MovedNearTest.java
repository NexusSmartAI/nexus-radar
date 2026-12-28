/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.util.Random;

/** Movement near the standing car, mostly about what must not be reported. */
public class MovedNearTest {
    private static final long STEP = 200;
    private final Look look = new Look(new MovedNear(), Place.REAR, 0);

    private interface Scene {
        Canvas at(int i);
    }

    /** @return the strongest level */
    private AlertLevel run(int pictures, Scene scene) {
        AlertLevel most = AlertLevel.NONE;
        for (int i = 0; i < pictures; i++) {
            AlertLevel l = look.picture(scene.at(i).bytes(), STEP);
            if (l.compareTo(most) > 0) most = l;
        }
        return most;
    }

    private void learn(float noise) {
        assertEquals(AlertLevel.NONE, run(20, i -> Canvas.yard(i, 0, 0).noise(noise)));
    }

    private void quiet(int pictures, Scene scene) {
        assertEquals(AlertLevel.NONE, run(pictures, scene));
    }

    @Test
    public void seesAPersonWalkingBy() {
        learn(3);
        assertEquals(AlertLevel.NOTICE, run(25, i -> Canvas.yard(100 + i, 0, 0).person(20 + i * 8, 120, 60).noise(3)));
    }

    @Test
    public void nearPersonWarnsOnceAndThenOnlyAfterAQuietTime() {
        learn(3);
        Scene near = i -> Canvas.yard(200 + i, 0, 0).person(80 + i * 6, 175, 130).noise(3);
        assertEquals(AlertLevel.WARNING, run(25, near));
        run(20, i -> Canvas.yard(300 + i, 0, 0).noise(3));
        assertEquals("a busy place does not beep again", AlertLevel.NOTICE, run(25, near));
        run(200, i -> Canvas.yard(400 + i, 0, 0).noise(3));
        assertEquals(AlertLevel.WARNING, run(25, near));
    }

    @Test
    public void stopAndGoDoesNotBeepAtEachStop() {
        learn(3);
        Scene near = i -> Canvas.yard(200 + i, 0, 0).person(80 + i * 6, 175, 130).noise(3);
        assertEquals(AlertLevel.WARNING, run(25, near));
        look.feature.reset("cam:0");
        learn(3);
        assertEquals(AlertLevel.NOTICE, run(25, near));
    }

    @Test
    public void seesAPersonAtNightInNoise() {
        quiet(20, i -> Canvas.yard(i, 0, 0).light(0.3f, 0).noise(10));
        assertEquals(AlertLevel.NOTICE,
                run(25, i -> Canvas.yard(100 + i, 0, 0).person(20 + i * 8, 140, 90).light(0.3f, 0).noise(10)));
    }

    @Test
    public void nightNoiseIsSilent() {
        quiet(300, i -> Canvas.yard(i, 0, 0).light(0.25f, 5).noise(14));
    }

    @Test
    public void noiseThatGetsStrongerIsSilent() {
        learn(2);
        quiet(150, i -> Canvas.yard(100 + i, 0, 0).noise(2 + Math.min(12, i * 0.2f)));
    }

    @Test
    public void rainIsSilentAlsoWhenItStarts() {
        learn(3);
        quiet(200, i -> Canvas.yard(100 + i, 0, 0).rain(Math.min(150, i * 5)).noise(4));
    }

    @Test
    public void heavyRainAtNightIsSilent() {
        quiet(200, i -> Canvas.yard(i, 0, 0).light(0.3f, 0).rain(250).noise(10));
    }

    @Test
    public void shakingCameraIsSilent() {
        learn(3);
        Random r = new Random(5);
        quiet(150, i -> Canvas.yard(100 + i, r.nextInt(17) - 8, r.nextInt(13) - 6).noise(3));
    }

    @Test
    public void seesAPersonAlsoWhileShaking() {
        learn(3);
        Random r = new Random(6);
        assertEquals(AlertLevel.NOTICE, run(25,
                i -> Canvas.yard(100 + i, r.nextInt(7) - 3, r.nextInt(7) - 3).person(20 + i * 8, 130, 80).noise(3)));
    }

    @Test
    public void changeOfTheWholeLightIsSilent() {
        learn(3);
        quiet(60, i -> Canvas.yard(100 + i, 0, 0).light(i % 20 < 10 ? 0.6f : 1.1f, i % 20 < 10 ? 10 : 0).noise(3));
        quiet(100, i -> Canvas.yard(300 + i, 0, 0).light(1 - i * 0.007f, 0).noise(3));
    }

    @Test
    public void lightSwitchedOnAtOnePlaceIsSilent() {
        learn(3);
        quiet(60, i -> Canvas.yard(100 + i, 0, 0).spot(200, 120, 50, 80).noise(3));
    }

    @Test
    public void movingHeadlightSpotIsSilent() {
        learn(3);
        quiet(40, i -> Canvas.yard(100 + i, 0, 0).spot(i * 8, 120, 45, 70).noise(3));
    }

    @Test
    public void dropOnTheLensIsSilent() {
        learn(3);
        quiet(60, i -> Canvas.yard(100 + i, 0, 0).spot(150, 90, 22, -60).noise(3));
    }

    @Test
    public void ownMovementIsSilent() {
        learn(3);
        quiet(60, i -> Canvas.yard(100 + i, i * 9, i * 2).noise(3));
    }

    @Test
    public void standingThingEndsTheReport() {
        learn(3);
        run(15, i -> Canvas.yard(100 + i, 0, 0).person(20 + i * 8, 130, 80).noise(3));
        run(20, i -> Canvas.yard(200 + i, 0, 0).person(140, 130, 80).noise(3));
        quiet(100, i -> Canvas.yard(300 + i, 0, 0).person(140, 130, 80).noise(3));
    }

    @Test
    public void onePictureIsNotEnough() {
        learn(3);
        quiet(20, i -> i == 4 ? Canvas.yard(100, 0, 0).person(150, 170, 120) : Canvas.yard(100 + i, 0, 0).noise(3));
    }

    @Test
    public void startsAgainAfterAPause() {
        learn(3);
        MovementFinder f = new MovementFinder();
        for (int i = 0; i < 20; i++) f.look(Canvas.yard(i, 0, 0).noise(3).bytes(), i * STEP);
        f.look(Canvas.yard(50, 40, 0).person(100, 170, 120).noise(3).bytes(), 60_000);
        assertFalse(f.moving);
        for (int i = 1; i < 40; i++) {
            f.look(Canvas.yard(50 + i, 40, 0).person(100, 170, 120).noise(3).bytes(), 60_000 + i * STEP);
            assertFalse("what is there after the pause is the new background", f.moving);
        }
        boolean seen = false;
        for (int i = 0; i < 20; i++) {
            f.look(Canvas.yard(200 + i, 40, 0).person(100 + i * 8, 170, 120).noise(3).bytes(), 68_000 + i * STEP);
            seen |= f.moving;
        }
        assertTrue(seen);
    }
}
