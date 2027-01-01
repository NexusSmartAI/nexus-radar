/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** A view of Android on a clock of its own: it draws with the next frame of the display, and keeps every delayed order. */
public class RedrawTest {
    private static final int FRAME_MS = 16;

    private static final class View implements Redraw.Host {
        final List<Runnable> orders = new ArrayList<>();
        final List<Long> times = new ArrayList<>();
        long now;
        boolean wanted;
        int most;

        @Override
        public void invalidate() {
            wanted = true;
        }

        @Override
        public boolean postDelayed(Runnable r, long ms) {
            orders.add(r);
            times.add(now + ms);
            most = Math.max(most, orders.size());
            return true;
        }

        @Override
        public boolean removeCallbacks(Runnable r) {
            for (int i = orders.size() - 1; i >= 0; i--) {
                if (orders.get(i) != r) continue;
                orders.remove(i);
                times.remove(i);
            }
            return true;
        }

        void due() {
            for (int i = 0; i < orders.size(); i++) {
                if (times.get(i) > now) continue;
                Runnable r = orders.remove(i);
                times.remove(i--);
                r.run();
            }
        }
    }

    private final View view = new View();
    private int drawn;
    private long lastMs, frameMs;

    /** @param took one drawing, in ms. @return drawings in a second, while something moves all the time */
    private float rate(Redraw r, long took, long stateMs) {
        long next = 0;
        while (view.now < 10_000) next = step(r, took, next, stateMs);
        int before = drawn;
        while (view.now < 30_000) next = step(r, took, next, stateMs);
        return (drawn - before) / 20f;
    }

    /** @return when the next state comes */
    private long step(Redraw r, long took, long next, long stateMs) {
        boolean state = view.now >= next;
        step(r, took, state, false, true);
        return state ? next + stateMs : next;
    }

    private void step(Redraw r, long took, boolean state, boolean alert, boolean moving) {
        view.now++;
        view.due();
        if (state) r.changed(view.now, alert);
        if (!view.wanted || view.now < frameMs) return;
        view.wanted = false;
        drawn++;
        lastMs = view.now;
        // Nothing else happens on this thread while it draws.
        view.now += took;
        frameMs = (view.now / FRAME_MS + 1) * FRAME_MS;
        r.drawn(lastMs, view.now, moving);
    }

    @Test
    public void newStatesDoNotAddDrawings() {
        float window = rate(new Redraw(view, new Pace(66), 3), 15, 200);
        assertTrue("the floating window: " + window, window > 11 && window <= 15.2f);
        assertEquals("one order at a time", 1, view.most);
    }

    @Test
    public void aSlowPlayerDrawsLessThoughStatesComeOften() {
        float page = rate(new Redraw(view, new Pace(), 3), 25, 60);
        assertTrue("a third of the time: " + page, page > 10 && page <= 13.4f);
        assertEquals(1, view.most);
    }

    @Test
    public void nothingIsDrawnWhenNothingChanges() {
        Redraw r = new Redraw(view, new Pace(), 3);
        for (int i = 0; i < 1000; i++) step(r, 5, i == 0, false, false);
        assertEquals(1, drawn);
        assertEquals(0, view.orders.size());
        for (int i = 0; i < 1000; i++) step(r, 5, i == 500, false, false);
        assertEquals("one state, one drawing", 2, drawn);
    }

    @Test
    public void anAlertIsDrawnWithTheNextFrame() {
        Redraw r = new Redraw(view, new Pace(), 3);
        for (int i = 0; i < 5000; i++) step(r, 70, i % 60 == 0, false, true);
        int before = drawn;
        while (drawn == before) step(r, 70, false, false, true);
        before = drawn;
        for (int i = 0; i < 40; i++) step(r, 70, i == 20, false, true);
        assertEquals("another state waits", before, drawn);
        step(r, 70, true, true, true);
        for (int i = 0; i < FRAME_MS; i++) step(r, 70, false, false, true);
        assertEquals(before + 1, drawn);
        assertTrue(view.orders.size() <= 1);
    }
}
