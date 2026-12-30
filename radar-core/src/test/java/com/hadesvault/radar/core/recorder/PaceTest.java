/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.EngineRig;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.source.GateRig;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

import org.junit.After;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * How many looks a second there are, and how old their pictures: the real loop, engine, plan and gates with a simulated clock.
 * The times of the player are put in: a run, reading a picture, an answer, a decoder, and pictures that come evenly or several
 * at once. They were fitted to the numbers of one player, so the results only compare two versions of the code with each other.
 */
public class PaceTest {
    private static final int FRAME_MS = 50, KEY_EACH = 15, W = 1920, H = 1080;
    /** What the slow player needs for the picture of the detector, a grey one and the work with it, an answer, and to decode one. */
    private static final int STRIP_MS = 70, GREY_MS = 6, STEP_MS = 10, ANSWER_MS = 35, DECODE_MS = 12;
    /**
     * How much of these times the threads really work, as others want the player too: a run with its two threads, and the rest.
     * And what the other parts of the app work, in percent of one core.
     */
    private static final int RUN_PERCENT = 130, WORK_PERCENT = 40, OTHER_PERCENT = 25;
    private static final long BEGIN = 100_000, FIRST = 10_000;

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private final List<SideThread> threads = new ArrayList<>();
    private long now;
    /** What all threads have worked. */
    private long worked;
    private long order;
    private PriorityQueue<Job> jobs;
    /** Speed that GPS tells, 0: none. With it the pictures are even, so no box can move or be lost. And how many things there were around the car at a time. */
    private int kmh;
    private int mostThings, mostBehind, leastThings = Integer.MAX_VALUE;

    private static final class Job implements Comparable<Job> {
        final long at;
        final long order;
        final Runnable work;

        Job(long at, long order, Runnable work) {
            this.at = at;
            this.order = order;
            this.work = work;
        }

        @Override
        public int compareTo(Job o) {
            return at != o.at ? Long.compare(at, o.at) : Long.compare(order, o.order);
        }
    }

    private void at(long ms, Runnable work) {
        jobs.add(new Job(ms, order++, work));
    }

    private void pass(long ms) {
        long to = now + Math.max(1, ms);
        while (!jobs.isEmpty() && jobs.peek().at <= to) {
            Job j = jobs.poll();
            now = Math.max(now, j.at);
            j.work.run();
        }
        now = to;
    }

    private SideThread thread() {
        SideThread t = new SideThread(work -> at(now, work));
        threads.add(t);
        return t;
    }

    @After
    public void tearDown() {
        for (SideThread t : threads) t.close();
    }

    /** The decoder of the player: each picture comes some time after it was put in, in the background. */
    private final class SlowDecoder extends FakeDecoder {
        private final ArrayDeque<long[]> inside = new ArrayDeque<>();
        private final Yuv yuv = new Yuv();
        private final ByteBuffer light = ByteBuffer.allocate(W * (H + 64));
        private final ByteBuffer colour = ByteBuffer.allocate(W * (H + 64) / 2);
        private long lastMs;
        private int shown;

        SlowDecoder() {
            super(0);
            new Random(3).nextBytes(light.array());
        }

        @Override
        public boolean put(byte[] data, int length, long number, boolean key) {
            lastMs = Math.max(lastMs, now) + DECODE_MS;
            inside.add(new long[]{number, lastMs});
            return true;
        }

        @Override
        public long take(int waitMs) {
            if (waitMs > 0 && !inside.isEmpty() && inside.peek()[1] > now) pass(Math.min(waitMs, inside.peek()[1] - now));
            long out = NONE;
            while (!inside.isEmpty() && inside.peek()[1] <= now) out = inside.poll()[0];
            if (out == NONE && waitMs > 0 && inside.isEmpty()) pass(waitMs);
            return out;
        }

        @Override
        public Yuv picture() {
            shown++;
            if (kmh > 0) Arrays.fill(light.array(), (byte) (90 + shown % 2 * 8));
            yuv.planes(light, W, colour, colour, W / 2, 1, 0, shown % 32 * 2);
            return yuv;
        }
    }

    /** A picture whose reading takes the time of the player. */
    private final class Costly implements RawFrame {
        private final RawFrame frame;

        Costly(RawFrame frame) {
            this.frame = frame;
        }

        @Override
        public int width() {
            return frame.width();
        }

        @Override
        public int height() {
            return frame.height();
        }

        @Override
        public long takenMs() {
            return frame.takenMs();
        }

        @Override
        public void rgb(byte[] out, int w, int h) {
            frame.rgb(out, w, h);
            pass(STRIP_MS);
            worked += STRIP_MS * WORK_PERCENT / 100;
        }

        @Override
        public void grey(byte[] out, int w, int h) {
            frame.grey(out, w, h);
            pass(GREY_MS);
            worked += GREY_MS * WORK_PERCENT / 100;
        }

        @Override
        public void argb(int[] out, int w, int h) {
            frame.argb(out, w, h);
        }
    }

    private static final class Result {
        final EngineRig rig;
        final long from = BEGIN + FIRST + 5000, to;
        int looks;
        int cores;

        Result(EngineRig rig, long to) {
            this.rig = rig;
            this.to = to;
            for (Place p : SourceConfig.RECORDER_PLACES) looks += rig.looks(p, from, to);
        }

        double perSecond() {
            return looks * 1000.0 / (to - from);
        }

        long gap(Place p) {
            return median(gaps(rig.looks.get(p)));
        }

        /** Usual time between two grey pictures of a view, and the longest one. */
        long grey(Place p) {
            return median(gaps(rig.greys.get(p)));
        }

        long longestGrey(Place p) {
            return Collections.max(gaps(rig.greys.get(p)));
        }

        private List<Long> gaps(List<Long> all) {
            List<Long> gaps = new ArrayList<>();
            for (int i = 1; i < all.size(); i++) if (all.get(i) >= from) gaps.add(all.get(i) - all.get(i - 1));
            return gaps;
        }

        static long median(List<Long> all) {
            List<Long> sorted = new ArrayList<>(all);
            Collections.sort(sorted);
            return sorted.isEmpty() ? -1 : sorted.get(sorted.size() / 2);
        }

        @Override
        public String toString() {
            StringBuilder b = new StringBuilder(String.format("%.2f looks/s, %d %% of a core, picture %d ms old at the run, answer %d ms, gaps",
                    perSecond(), cores, median(rig.agesBefore), median(rig.ages)));
            for (Place p : SourceConfig.RECORDER_PLACES) b.append(' ').append(p).append(' ').append(gap(p));
            b.append(", grey pictures");
            for (Place p : SourceConfig.RECORDER_PLACES) b.append(' ').append(grey(p)).append(" (").append(longestGrey(p)).append(')');
            return b.toString();
        }
    }

    /** @param bunchMs the recorder writes the pictures of so long a time at once; 0: each one when it is ready */
    private Result drive(int runMs, int bunchMs, int seconds, boolean reversing) throws IOException {
        return drive(runMs, bunchMs, seconds, reversing, STEP_MS);
    }

    private Result drive(int runMs, int bunchMs, int seconds, boolean reversing, int stepMs) throws IOException {
        now = BEGIN;
        worked = 0;
        jobs = new PriorityQueue<>();
        File stick = folder.newFolder();
        File camera = new File(stick, RecorderLoop.FOLDER);
        assertTrue(camera.mkdirs());
        SideThread looker = thread();
        SideThread worker = thread();
        EngineRig rig = new EngineRig(() -> now, worker, looker, (ms, work) -> at(now + ms, () -> looker.execute(work)));
        Random spread = new Random(5);
        // The runs of the player are never equally long.
        rig.running = () -> {
            int ms = runMs * (90 + spread.nextInt(21)) / 100;
            looker.pause(wake -> at(now + ms, wake));
            worked += ms * RUN_PERCENT / 100;
        };
        rig.answering = () -> {
            worker.pause(wake -> at(now + ANSWER_MS, wake));
            worked += ANSWER_MS * WORK_PERCENT / 100;
        };
        rig.stepping = () -> {
            worker.pause(wake -> at(now + stepMs, wake));
            worked += stepMs * WORK_PERCENT / 100;
        };
        rig.cpu = () -> worked + (now - BEGIN) * OTHER_PERCENT / 100;
        rig.motion(new Motion(40, Motion.Choice.NONE));
        List<String> wrong = new ArrayList<>();
        ViewFrame[] views = new ViewFrame[4];
        GateRig[] gates = {new GateRig(), new GateRig(), new GateRig(), new GateRig()};
        RecorderLoop loop = new RecorderLoop(new RecorderLoop.Sticks() {
            @Override
            public boolean allowed() {
                return true;
            }

            @Override
            public List<File> roots() {
                return Collections.singletonList(stick);
            }
        }, (size, sps, pps, onlyKeys) -> new SlowDecoder(), new RecorderLoop.Time() {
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
                rig.state(state);
            }

            /** As the hub does it. */
            @Override
            public void picture(RecorderPicture picture) {
                for (int i = 0; i < 4; i++) {
                    Place p = SourceConfig.RECORDER_PLACES[i];
                    if (!gates[i].due(now, rig.wants(p, picture.takenMs()))) continue;
                    if (views[i] == null) views[i] = new ViewFrame(p);
                    views[i].set(picture, p == Place.REAR);
                    long start = now;
                    rig.picture(p, new Costly(views[i]));
                    gates[i].finished(start, now);
                    views[i].set(null, false);
                }
            }

            @Override
            public void again(RecorderPicture picture) {
                for (int i = 0; i < 4; i++) {
                    Place p = SourceConfig.RECORDER_PLACES[i];
                    if (!gates[i].due(now, true) || !rig.wants(p, picture.takenMs())) continue;
                    views[i].set(picture, p == Place.REAR);
                    long start = now;
                    rig.again(p, new Costly(views[i]));
                    gates[i].finished(start, now);
                    views[i].set(null, false);
                }
            }

            @Override
            public void event(String what) {
            }

            @Override
            public void fault(String tag, Throwable t) {
                wrong.add(tag + " " + t);
            }
        });
        record(camera, bunchMs, seconds);
        tick(rig, reversing);
        long end = BEGIN + FIRST + seconds * 1000L;
        at(end, loop::close);
        loop.run();
        assertEquals("[]", wrong.toString());
        assertEquals("[]", rig.faults.toString());
        Result r = new Result(rig, end);
        r.cores = (int) (rig.cpu.getAsLong() * 100 / (now - BEGIN));
        return r;
    }

    private void tick(EngineRig rig, boolean reversing) {
        rig.tick(reversing);
        if (kmh > 0) {
            if ((now - BEGIN) % 1000 < 250) rig.gps(kmh);
            if (now > BEGIN + FIRST + 6000) {
                mostThings = Math.max(mostThings, rig.things(false));
                mostBehind = Math.max(mostBehind, rig.things(true));
                leastThings = Math.min(leastThings, rig.things(false));
            }
        }
        at(now + 250, () -> tick(rig, reversing));
    }

    private void record(File camera, int bunchMs, int seconds) {
        File f = new File(camera, "N0000001_20260101_000000_3min.ts");
        FakeVideo v = new FakeVideo().tables();
        int done = 0;
        int count = seconds * 1000 / FRAME_MS;
        List<byte[]> pieces = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            boolean key = i % KEY_EACH == 0;
            long pts = i * FRAME_MS * 90L;
            if (key) v.settings(W, H, pts);
            v.picture(key, pts, key ? 4000 : 1000);
            byte[] all = v.bytes();
            pieces.add(Arrays.copyOfRange(all, done, all.length));
            done = all.length;
        }
        int each = Math.max(1, bunchMs / FRAME_MS);
        for (int i = 0; i < count; i++) {
            byte[] piece = pieces.get(i);
            // The last picture of a bunch is written at once.
            at(BEGIN + FIRST + (long) (i / each * each + each - 1) * FRAME_MS, () -> {
                try (FileOutputStream o = new FileOutputStream(f, true)) {
                    o.write(piece);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
    }

    /** Short drives, with some room, because these numbers are a model and no promise. */
    @Test
    public void theDetectorIsHardlyEverIdle() throws IOException {
        for (int bunch : new int[]{0, 400}) {
            Result r = drive(200, bunch, 25, false);
            assertTrue(r.toString(), r.perSecond() >= 4 && r.cores <= 200);
            assertTrue(r.toString(), r.gap(Place.FRONT) <= 800 && r.gap(Place.REAR) <= 2600);
            r = drive(290, bunch, 25, true);
            assertTrue(r.toString(), r.perSecond() >= 2.8 && r.cores <= 200);
            assertTrue(r.toString(), r.gap(Place.REAR) <= 800 && r.gap(Place.FRONT) <= 3500);
        }
    }

    /** Marks can follow a thing only from one grey picture to the next, so each view needs them often, whatever the recorder does. */
    @Test
    public void theMarksOfEachViewGoOnWithThePicture() throws IOException {
        for (int step : new int[]{STEP_MS, 40}) {
            for (int bunch : new int[]{0, 300, 400}) {
                Result r = drive(290, bunch, 25, false, step);
                for (Place p : SourceConfig.RECORDER_PLACES) {
                    assertTrue(r.toString(), r.grey(p) <= Math.max(step == STEP_MS ? 250 : 600, bunch + 100) && r.longestGrey(p) <= 1300);
                }
            }
        }
    }

    /** Nothing moves in the pictures of a driving car, so what is in them drives as fast. Each camera sees one thing, and one is behind. */
    @Test
    public void whatKeepsItsDistanceIsOneThingForEachView() throws IOException {
        kmh = 60;
        for (int bunch : new int[]{0, 400}) {
            Result r = drive(290, bunch, 25, false);
            String found = leastThings + " to " + mostThings + " things, " + mostBehind + " behind, " + r;
            assertTrue(found, leastThings >= 3 && mostThings <= 4 && mostBehind == 1);
        }
    }

    /**
     * "The player is too slow" must not flicker: a view that gets its looks as planned is watched all the time. A run of
     * about 500 ms is too slow. The first 10 s do not count: only then the first looks, which go to all views alike, are forgotten.
     */
    @Test
    public void noViewCountsAsUnwatchedWhileAllGoesAsPlanned() throws IOException {
        for (int run : new int[]{200, 290, 350}) {
            for (int bunch : new int[]{0, 400, 500}) {
                for (boolean reversing : new boolean[]{false, true}) {
                    Result r = drive(run, bunch, 30, reversing);
                    assertTrue(run + " " + bunch + " " + r + ", " + r.rig.unwatched + " at " + (r.rig.unwatchedAt - r.from),
                            r.rig.unwatchedAt < r.from + 5000);
                }
            }
        }
    }

    @Test
    public void unwatchedTable() throws IOException {
        Assume.assumeTrue(System.getenv("RADAR_PACE") != null);
        for (int run : new int[]{290, 350, 400, 430, 500, 600}) {
            for (boolean reversing : new boolean[]{false, true}) {
                Result r = drive(run, 400, 120, reversing);
                System.out.println("run " + run + " ms, reversing " + reversing + ": not watched " + r.rig.unwatchedMs + " of 120 s, " + r);
            }
        }
    }

    /** The whole table, for a comparison by hand: set RADAR_PACE=1. */
    @Test
    public void table() throws IOException {
        Assume.assumeTrue(System.getenv("RADAR_PACE") != null);
        for (int run : new int[]{200, 290}) {
            for (int bunch : new int[]{0, 300, 400, 500}) {
                for (int step : new int[]{STEP_MS, 40}) {
                    System.out.println("run " + run + " ms, " + (bunch == 0 ? "even" : "bunches of " + bunch + " ms") + ", step " + step
                            + " ms: " + drive(run, bunch, 60, false, step));
                }
            }
            System.out.println("run " + run + " ms, reversing, bunches of 400 ms: " + drive(run, 400, 60, true));
        }
    }
}
