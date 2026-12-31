/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.SourceState;

import org.junit.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/** A busy stick on which the recorder stops writing again and again, and the reader is held up too. With a simulated clock. */
public class StickPauseTest {
    /** Measured on one drive: begin and length of each pause, in tenths of a second since the first picture. */
    private static final int[][] PAUSES = {
            {17022, 13}, {19689, 25}, {19720, 156}, {19889, 20}, {22613, 13}, {22632, 31}, {22670, 38}, {22726, 39},
            {27009, 38}, {27053, 145}, {27210, 179}, {31305, 202}, {31508, 105}, {31794, 193}, {31993, 171}, {32170, 13},
            {32189, 217}, {36328, 95}, {36524, 13}, {36763, 247}, {37023, 109}, {38528, 321}, {39980, 60}, {40046, 246},
            {40298, 51}, {40361, 46}, {40565, 115}, {40686, 251}, {40949, 127}, {44225, 156}, {44386, 88}, {44556, 51},
            {44613, 227}, {45847, 412}, {46270, 110}, {47391, 575}, {47972, 12}, {47991, 201}, {48197, 125}, {48366, 13},
            {48385, 168}, {48916, 318}, {49240, 103}, {49348, 346}, {49700, 400}, {51104, 507}, {51616, 164}, {51787, 50},
            {51930, 155}, {52091, 158}, {52955, 299}, {53260, 253}, {53519, 70}, {53595, 209}, {53810, 128}, {53944, 272}
    };
    private static final long DRIVE_MS = 5_958_000, HALF_HOUR_MS = 1_800_000, VIDEO_MS = 180_000, SAMPLE_MS = 100;
    private static final int FRAME_MS = 44, KEY_EACH = 15;

    private long now = 100_000;
    private long order;
    private final PriorityQueue<long[]> times = new PriorityQueue<>((a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]));
    private final List<Runnable> jobs = new ArrayList<>();
    private final FakeStick stick = new FakeStick();
    private final HangWatch watch = new HangWatch();
    private final List<String> told = new ArrayList<>();
    /** Whether a new picture was there, for each {@link #SAMPLE_MS}. */
    private final List<Boolean> live = new ArrayList<>();
    private RecorderLoop loop;
    private long taken = -10_000;
    private long shownAt;
    private boolean hung;
    private long slowAt;
    /** The stick answers nothing until then. */
    private long busyUntil;
    private FakeVideo video;
    private int written;

    private void at(long ms, Runnable work) {
        times.add(new long[]{ms, order++, jobs.size()});
        jobs.add(work);
    }

    private void pass(long ms) {
        long to = now + Math.max(1, ms);
        while (!times.isEmpty() && times.peek()[0] <= to) {
            long[] j = times.poll();
            now = Math.max(now, j[0]);
            jobs.set((int) j[2], null).run();
        }
        now = Math.max(now, to);
    }

    private void open() {
        stick.before = () -> {
            if (now < busyUntil) pass(busyUntil - now);
        };
        loop = new RecorderLoop(new RecorderLoop.Sticks() {
            @Override
            public boolean allowed() {
                return true;
            }

            @Override
            public List<File> roots() {
                return Collections.singletonList(stick.root);
            }

            @Override
            public Shelf shelf() {
                return stick;
            }
        }, (size, sps, pps, onlyKeys) -> {
            FakeDecoder d = new FakeDecoder(1);
            d.waits = this::pass;
            return d;
        }, new RecorderLoop.Time() {
            @Override
            public long now() {
                return now;
            }

            @Override
            public long wall() {
                return now;
            }

            @Override
            public void sleep(long ms) {
                pass(ms);
            }
        }, new RecorderLoop.Listener() {
            @Override
            public void state(SourceState state) {
                told.add(state.name());
            }

            @Override
            public void cause(RecorderCause why) {
                told.add(why.name());
            }

            @Override
            public void picture(RecorderPicture picture) {
                taken = picture.takenMs();
                shownAt = now;
            }

            @Override
            public void event(String what) {
            }

            @Override
            public void fault(String tag, Throwable t) {
                throw new AssertionError(tag, t);
            }
        });
        at(now + 500, this::look);
    }

    /** As the link does it on the main thread. */
    private void look() {
        boolean waits = loop.waitsForStick();
        hung |= watch.hangs(loop.aliveMs(), now, waits);
        if (slowAt == 0 && watch.slow(now, waits)) slowAt = now;
        at(now + 500, this::look);
    }

    /** One picture, and then the next one. @param pauses in which the recorder takes and writes nothing */
    private void frame(long from, int i, long end, int[][] pauses) {
        long t = (long) i * FRAME_MS;
        boolean lost = false;
        for (int[] p : pauses) lost |= t >= p[0] * 100L && t < (p[0] + p[1]) * 100L;
        long inVideo = t % VIDEO_MS;
        if (inVideo < FRAME_MS) {
            video = null;
        }
        if (video == null && !lost) {
            video = new FakeVideo().tables();
            written = 0;
        }
        if (!lost) {
            long pts = inVideo * 90;
            boolean key = i % KEY_EACH == 0 || written == 0;
            if (key) video.settings(1920, 1080, pts);
            video.picture(key, pts, key ? 800 : 200);
            stick.write(String.format("N%07d_20260101_000000_3min.ts", t / VIDEO_MS + 1), video.bytes());
            written++;
            video.out.reset();
        }
        if (now < end) at(from + t + FRAME_MS, () -> frame(from, i + 1, end, pauses));
    }

    private void sample() {
        live.add(now - taken < RecorderLoop.MAX_AGE_MS);
        at(now + SAMPLE_MS, this::sample);
    }

    private double share(int from, int to) {
        int n = 0;
        for (int i = from; i < to; i++) if (live.get(i)) n++;
        return 100.0 * n / (to - from);
    }

    private void drive(boolean blocked) {
        open();
        long from = now;
        at(from, () -> frame(from, 0, from + DRIVE_MS, PAUSES));
        at(from, this::sample);
        if (blocked) for (int[] p : PAUSES) at(from + p[0] * 100L, () -> busyUntil = from + (p[0] + p[1]) * 100L);
        at(from + DRIVE_MS, loop::close);
        loop.run();
        assertFalse("one thread is enough", hung);
        int half = (int) (HALF_HOUR_MS / SAMPLE_MS);
        double worst = 100;
        int size = (int) (DRIVE_MS / SAMPLE_MS);
        for (int i = 0; i + half <= size; i += 100) worst = Math.min(worst, share(i, i + half));
        double all = share(0, size);
        System.out.printf("blocked %b: %.1f %% live, worst half hour %.1f %%%n", blocked, all, worst);
        assertTrue("live " + all, all >= 84);
        assertTrue("worst half hour " + worst, worst >= 59);
    }

    @Test
    public void theMeasuredPausesCostHardlyMoreThanTheyLast() {
        drive(false);
    }

    @Test
    public void alsoWhenEachCallToTheStickIsHeldUp() {
        drive(true);
    }

    /** The recorder goes on, only we get no answer. */
    private void busy(long ms) {
        open();
        long from = now;
        long begin = from + 20_000;
        long end = begin + ms;
        at(from, () -> frame(from, 0, end + 10_000, new int[0][]));
        at(begin, () -> busyUntil = end);
        long[] first = {0};
        at(end + 3000, () -> first[0] = shownAt);
        at(end + 10_000, loop::close);
        loop.run();
        assertFalse(hung);
        assertTrue("a picture soon after: " + (first[0] - end), first[0] > end);
        assertTrue("the driver knows it after " + (slowAt - begin), slowAt > begin && slowAt - begin <= 3100);
        assertFalse("nobody has thought that the player was asleep: " + told, told.contains("FAILED") || told.contains("NO_STICK"));
        assertTrue(now - shownAt < 200);
    }

    @Test
    public void aStickThatAnswersAfter5Seconds() {
        busy(5000);
    }

    @Test
    public void aStickThatAnswersAfter20Seconds() {
        busy(20_000);
    }

    @Test
    public void aStickThatAnswersAfter57Seconds() {
        busy(57_000);
    }

    /** Also the search for a video is held up. */
    @Test
    public void aStickThatIsBusyFromTheStart() {
        busyUntil = now + 30_000;
        open();
        long from = now;
        at(from, () -> frame(from, 0, from + 60_000, new int[0][]));
        at(from + 33_000, () -> assertTrue("" + (shownAt - from), shownAt > from + 30_000));
        at(from + 40_000, loop::close);
        loop.run();
        assertFalse(hung);
    }

    @Test
    public void whileTheRecorderPausesItsReasonIsTold() {
        open();
        long from = now;
        at(from, () -> frame(from, 0, from + 120_000, new int[][]{{200, 900}}));
        at(from + 120_000, loop::close);
        loop.run();
        assertEquals("[OPENING, RUNNING, PAUSED, NOT_RECORDING, NONE, RUNNING]", told.toString());
    }

    @Test
    public void aRecorderThatNeverStartsIsNamed() {
        open();
        at(now + 60_000, loop::close);
        loop.run();
        assertEquals("[OPENING, NOT_RECORDING, NOT_STARTED]", told.toString());
    }
}
