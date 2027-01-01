/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.around.AroundThing;
import com.hadesvault.radar.core.around.Lane;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

/** The colours of an alert come and go softly, but are seen at once. */
public class LightTest {
    private final Stage stage = new Stage(720, 488, 18, true, Stage.Scale.DRIVE);
    private final Placed things = new Placed();
    private final Light light = things.light;

    private static CarState state(AlertLevel level) {
        Metres m = new Metres();
        AroundThing t = m.add(Kind.PERSON, 0, 5, Lane.OWN);
        if (level != AlertLevel.NONE) m.mark(Place.FRONT, t, 1, level);
        return m.state();
    }

    private void at(AlertLevel level, long now) {
        things.update(state(level), stage, now);
    }

    @Test
    public void anAlertIsSeenInTheFirstDrawingAndNeverBlinks() {
        at(AlertLevel.NONE, 0);
        assertEquals(0, light.any(), 0);
        at(AlertLevel.WARNING, 1000);
        assertTrue("" + light.careful, light.careful >= 0.4f && light.sides[Place.FRONT.ordinal()] && light.about(things.all[0]));
        float before = light.careful;
        for (long now = 1040; now < 1400; now += 40) {
            at(AlertLevel.WARNING, now);
            assertTrue(light.careful >= before);
            before = light.careful;
        }
        assertEquals(1, before, 0);
        assertFalse("then it stands still", light.moving);
        at(AlertLevel.WARNING, 9000);
        assertEquals(1, light.careful, 0);
    }

    @Test
    public void dangerIsNeverPalerThanTheWarningBefore() {
        at(AlertLevel.WARNING, 0);
        at(AlertLevel.WARNING, 1000);
        for (long now = 2000; now < 2500; now += 30) {
            at(AlertLevel.DANGER, now);
            assertTrue("one of both is strong at each moment", light.any() >= 0.99f);
        }
        assertEquals(1, light.danger, 0);
        assertEquals(0, light.careful, 0);
    }

    @Test
    public void itGoesSoftly() {
        at(AlertLevel.DANGER, 0);
        at(AlertLevel.NONE, 1000);
        float before = light.danger;
        assertTrue(before > 0.99f && light.ended && light.moving);
        for (long now = 1050; now <= 1500; now += 50) {
            at(AlertLevel.NONE, now);
            assertTrue(light.danger <= before);
            before = light.danger;
        }
        assertEquals(0, before, 0);
        assertFalse(light.moving);
    }

    /** The blue light too: a look that was late is a slow step down, no flash. */
    @Test
    public void theBlueLightFadesInBothWays() {
        Ring r = new Ring();
        Metres m = new Metres();
        m.answeredMs = 1000;
        r.update(m.state(), 1100);
        int rear = Place.REAR.ordinal();
        float before = r.shares[rear];
        assertEquals(1, before, 0);
        for (long now = 2100; now < 2500; now += 50) {
            r.update(m.state(), now);
            assertTrue(r.shares[rear] <= before && before - r.shares[rear] < 0.2f);
            before = r.shares[rear];
        }
        assertEquals(0.75f, before, 0);
    }
}
