/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertArrayEquals;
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
    public void countsEachFeatureOnce() {
        List<FeatureStatus> all = Arrays.asList(new FeatureStatus(State.WORKING, Reason.NONE),
                new FeatureStatus(State.NOT_POSSIBLE, Reason.NO_MODEL), new FeatureStatus(State.NOT_POSSIBLE, Reason.NOT_BUILT),
                new FeatureStatus(State.NEEDS_SETUP, Reason.NO_VIEW), new FeatureStatus(State.STOPPED, Reason.NO_SPEED));
        assertArrayEquals(new int[]{1, 0, 1, 1, 2, 0}, FeatureSum.count(all));
        assertTrue(FeatureSum.any(all, Reason.NO_SPEED));
        assertFalse(FeatureSum.any(all, Reason.FAILED));
    }

    @Test
    public void saysTheSpeedInTheRightWay() {
        assertEquals(Range.UP_TO, FeatureSum.range(FeatureId.CLOSE_OBJECTS));
        assertEquals(Range.STANDING, FeatureSum.range(FeatureId.DOOR_OPENING));
        assertEquals(Range.FROM, FeatureSum.range(FeatureId.BLIND_SPOT));
        assertEquals(Range.ANY, FeatureSum.range(FeatureId.PICTURE_LOST));
    }
}
