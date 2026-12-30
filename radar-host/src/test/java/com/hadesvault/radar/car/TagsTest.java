/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static com.hadesvault.radar.car.Cars.add;
import static com.hadesvault.radar.car.Cars.live;
import static com.hadesvault.radar.car.Cars.state;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;

/** A word must never cover a thing, the own car or another word. */
public class TagsTest {
    private final String[] names = new String[Kind.values().length];
    /** Only measures: a letter is half as wide as it is high. */
    private final Pen pen = (Pen) Proxy.newProxyInstance(Pen.class.getClassLoader(), new Class<?>[]{Pen.class}, (p, m, a) -> {
        assertEquals("textWidth", m.getName());
        return ((String) a[0]).length() * (float) a[1] * 0.5f;
    });

    public TagsTest() {
        Arrays.fill(names, "Motorcycle");
    }

    private static boolean apart(float l, float t, float r, float b, float l2, float t2, float r2, float b2) {
        return l >= r2 || r <= l2 || t >= b2 || b <= t2;
    }

    @Test
    public void wordsCoverNothing() {
        Things things = new Things();
        Tags tags = new Tags();
        int shown = 0;
        for (int round = 0; round < 60; round++) {
            Scene s = new Scene();
            for (int i = 0; i < 1 + round % 5; i++) {
                float x = (round * 7 + i * 23) % 80 / 100f;
                float low = 0.6f + (round * 13 + i * 31) % 40 / 100f;
                add(s, i, Kind.values()[(round + i) % 12], x, low - 0.3f, x + 0.15f, low);
            }
            CarState all = state(live(Place.FRONT, s), live(Place.REAR, s), live(Place.LEFT, s), live(Place.RIGHT, s));
            for (int[] z : new int[][]{{540, 423}, {256, 487}, {914, 514}, {240, 160}}) {
                Stage stage = new Stage(z[0], z[1], 18, true);
                things.update(all, stage, round * 1000);
                tags.place(pen, stage, all, things, names);
                if (stage.little) assertEquals("there a thing is only its symbol", 0, tags.count);
                shown += tags.count;
                for (int i = 0; i < tags.count; i++) check(stage, things, tags, i);
            }
        }
        assertTrue("not only by leaving all out: " + shown, shown > 100);
    }

    private static void check(Stage s, Things things, Tags tags, int i) {
        float l = tags.left[i];
        float t = tags.top[i];
        float r = l + tags.width[i];
        float b = t + tags.height;
        assertTrue(l >= s.left && r <= s.right && t >= s.top && b <= s.bottom);
        assertTrue(apart(l, t, r, b, -Stage.CAR_SIDE, -Stage.CAR_END, Stage.CAR_SIDE, Stage.CAR_END));
        int touched = 0;
        for (int k = 0; k < things.count; k++) {
            Things.Thing o = things.all[k];
            if (!apart(l, t, r, b, o.left(), o.top(), o.x + o.halfW, o.y + o.halfH)) touched++;
        }
        assertTrue("only its own thing, whose edge it touches", touched <= 1);
        for (int k = 0; k < i; k++) {
            assertTrue(apart(l, t, r, b, tags.left[k], tags.top[k], tags.left[k] + tags.width[k], tags.top[k] + tags.height));
        }
    }
}
