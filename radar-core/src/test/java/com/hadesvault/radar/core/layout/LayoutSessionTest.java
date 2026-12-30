/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

import static com.hadesvault.radar.core.layout.DrawnVideo.cell;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.LensShape;
import com.hadesvault.radar.core.layout.DrawnVideo.Way;
import com.hadesvault.radar.core.layout.LayoutSession.State;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LayoutSessionTest {
    private static final int W = 960, H = 540;
    private static final ViewPart ALL = ViewPart.WHOLE;
    private long now = 100_000;

    /** Pictures come 25 times a second; only those that are wanted are drawn. */
    private LayoutSession run(DrawnVideo v, boolean forward) {
        LayoutSession s = new LayoutSession();
        long first = 0;
        for (int i = 0; i < 5000 && s.state() == State.LOOKING; i++, now += 40) {
            if (!s.wants(now)) continue;
            if (now - first >= LayoutSession.APART_MS) first = now;
            s.picture(v.draw((int) (first / 40), (int) (now - first) / 12), now, forward);
        }
        return s;
    }

    private static List<Place> guesses(LayoutChoice c) {
        List<Place> out = new ArrayList<>();
        for (LayoutChoice.View v : c.views) out.add(v.guess());
        return out;
    }

    private static LayoutChoice says(LayoutChoice c, Place... places) {
        for (int i = 0; i < places.length; i++) if (places[i] != null) c.place(c.views.get(i), places[i]);
        return c;
    }

    /** The user says yes to each guess. */
    private static LayoutChoice yes(LayoutChoice c) {
        assertFalse("a guess alone counts for nothing", c.usable());
        assertEquals(0, c.confirmed("", W, H).size());
        for (LayoutChoice.View v : c.views) if (v.guess() != null) c.place(v, v.guess());
        return c;
    }

    private static List<Place> places(LayoutChoice c) {
        List<Place> out = new ArrayList<>();
        for (LayoutChoice.View v : c.views) out.add(v.place());
        return out;
    }

    @Test
    public void withoutMovementNoSideIsGuessed() {
        LayoutSession s = run(new DrawnVideo(W, H, cell(0, 0, 6, 6, Way.OUT, 1), cell(6, 0, 12, 6, Way.OUT, 2),
                cell(0, 6, 6, 12, Way.OUT, 3), cell(6, 6, 12, 12, Way.OUT, 4)), false);
        assertEquals(State.FOUND, s.state());
        assertEquals(LayoutSession.LEAST, s.pictures());
        assertEquals(Arrays.asList(null, null, null, null), guesses(s.proposal()));
    }

    /** What passes a left camera goes from the front of the car, at its right edge, to the left. */
    @Test
    public void theMovementFindsAnotherOrder() {
        LayoutSession s = run(new DrawnVideo(W, H, cell(0, 0, 6, 6, Way.RIGHT, 1), cell(6, 0, 12, 6, Way.OUT, 2),
                cell(0, 6, 6, 12, Way.IN, 3), cell(6, 6, 12, 12, Way.LEFT, 4)), true);
        LayoutChoice c = yes(s.proposal());
        assertEquals(Arrays.asList(Place.RIGHT, Place.FRONT, Place.REAR, Place.LEFT), places(c));
        assertTrue(c.views.get(2).mirror());
        assertFalse(c.views.get(1).mirror());
        assertTrue(c.notWatched().isEmpty());
    }

    @Test
    public void oneViewBehindTheCarIsNotCalledFront() {
        assertEquals("standing", Collections.singletonList(null),
                guesses(run(new DrawnVideo(W, H, cell(0, 0, 12, 12, Way.OUT, 1)), false).proposal()));
        LayoutChoice c = yes(run(new DrawnVideo(W, H, cell(0, 0, 12, 12, Way.IN, 1)), true).proposal());
        assertEquals(Collections.singletonList(Place.REAR), places(c));
        assertEquals(Arrays.asList(Place.FRONT, Place.LEFT, Place.RIGHT), c.notWatched());
    }

    @Test
    public void aSideWithoutACameraIsNeverInvented() {
        LayoutChoice c = says(run(new DrawnVideo(W, H, cell(0, 0, 6, 6, Way.OUT, 1), cell(6, 0, 12, 6, Way.OUT, 2),
                cell(0, 6, 6, 12, Way.OUT, 3).black(), cell(6, 6, 12, 12, Way.OUT, 4)), false).proposal(),
                Place.FRONT, Place.REAR, Place.RIGHT);
        assertEquals(Arrays.asList(Place.FRONT, Place.REAR, Place.RIGHT), places(c));
        assertEquals(Collections.singletonList(Place.LEFT), c.notWatched());
        assertEquals(3, c.confirmed("", W, H).size());
        // One that the user does not know.
        LayoutChoice row = says(new LayoutChoice(Layout.grid(3, 1), null), Place.FRONT, Place.REAR, null);
        assertEquals(Arrays.asList(Place.FRONT, Place.REAR, null), places(row));
        assertEquals(Arrays.asList(Place.LEFT, Place.RIGHT), row.notWatched());
    }

    @Test
    public void whenItIsNotSureItAsks() {
        LayoutSession s = run(new DrawnVideo(W, H, cell(0, 0, 6, 12, Way.STILL, 1), cell(6, 0, 12, 12, Way.STILL, 2)), false);
        assertEquals(State.ASK, s.state());
        assertEquals(LayoutSession.MOST, s.pictures());
        assertEquals("the best guess comes first", 2, s.proposal().views.size());
        assertEquals(1, s.divided(1, 1).views.size());
        assertEquals(ALL, s.divided(1, 1).views.get(0).part);
    }

    @Test
    public void inTheDarkItSaysSo() {
        DrawnVideo v = new DrawnVideo(W, H, cell(0, 0, 12, 12, Way.OUT, 1));
        v.dark = true;
        LayoutSession s = run(v, true);
        assertEquals(State.DARK, s.state());
        assertNull(s.proposal());
        assertNotNull("the user can still say it", s.divided(2, 2));
    }

    @Test
    public void aVerySmallPictureIsNotGuessed() {
        LayoutSession s = run(new DrawnVideo(160, 120, cell(0, 0, 12, 12, Way.OUT, 1)), true);
        assertEquals(State.ASK, s.state());
        assertNull(s.proposal());
        assertEquals(2, s.divided(2, 1).views.size());
    }

    @Test
    public void theUserHasTheLastWord() {
        LayoutChoice c = says(new LayoutChoice(Layout.grid(2, 2), null), Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT);
        c.place(c.views.get(0), Place.REAR);
        assertEquals("they change places", Arrays.asList(Place.REAR, Place.FRONT, Place.LEFT, Place.RIGHT), places(c));
        assertTrue(c.views.get(0).mirror());
        assertFalse(c.views.get(1).mirror());
        c.mirror(c.views.get(0), false);
        c.place(c.views.get(3), null);
        c.lens(c.views.get(2), LensShape.FISHEYE);
        assertEquals(Collections.singletonList(Place.RIGHT), c.notWatched());

        List<SourceConfig> all = c.confirmed("dvr/@_f", 1920, 1080);
        assertEquals(3, all.size());
        SourceConfig rear = all.get(0);
        assertEquals("rec:rear", rear.id);
        assertFalse(rear.mirror);
        assertEquals(0, rear.partLeft);
        assertEquals(500, rear.partRight);
        assertEquals(500, rear.partBottom);
        assertEquals(178, rear.shape);
        assertTrue(rear.checked);
        assertFalse("nobody has measured it", rear.measured());
        assertEquals(LensShape.FISHEYE, LensShape.read(all.get(2).lens));

        Map<String, Object> m = new HashMap<>();
        for (SourceConfig s : all) {
            s.write(m, "s_");
            assertTrue(s.same(SourceConfig.read(m, "s_")));
            assertTrue(s.same(s.copy()));
        }
        assertEquals(Collections.singletonList(Place.RIGHT), LayoutChoice.notWatched(all));
    }

    @Test
    public void oneViewSaysNothingAboutTheOthers() {
        LayoutChoice c = run(new DrawnVideo(W, H, cell(0, 0, 6, 6, Way.LEFT, 1), cell(6, 0, 12, 6, Way.STILL, 2),
                cell(0, 6, 6, 12, Way.STILL, 3), cell(6, 6, 12, 12, Way.STILL, 4)), true).proposal();
        assertEquals(Arrays.asList(Place.LEFT, null, null, null), guesses(c));
    }

    /** Settings from before keep their four views, whatever was written there. */
    @Test
    public void theFirstPlayerStaysAsItWas() {
        Map<String, Object> m = new HashMap<>();
        SourceConfig.recorder(Place.RIGHT).write(m, "");
        for (String later : new String[]{"laid", "series", "lens", "shape"}) m.remove(later);
        m.put("left", 0);
        m.put("top", 0);
        m.put("mirror", true);
        SourceConfig c = SourceConfig.read(m, "");
        assertTrue(c.same(SourceConfig.recorder(Place.RIGHT)));
        assertTrue(c.measured());
        assertEquals(500, c.partLeft);
        assertEquals(500, c.partTop);
        assertFalse(c.mirror);
        assertTrue(SourceConfig.recorder(Place.REAR).mirror);
    }

    /** The recorder has a video for each camera, and Radar has gone on with another one meanwhile. */
    @Test
    public void aChoiceBelongsToTheVideoThatWasSeen() {
        LayoutSession s = new LayoutSession();
        s.video("dvr/cam/@_f");
        DrawnVideo v = new DrawnVideo(W, H, cell(0, 0, 12, 12, Way.OUT, 1));
        for (int i = 0; i < LayoutSession.LEAST; i++, now += LayoutSession.APART_MS) s.picture(v.draw(i, 0), now, false);
        assertEquals(State.FOUND, s.state());
        LayoutChoice c = says(s.proposal(), Place.FRONT);
        s.video("dvr/cam/@_b");
        assertEquals(State.LOOKING, s.state());
        assertEquals("nothing of the other camera counts", 0, s.pictures());
        assertNull(s.proposal());
        assertEquals("dvr/cam/@_f", c.confirmed().get(0).series);
        assertEquals("dvr/cam/@_b", s.divided(1, 1).series());
    }
}
