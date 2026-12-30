/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import static com.hadesvault.radar.core.feature.LensCheck.Finding;
import static org.junit.Assert.assertEquals;

import com.hadesvault.radar.core.StallWatch;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

import org.junit.Test;

/** Lens, frozen picture and lost camera. */
public class CameraFeaturesTest {
    private final LensCheck check = new LensCheck();
    private final Look lens = new Look(new Lens(), Place.REAR, 0);
    private final Look tick = new Look(PictureLost.both().get(1), Place.REAR, 0);

    private Finding of(Canvas c) {
        return check.look(c.bytes(), 0.4f);
    }

    /** Heavily blurred yard. */
    private static Canvas blurred() {
        Canvas c = new Canvas(1);
        for (int i = 0; i < c.v.length; i++) c.v[i] = 110 + 45 * (float) Math.sin(i % Canvas.W * 0.03);
        return c;
    }

    @Test
    public void usualPicturesShowNothing() {
        assertEquals(Finding.NOTHING_FOUND, of(Canvas.yard(1, 0, 0).noise(3)));
        assertEquals("night with some light", Finding.NOTHING_FOUND, of(Canvas.yard(1, 0, 0).light(0.35f, 0).noise(10)));
        assertEquals("rain", Finding.NOTHING_FOUND, of(Canvas.yard(1, 0, 0).rain(200).noise(5)));
        assertEquals("white sky", Finding.NOTHING_FOUND, of(Canvas.yard(1, 0, 0).box(0, 0, Canvas.W, 70, 255).noise(3)));
    }

    @Test
    public void findsWhatIsWrong() {
        assertEquals(Finding.DARK, of(new Canvas(1).flat(4).noise(5)));
        assertEquals(Finding.COVERED, of(new Canvas(1).flat(70).noise(3)));
        assertEquals(Finding.DAZZLED, of(Canvas.yard(1, 0, 0).spot(160, 130, 90, 300)));
        assertEquals(Finding.BLURRED, of(blurred().noise(0.8f)));
        assertEquals("noise hides the edges; do not guess", Finding.NOTHING_FOUND, of(blurred().noise(8)));
    }

    private AlertLevel lens(Canvas c, int seconds) {
        for (int i = 0; i < seconds * 5; i++) lens.picture(c.bytes(), 200);
        return lens.level;
    }

    @Test
    public void lensNeedsTimeAndIsOnlyANotice() {
        Canvas dark = new Canvas(1).flat(4);
        Canvas good = Canvas.yard(1, 0, 0).noise(3);
        assertEquals("a short shadow", AlertLevel.NONE, lens(dark, 3));
        assertEquals(AlertLevel.NONE, lens(good, 5));
        assertEquals(AlertLevel.NOTICE, lens(dark, 8));
        assertEquals("does not flicker", AlertLevel.NOTICE, lens(good, 1));
        assertEquals(AlertLevel.NONE, lens(good, 3));
        assertEquals(AlertLevel.NONE, lens(blurred(), 15));
        assertEquals(AlertLevel.NOTICE, lens(blurred(), 10));
    }

    private AlertLevel frozen(float kmh, float noise, int seconds) {
        Look l = new Look(PictureLost.both().get(0), Place.REAR, kmh);
        for (int i = 0; i < seconds * 5; i++) l.picture(Canvas.yard(i, 0, 0).noise(noise).bytes(), 200);
        return l.level;
    }

    @Test
    public void frozenPicture() {
        assertEquals(AlertLevel.NONE, frozen(0, 0, 8));
        assertEquals(AlertLevel.NOTICE, frozen(0, 0, 12));
        assertEquals("unknown speed", AlertLevel.NOTICE, frozen(Float.NaN, 0, 12));
        assertEquals(AlertLevel.WARNING, frozen(50, 0, 4));
        assertEquals("a standing car with a little noise", AlertLevel.NONE, frozen(0, 0.4f, 60));
        assertEquals("while driving little noise is no movement", AlertLevel.WARNING, frozen(50, 0.4f, 4));
        assertEquals(AlertLevel.NONE, frozen(50, 6, 60));
        assertEquals("slowly moving", AlertLevel.NOTICE, frozen(5, 0, 3));
        assertEquals(AlertLevel.NONE, frozen(5, 0.4f, 60));
    }

    @Test
    public void frozenPictureIsFoundSoonerWhileReversing() {
        Look l = new Look(PictureLost.both().get(0), Place.REAR, Float.NaN).choose(Motion.Choice.REVERSING);
        byte[] same = Canvas.yard(1, 0, 0).bytes();
        for (int i = 0; i < 7; i++) l.picture(same, 200);
        assertEquals(AlertLevel.NONE, l.level);
        for (int i = 0; i < 3; i++) l.picture(same, 200);
        assertEquals(AlertLevel.NOTICE, l.level);
    }

    @Test
    public void coveredPictureIsNotCalledFrozen() {
        Look l = new Look(PictureLost.both().get(0), Place.REAR, 50);
        for (int i = 0; i < 100; i++) assertEquals(AlertLevel.NONE, l.picture(new Canvas(1).flat(0).bytes(), 200));
    }

    @Test
    public void bothHalvesSayTheSame() {
        java.util.List<Feature> both = PictureLost.both();
        Look pictures = new Look(both.get(0), Place.REAR, 0);
        Look ticks = new Look(both.get(1), Place.REAR, 0);
        byte[] same = Canvas.yard(1, 0, 0).bytes();
        for (int i = 0; i < 60; i++) {
            pictures.picture(same, 200);
            ticks.sight.flow = pictures.sight.flow; // Both come from the engine.
            assertEquals(pictures.level, ticks.picture(null, 200));
        }
        assertEquals(AlertLevel.NOTICE, ticks.level);
        pictures.picture(Canvas.yard(1, 3, 0).bytes(), 200);
        ticks.sight.flow = pictures.sight.flow;
        assertEquals("live again", AlertLevel.NONE, ticks.picture(null, 200));
    }

    @Test
    public void lostCamera() {
        for (SourceState s : SourceState.values()) {
            tick.sight.state = s;
            boolean lost = s.needsTap() || s == SourceState.MISSING || s == SourceState.PAUSED
                    || s == SourceState.BLOCKED || s == SourceState.NOT_SHOWN
                    || s == SourceState.SCREEN_TAKEN || s == SourceState.NO_STICK || s == SourceState.NOT_RECORDING;
            assertEquals(s.name(), lost ? AlertLevel.NOTICE : AlertLevel.NONE, tick.picture(null, 250));
        }
        tick.sight.state = SourceState.RUNNING;
        assertEquals(AlertLevel.NONE, tick.picture(null, 250));
        tick.sight.flow = StallWatch.State.NO_FRAMES;
        assertEquals(AlertLevel.NOTICE, tick.picture(null, 250));
    }

    /** All sides are lost together, and that has a sign and a sound of its own, see Outage. */
    @Test
    public void aRecorderWithoutPicturesIsNotToldForEachSide() {
        tick.sight.motion = new Motion(60, Motion.Choice.NONE);
        tick.sight.blind = true;
        for (SourceState s : SourceState.values()) {
            tick.sight.state = s;
            assertEquals(s.name(), AlertLevel.NONE, tick.picture(null, 250));
        }
        tick.sight.state = SourceState.NOT_RECORDING;
        tick.sight.blind = false;
        assertEquals("another camera still sees", AlertLevel.WARNING, tick.picture(null, 250));
    }

    @Test
    public void lossWhileDrivingWarnsForAShortTime() {
        tick.sight.motion = new Motion(60, Motion.Choice.NONE);
        tick.sight.state = SourceState.LOST;
        assertEquals(AlertLevel.WARNING, tick.picture(null, 250));
        assertEquals(AlertLevel.WARNING, tick.picture(null, 5000));
        assertEquals(AlertLevel.NOTICE, tick.picture(null, 5000));
        tick.feature.reset("cam:0");
        // A short pause of the stick is no lost camera, but a recorder that has stopped is.
        SourceConfig camera = tick.sight.source;
        tick.sight.source = SourceConfig.recorder(Place.REAR);
        tick.sight.state = SourceState.RUNNING;
        tick.sight.flow = StallWatch.State.NO_FRAMES;
        assertEquals(AlertLevel.NOTICE, tick.picture(null, 250));
        assertEquals(AlertLevel.NOTICE, tick.picture(null, 1500));
        tick.sight.state = SourceState.NOT_RECORDING;
        assertEquals(AlertLevel.WARNING, tick.picture(null, 250));
        tick.feature.reset(tick.sight.source.id);
        tick.sight.source = camera;
        tick.sight.state = SourceState.NOT_SHOWN;
        assertEquals("a closed 360 window is not loud", AlertLevel.NOTICE, tick.picture(null, 250));
    }
}
