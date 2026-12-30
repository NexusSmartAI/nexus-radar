/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.feature.FeatureStatus;
import com.hadesvault.radar.core.feature.FeatureStatus.State;
import com.hadesvault.radar.core.feature.Reason;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.ui.FeatureSum.Group;
import com.hadesvault.radar.ui.FeatureSum.Range;

import org.junit.Test;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;

public class FeatureSumTest {
    @Test
    public void onlyAFeatureThatLooksNowCountsAsWorking() {
        for (Reason r : Reason.values()) {
            for (State s : State.values()) {
                boolean working = FeatureSum.group(new FeatureStatus(s, r)) == Group.WORKING;
                assertEquals(s + " " + r, s == State.WORKING && r == Reason.NONE, working);
            }
        }
        assertEquals(Group.WAITING, FeatureSum.group(new FeatureStatus(State.WORKING, Reason.WAITS_FOR_SPEED)));
        EnumSet<Place> left = EnumSet.of(Place.LEFT);
        EnumSet<Place> right = EnumSet.of(Place.RIGHT);
        assertEquals(Group.PARTLY, FeatureSum.group(new FeatureStatus(State.WORKING, Reason.NONE, right, left)));
        assertEquals(Group.WAITING,
                FeatureSum.group(new FeatureStatus(State.WORKING, Reason.WAITS_FOR_SPEED, right, left)));
        assertEquals(Group.STOPPED, FeatureSum.group(new FeatureStatus(State.STOPPED, Reason.FAILED)));
    }

    @Test
    public void onlyWhatLooksNowIsInTheListOfWhatWorks() {
        assertTrue(FeatureSum.works(new FeatureStatus(State.WORKING, Reason.NONE)));
        assertTrue("with the names of its views", FeatureSum.works(
                new FeatureStatus(State.WORKING, Reason.NONE, EnumSet.of(Place.REAR), EnumSet.of(Place.LEFT))));
        for (Reason r : new Reason[]{Reason.WAITS_FOR_SPEED, Reason.WAITS_FOR_REVERSING, Reason.WAITS_FOR_LINES, Reason.TOO_SLOW}) {
            assertFalse(r.name(), FeatureSum.works(new FeatureStatus(State.WORKING, r)));
        }
        for (State s : new State[]{State.NEEDS_SETUP, State.NOT_POSSIBLE, State.STOPPED}) {
            assertFalse(s.name(), FeatureSum.works(new FeatureStatus(s, Reason.NONE)));
        }
    }

    @Test
    public void looksForAReasonAndForAGroup() {
        List<FeatureStatus> all = Arrays.asList(new FeatureStatus(State.WORKING, Reason.NONE),
                new FeatureStatus(State.NEEDS_SETUP, Reason.NO_VIEW), new FeatureStatus(State.STOPPED, Reason.NO_SPEED));
        assertTrue(FeatureSum.any(all, Reason.NO_SPEED));
        assertFalse(FeatureSum.any(all, Reason.FAILED));
        assertTrue(FeatureSum.any(all, Group.NEEDS_SETUP));
        assertFalse(FeatureSum.any(all, Group.NOT_POSSIBLE));
    }

    @Test
    public void saysTheSpeedInTheRightWay() {
        assertEquals(Range.UP_TO, FeatureSum.range(FeatureId.CLOSE_OBJECTS));
        assertEquals(Range.STANDING, FeatureSum.range(FeatureId.DOOR_OPENING));
        assertEquals(Range.FROM, FeatureSum.range(FeatureId.BLIND_SPOT));
        assertEquals(Range.ANY, FeatureSum.range(FeatureId.PICTURE_LOST));
    }
}
