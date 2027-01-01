/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class DrawLoopTest {
    private static final long LONG = 5000;

    private static final class Fake implements DrawLoop.Target {
        final Semaphore drawn = new Semaphore(0);
        final AtomicInteger released = new AtomicInteger();
        final AtomicInteger failed = new AtomicInteger();
        final CountDownLatch entered = new CountDownLatch(1);
        volatile CountDownLatch hold;
        volatile boolean good = true;
        volatile long pause;
        volatile boolean usedAfterRelease;

        @Override
        public boolean draw() {
            entered.countDown();
            usedAfterRelease |= released.get() != 0;
            CountDownLatch h = hold;
            try {
                if (h != null) h.await();
            } catch (InterruptedException e) {
                return false;
            }
            drawn.release();
            return good;
        }

        @Override
        public long pauseMs() {
            return pause;
        }

        @Override
        public void release() {
            released.incrementAndGet();
        }

        @Override
        public void failed() {
            failed.incrementAndGet();
        }

        boolean waitDrawn(int times) throws InterruptedException {
            return drawn.tryAcquire(times, LONG, TimeUnit.MILLISECONDS);
        }
    }

    private final AtomicInteger ends = new AtomicInteger();
    private final AtomicLong skipped = new AtomicLong();
    private final DrawLoop loop = new DrawLoop(1, () -> System.nanoTime() / 1_000_000 + skipped.get(),
            ends::incrementAndGet);

    private void run() {
        Thread t = new Thread(loop);
        t.setDaemon(true);
        t.start();
    }

    @After
    public void end() {
        loop.shut();
    }

    @Test
    public void drawsOnceForEachChange() throws Exception {
        Fake a = new Fake();
        assertTrue(loop.put(a));
        run();
        assertTrue(a.waitDrawn(1));
        loop.dirty();
        assertTrue(a.waitDrawn(1));
        assertFalse(a.drawn.tryAcquire(50, TimeUnit.MILLISECONDS));
    }

    @Test
    public void newTargetReleasesTheOldOne() throws Exception {
        Fake a = new Fake();
        Fake b = new Fake();
        loop.put(a);
        run();
        assertTrue(a.waitDrawn(1));
        assertTrue(loop.put(b));
        assertTrue(b.waitDrawn(1));
        assertEquals(1, a.released.get());
        assertEquals(0, b.released.get());
        loop.shut();
        assertTrue(loop.awaitEnd(LONG));
        assertEquals(1, b.released.get());
        assertEquals(1, ends.get());
        assertFalse(a.usedAfterRelease);
    }

    /** Two screens of one app: the older one may give its surface back only when it is not drawn any more. */
    @Test
    public void theOlderOneWaitsOnlyForItsOwnPicture() throws Exception {
        Fake a = new Fake();
        Fake b = new Fake();
        a.hold = new CountDownLatch(1);
        loop.put(a);
        run();
        assertTrue(a.entered.await(LONG, TimeUnit.MILLISECONDS));
        assertTrue(loop.put(b));
        assertFalse("still in the middle of a picture", loop.awaitGone(t -> t == a, 30));
        a.hold.countDown();
        assertTrue(loop.awaitGone(t -> t == a, LONG));
        assertTrue(b.waitDrawn(1));
        loop.dirty();
        assertTrue("the newer one goes on", b.waitDrawn(1));
        assertFalse(loop.awaitGone(t -> t == b, 30));
        loop.shut();
        assertTrue(loop.awaitGone(t -> t == b, LONG));
    }

    @Test
    public void targetThatWasNeverDrawnIsReleased() {
        Fake a = new Fake();
        Fake b = new Fake();
        loop.put(a);
        loop.put(b);
        assertEquals(1, a.released.get());
        loop.shut();
        run();
        assertTrue(loop.awaitEnd(LONG));
        assertEquals(1, b.released.get());
        assertEquals(0, b.drawn.availablePermits());
    }

    @Test
    public void deadSurfaceEndsTheLoop() {
        Fake a = new Fake();
        a.good = false;
        loop.put(a);
        run();
        assertTrue(loop.awaitEnd(LONG));
        assertEquals(1, a.failed.get());
        assertEquals(1, a.released.get());
        assertFalse(loop.put(new Fake()));
    }

    @Test
    public void hangingSurfaceBlocksOnlyItsOwnThread() throws Exception {
        Fake a = new Fake();
        a.hold = new CountDownLatch(1);
        loop.put(a);
        run();
        assertTrue(a.entered.await(LONG, TimeUnit.MILLISECONDS));
        skipped.set(2000);
        Fake b = new Fake();
        assertFalse(loop.put(b));
        assertEquals(0, b.released.get()); // The caller still owns it.
        loop.shut();
        assertFalse(loop.awaitEnd(30));
        assertEquals(0, a.released.get()); // Never while it is drawn.
        a.hold.countDown();
        assertTrue(loop.awaitEnd(LONG));
        assertEquals(1, a.released.get());
    }

    /** A target whose pictures take long says itself how often it can be drawn. */
    @Test
    public void aTargetCanAskForAPause() throws Exception {
        AtomicLong clock = new AtomicLong(1000);
        DrawLoop loop = new DrawLoop(40, clock::get, () -> { });
        Fake a = new Fake();
        a.pause = 120;
        loop.put(a);
        Thread t = new Thread(loop);
        t.setDaemon(true);
        t.start();
        assertTrue(a.waitDrawn(1));
        clock.set(1050);
        loop.dirty();
        assertFalse(a.drawn.tryAcquire(40, TimeUnit.MILLISECONDS));
        clock.set(1120);
        loop.dirty();
        assertTrue(a.waitDrawn(1));
        loop.shut();
    }

    @Test
    public void ratesAreLimited() throws Exception {
        AtomicLong clock = new AtomicLong(1000);
        DrawLoop slow = new DrawLoop(100, clock::get, () -> { });
        Fake a = new Fake();
        slow.put(a);
        Thread t = new Thread(slow);
        t.setDaemon(true);
        t.start();
        assertTrue(a.waitDrawn(1));
        slow.dirty();
        assertFalse(a.drawn.tryAcquire(40, TimeUnit.MILLISECONDS));
        clock.set(1100);
        slow.dirty();
        assertTrue(a.waitDrawn(1));
        slow.shut();
    }

    /** A slow player draws seldom, but an alert is shown with the next interval. */
    @Test
    public void anAlertDoesNotWaitForThePause() throws Exception {
        AtomicLong clock = new AtomicLong(1000);
        DrawLoop loop = new DrawLoop(40, clock::get, () -> { });
        Fake a = new Fake();
        a.pause = 200;
        loop.put(a);
        Thread t = new Thread(loop);
        t.setDaemon(true);
        t.start();
        assertTrue(a.waitDrawn(1));
        clock.set(1050);
        loop.dirty();
        assertFalse(a.drawn.tryAcquire(40, TimeUnit.MILLISECONDS));
        loop.dirty(true);
        loop.dirty();
        assertTrue(a.waitDrawn(1));
        clock.set(1100);
        loop.dirty();
        assertFalse("only this one", a.drawn.tryAcquire(40, TimeUnit.MILLISECONDS));
        loop.shut();
    }
}
