/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class ReaderTurnTest {
    private static final long LONG = 60_000;
    private final ReaderTurn turn = new ReaderTurn();

    /** One reader for each video of the recorder: they never waited for each other. */
    @Test(timeout = 5000)
    public void theReadersOfRadarDoNotWait() {
        turn.enter(false, LONG);
        turn.enter(false, LONG);
        turn.leave(false);
        turn.leave(false);
        turn.enter(true, LONG);
        turn.leave(true);
    }

    @Test(timeout = 5000)
    public void theOtherComesAfterTheLastHasLeft() throws InterruptedException {
        for (boolean setUp : new boolean[]{true, false}) {
            turn.enter(!setUp, LONG);
            CountDownLatch in = new CountDownLatch(1);
            Thread t = new Thread(() -> {
                turn.enter(setUp, LONG);
                in.countDown();
                turn.leave(setUp);
            });
            t.start();
            assertFalse(in.await(100, TimeUnit.MILLISECONDS));
            turn.leave(!setUp);
            assertTrue(in.await(4, TimeUnit.SECONDS));
            t.join();
        }
    }

    @Test(timeout = 5000)
    public void nobodyWaitsForEverForOneThatHangs() {
        turn.enter(false, LONG);
        long start = System.nanoTime();
        turn.enter(true, 50);
        long ms = (System.nanoTime() - start) / 1_000_000;
        assertTrue(ms + " ms", ms >= 45);
        turn.leave(true);
    }

    /** Both change places again and again, as fast as they can. */
    @Test(timeout = 20_000)
    public void neverBothAtOnce() throws InterruptedException {
        AtomicInteger radar = new AtomicInteger();
        AtomicInteger setUp = new AtomicInteger();
        AtomicInteger wrong = new AtomicInteger();
        Thread[] all = new Thread[4];
        for (int i = 0; i < all.length; i++) {
            boolean alone = i % 2 == 0;
            all[i] = new Thread(() -> {
                for (int k = 0; k < 500; k++) {
                    turn.enter(alone, LONG);
                    (alone ? setUp : radar).incrementAndGet();
                    if (setUp.get() > (alone ? 1 : 0) || alone && radar.get() > 0) wrong.incrementAndGet();
                    Thread.yield();
                    (alone ? setUp : radar).decrementAndGet();
                    turn.leave(alone);
                }
            });
        }
        for (Thread t : all) t.start();
        for (Thread t : all) t.join();
        assertEquals(0, wrong.get());
    }
}
