/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class LookStoreTest {
    private static final Object A = "a", B = "b";

    /** The number stands for the buffers: only the owner may change it. */
    private static final class Set extends LookStore.Item {
        volatile int value;
        final AtomicInteger owners = new AtomicInteger();
    }

    private int made;
    private final LookStore<Set> store = new LookStore<>(() -> {
        made++;
        return new Set();
    });

    private Set put(Object view, long madeMs) {
        Set s = store.fill(view, madeMs, madeMs);
        if (s != null) store.ready(s);
        return s;
    }

    @Test
    public void oneIsMadeReadyWhileTheOtherIsWorkedOn() {
        assertNull("nothing yet", store.start());
        Set first = put(A, 100);
        assertTrue(store.waiting());
        assertSame(first, store.start());
        assertFalse(store.waiting());
        Set second = put(B, 150);
        assertNotSame(first, second);
        assertNull("the detector is in use", store.start());
        store.free();
        // The worker still reads the answer of the first one, and the detector goes on with the second.
        assertSame(second, store.start());
        assertNull("both are in use", store.fill(A, 900, 900));
        assertFalse(store.wants(A, 900, 900));
        store.over(first);
        assertSame(first, put(A, 900));
        assertEquals(2, made);
    }

    @Test
    public void aReadyPictureIsReplacedOnlyByAClearlyNewerOne() {
        Set first = put(A, 1000);
        assertNull(put(A, 1000 + LookStore.NEWER_MS - 1));
        assertFalse(store.wants(A, 1000 + LookStore.NEWER_MS - 1, 1200));
        assertTrue(store.wants(A, 1000 + LookStore.NEWER_MS, 1200));
        assertSame("in the same buffers", first, put(A, 1000 + LookStore.NEWER_MS));
        assertSame("another view is more important now", first, put(B, 1201));
        assertNull("an old one", put(B, 1100));
    }

    @Test
    public void onlyOneIsFilledAtATime() {
        Set first = store.fill(A, 100, 100);
        assertNull(store.fill(B, 500, 500));
        assertFalse(store.waiting());
        store.drop(first);
        assertFalse(store.waiting());
        assertNotNull(put(B, 500));
    }

    /** A camera of the player hangs in the middle of a picture. */
    @Test
    public void aSourceThatHangsIsNotWaitedFor() {
        Set stuck = store.fill(A, 100, 100);
        assertNull(store.fill(B, 100 + LookStore.STUCK_MS, 100 + LookStore.STUCK_MS));
        long later = 101 + LookStore.STUCK_MS;
        assertTrue(store.wants(B, later, later));
        Set next = put(B, later);
        assertNotSame(stuck, next);
        assertEquals(3, made);
        // It comes back later: nothing happens.
        store.ready(stuck);
        store.drop(stuck);
        assertSame(next, store.start());
        store.free();
        assertNull(store.start());
    }

    @Test
    public void theDetectorIsUsedOnlyOnce() {
        assertTrue(store.claim());
        assertFalse(store.claim());
        put(A, 100);
        assertFalse(store.waiting());
        assertNull(store.start());
        store.free();
        assertNotNull(store.start());
        assertFalse(store.claim());
    }

    /** Several sources, the detector and the worker at the same time: no set has two owners, and nothing stops for ever. */
    @Test
    public void manyThreadsAtOnce() throws InterruptedException {
        AtomicBoolean end = new AtomicBoolean();
        AtomicInteger looks = new AtomicInteger();
        AtomicReference<Throwable> wrong = new AtomicReference<>();
        java.util.concurrent.BlockingQueue<Set> answers = new java.util.concurrent.LinkedBlockingQueue<>();
        AtomicInteger clock = new AtomicInteger();
        Runnable source = () -> {
            Object view = Thread.currentThread();
            while (!end.get()) {
                // Pictures do not come without a break, and the detector must get its turn.
                java.util.concurrent.locks.LockSupport.parkNanos(20_000);
                long now = clock.addAndGet(20);
                Set s = store.fill(view, now, now - now % 1000);
                if (s == null) continue;
                own(s);
                store.ready(s);
            }
        };
        Runnable detector = () -> {
            while (!end.get()) {
                Set s = store.start();
                if (s == null) continue;
                own(s);
                answers.add(s);
                store.free();
                looks.incrementAndGet();
            }
        };
        Runnable worker = () -> {
            while (!end.get()) {
                Set s = answers.poll();
                if (s == null) continue;
                own(s);
                store.over(s);
            }
        };
        Thread[] all = {new Thread(source), new Thread(source), new Thread(source), new Thread(detector), new Thread(worker)};
        for (Thread t : all) {
            t.setUncaughtExceptionHandler((thread, e) -> wrong.set(e));
            t.start();
        }
        long until = System.nanoTime() + 700_000_000L;
        int before = 0;
        while (System.nanoTime() < until) {
            Thread.sleep(100);
            for (int i = 0; i < 100 && looks.get() == before; i++) Thread.sleep(50); // The computer can be busy.
            assertTrue("it goes on", looks.get() > before);
            before = looks.get();
        }
        end.set(true);
        for (Thread t : all) t.join();
        assertNull(wrong.get() + "", wrong.get());
    }

    private static void own(Set s) {
        if (s.owners.incrementAndGet() != 1) throw new IllegalStateException("two owners");
        int v = s.value;
        for (int i = 0; i < 20; i++) s.value = v + i;
        if (s.value != v + 19) throw new IllegalStateException("changed by another one");
        s.owners.decrementAndGet();
    }
}
