/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.LensShape;
import com.hadesvault.radar.core.layout.LayoutChoice;
import com.hadesvault.radar.core.layout.LayoutSession;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class RecorderStepsTest {
    private static final String A = "/dvr/@_f", B = "/dvr/@_b", C = "/dvr/@_x";
    private final RecorderSteps steps = new RecorderSteps();
    private long now = 5000;

    /** As the page gets it: made for the video whose pictures come now. */
    private void divided(int columns, int rows) {
        LayoutSession s = new LayoutSession();
        s.video(steps.video());
        steps.divided(s.divided(columns, rows));
    }

    private String confirmed() {
        StringBuilder b = new StringBuilder();
        for (SourceConfig c : steps.confirmed()) b.append(c.id.substring(4)).append(c.series.substring(c.series.length() - 2)).append(' ');
        return b.toString().trim();
    }

    @Test
    public void oneTapForEachView() {
        steps.video(A, now);
        assertFalse(steps.complete());
        divided(2, 2);
        List<LayoutChoice.View> v = steps.choice().views;
        for (int i = 0; i < 4; i++) {
            assertSame(v.get(i), steps.marked());
            assertFalse("a view was not asked about yet", steps.complete());
            steps.say(new Place[]{Place.LEFT, Place.RIGHT, Place.FRONT, Place.REAR}[i]);
        }
        assertTrue(steps.complete());
        assertTrue(steps.notWatched().isEmpty());
        assertNull(steps.finish());
        assertEquals("left_f right_f front_f rear_f", confirmed());
    }

    @Test
    public void aViewThatIsNotUsedLeavesItsSideUnwatched() {
        steps.video(A, now);
        divided(2, 1);
        steps.say(null);
        assertFalse(steps.complete());
        steps.say(null);
        assertFalse("nothing is left", steps.complete());
        steps.mark(steps.choice().views.get(1));
        steps.say(Place.REAR);
        assertTrue(steps.complete());
        assertEquals(Arrays.asList(Place.FRONT, Place.LEFT, Place.RIGHT), steps.notWatched());
    }

    /** The first view was called front, and now the second one is: nobody has said what the first one shows. */
    @Test
    public void aSideThatIsTakenAwayIsAskedForAgain() {
        steps.video(A, now);
        divided(2, 1);
        List<LayoutChoice.View> v = steps.choice().views;
        steps.say(Place.FRONT);
        steps.say(Place.FRONT);
        assertNull(v.get(0).place());
        assertFalse(steps.said(v.get(0)));
        assertSame(v.get(0), steps.marked());
        steps.say(Place.REAR);
        assertTrue(steps.complete());
        steps.mark(v.get(0));
        steps.say(Place.FRONT);
        assertEquals("when both have one, they change", Place.REAR, v.get(1).place());
        assertTrue(steps.complete());
    }

    @Test
    public void oneVideoForEachCamera() {
        steps.video(A, now);
        steps.videos(Arrays.asList(A, B));
        assertEquals(2, steps.count());
        assertEquals(1, steps.number());
        divided(1, 1);
        steps.say(Place.FRONT);
        assertEquals("nothing is finished yet", "", confirmed());
        assertEquals(B, steps.finish());
        steps.video(B, now);
        assertEquals(2, steps.number());
        assertNull("another picture, another question", steps.choice());
        divided(1, 1);
        assertTrue(steps.usedElsewhere(Place.FRONT));
        steps.say(Place.REAR);
        assertEquals(Arrays.asList(Place.LEFT, Place.RIGHT), steps.notWatched());
        assertNull(steps.finish());
        assertEquals("front_f rear_b", confirmed());
    }

    @Test
    public void eachSideIsThereOnlyOnceInAllVideos() {
        steps.video(A, now);
        steps.videos(Collections.singletonList(B));
        divided(1, 1);
        steps.say(Place.FRONT);
        steps.finish();
        steps.video(B, now);
        divided(1, 1);
        steps.say(Place.FRONT);
        assertEquals("the first one is asked about again", A, steps.finish());
        assertEquals("front_b", confirmed());
        steps.video(A, now);
        assertNull(steps.choice());
    }

    /** Back at a finished video its answers are still there. */
    @Test
    public void answersOfAFinishedVideoStay() {
        steps.video(A, now);
        steps.videos(Collections.singletonList(B));
        divided(1, 1);
        steps.say(Place.LEFT);
        steps.finish();
        steps.video(B, now);
        steps.video(A, now);
        assertTrue(steps.complete());
        assertEquals(Place.LEFT, steps.marked().place());
        assertEquals(B, steps.finish());
    }

    @Test
    public void aVideoCanBeLeftOut() {
        steps.video(A, now);
        steps.videos(Arrays.asList(C, B));
        divided(1, 1);
        steps.say(Place.FRONT);
        assertEquals(C, steps.finish());
        steps.video(C, now);
        assertEquals(B, steps.leaveOut(C));
        assertEquals(2, steps.count());
        steps.video(B, now);
        assertEquals(2, steps.number());
        divided(1, 1);
        steps.say(Place.REAR);
        assertNull(steps.finish());
        assertEquals("front_f rear_b", confirmed());
    }

    /** The recorder went on with another camera while the owner was asked. */
    @Test
    public void anotherPictureTakesTheOpenQuestionAway() {
        steps.video(A, now);
        divided(2, 1);
        steps.say(Place.FRONT);
        steps.video(B, now);
        assertNull(steps.choice());
        assertEquals("", confirmed());
    }

    @Test
    public void videosWithTheSameNamesAreNeverUsed() {
        steps.video(A, now);
        divided(1, 1);
        steps.say(Place.FRONT);
        steps.finish();
        steps.alike(true);
        steps.alike(false);
        assertTrue(steps.isAlike());
        assertEquals("", confirmed());
    }

    @Test
    public void waitsUntilOtherVideosWouldHaveBeenSeen() {
        steps.video("", now);
        steps.video(A, now + 60_000);
        assertFalse(steps.allSeen());
        steps.video(A, now + 60_000 + RecorderSteps.ALL_SEEN_MS - 1);
        assertFalse(steps.allSeen());
        steps.video(A, now + 60_000 + RecorderSteps.ALL_SEEN_MS);
        assertTrue(steps.allSeen());
    }

    @Test
    public void aBreakDoesNotCountAsLooking() {
        steps.video(A, now);
        steps.pause();
        steps.video(A, now + 60_000);
        assertFalse(steps.allSeen());
        steps.video(A, now + 70_000);
        steps.pause();
        assertTrue("known is known", steps.allSeen());
    }

    @Test
    public void anotherFolderBeginsAgain() {
        steps.video(A, now);
        steps.videos(Arrays.asList(A, B));
        divided(1, 1);
        steps.say(Place.FRONT);
        steps.finish();
        steps.alike(true);
        steps.clear();
        assertFalse(steps.isAlike());
        assertEquals(0, steps.count());
        assertEquals("", steps.video());
        assertNull(steps.choice());
        assertNull(steps.next());
        assertTrue(steps.confirmed().isEmpty());
        assertFalse(steps.allSeen());
    }

    /** The next video never comes: it is left out before a picture of it was seen. */
    @Test
    public void aVideoWithoutPicturesCanBeLeftOut() {
        steps.video(A, now);
        steps.videos(Arrays.asList(A, B));
        divided(1, 1);
        steps.say(Place.FRONT);
        assertEquals(B, steps.finish());
        assertNull(steps.leaveOut(B));
        assertEquals("front_f", confirmed());
        assertEquals(1, steps.count());
    }

    @Test
    public void mirrorAndLensOfTheMarkedView() {
        steps.video(A, now);
        divided(1, 2);
        steps.say(Place.REAR);
        steps.say(Place.FRONT);
        steps.mark(steps.choice().views.get(0));
        assertTrue(steps.marked().mirror());
        steps.mirror(false);
        steps.nextLens();
        assertEquals(LensShape.WIDE, steps.marked().lens());
        steps.nextLens();
        assertEquals(LensShape.FISHEYE, steps.marked().lens());
        assertEquals(LensShape.NORMAL, steps.choice().views.get(1).lens());
        steps.nextLens();
        assertEquals(LensShape.NORMAL, steps.marked().lens());
        assertFalse(steps.marked().mirror());
    }

    @Test
    public void aTapFindsItsView() {
        steps.video(A, now);
        assertNull(steps.at(10, 10));
        divided(2, 2);
        List<LayoutChoice.View> v = steps.choice().views;
        assertSame(v.get(0), steps.at(0, 0));
        assertSame(v.get(1), steps.at(500, 499));
        assertSame(v.get(3), steps.at(999, 999));
        assertNull(steps.at(1000, 1000));
    }
}
