/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.util.ArrayDeque;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;

/**
 * A second thread for a simulation with its own clock. Only one of both ever runs: the other one waits until the simulated
 * time has come for it. So each run gives the same result, and yet a work can last while the first thread goes on.
 */
final class SideThread implements Executor {
    private final Consumer<Runnable> soon;
    private final ArrayDeque<Runnable> works = new ArrayDeque<>();
    private final Semaphore mine = new Semaphore(0);
    private final Semaphore other = new Semaphore(0);
    private final Thread thread = new Thread(this::run, "side");
    private boolean busy;
    private volatile boolean closed;
    private Throwable fault;

    /** @param soon has a work done by the simulation at the present time */
    SideThread(Consumer<Runnable> soon) {
        this.soon = soon;
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void execute(Runnable work) {
        works.add(work);
        if (busy) return;
        busy = true;
        soon.accept(this::goOn);
    }

    /** On this thread: the simulation goes on until it calls what it gets here. */
    void pause(Consumer<Runnable> until) {
        until.accept(this::goOn);
        other.release();
        mine.acquireUninterruptibly();
        if (closed) throw new IllegalStateException("closed");
    }

    private void goOn() {
        mine.release();
        other.acquireUninterruptibly();
        if (fault != null) throw new IllegalStateException(fault);
    }

    private void run() {
        while (true) {
            mine.acquireUninterruptibly();
            if (closed) return;
            try {
                while (!works.isEmpty()) works.poll().run();
            } catch (RuntimeException | Error e) {
                fault = e;
            }
            busy = false;
            other.release();
        }
    }

    void close() {
        closed = true;
        mine.release();
    }
}
