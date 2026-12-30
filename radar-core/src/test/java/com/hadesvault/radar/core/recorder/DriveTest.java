/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.EngineRig;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * Whole days with the car, without one tap: the real loop, views and engine with a simulated recorder, stick, decoder and
 * clock. It cannot say anything about the player's decoder, its speed, or what Android does with the process.
 */
public class DriveTest {
    private static final int FRAME_MS = 44, KEY_EACH = 15, LOOK_MS = 90;
    private static final long HOUR = 3_600_000;
    private static final int W = 1920, H = 1080, ROOM = 32, PATCH = 40;

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private long now = 100_000;
    /** The clock of the player: wrong at first, as after a start without GPS. */
    private long wallAhead = 1_700_000_000_000L;
    /** All time that the player has slept. */
    private long slept;
    private long order;
    private final PriorityQueue<Job> jobs = new PriorityQueue<>();
    private final List<File> roots = new ArrayList<>();
    private final List<String> states = new ArrayList<>();
    private final List<Long> pictures = new ArrayList<>();
    private final List<String> wrong = new ArrayList<>();
    private final ByteBuffer light = ByteBuffer.allocate((W + ROOM) * (H + ROOM));
    private final ByteBuffer colour = ByteBuffer.allocate((W + ROOM) * (H + ROOM) / 2);
    private File stick;
    private boolean reversing;
    private boolean looking;
    private long wroteMs;
    private long wokeMs;
    private int videos;
    private EngineRig rig;
    private SideThread looker;
    private RecorderLoop loop;

    private static final class Job implements Comparable<Job> {
        long at;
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

    /** What others do while the loop waits. When the player sleeps in between, everybody's waiting goes on after it. */
    private void pass(long ms) {
        long to = now + Math.max(1, ms);
        long before = slept;
        while (!jobs.isEmpty() && jobs.peek().at <= to + slept - before) {
            Job j = jobs.poll();
            now = Math.max(now, j.at);
            j.work.run();
        }
        now = to + slept - before;
    }

    /** Nothing runs, but the clocks go on, and the one with day and time is set right afterwards. */
    private void sleep(long ms) {
        List<Job> all = new ArrayList<>(jobs);
        jobs.clear();
        for (Job j : all) j.at += ms;
        jobs.addAll(all);
        slept += ms;
        now += ms;
        wokeMs = now;
        wallAhead += 77 * 24 * HOUR;
        check();
    }

    @After
    public void tearDown() {
        looker.close();
    }

    @Before
    public void setUp() throws IOException {
        stick = folder.newFolder("stick");
        assertTrue(new File(stick, RecorderLoop.FOLDER).mkdirs());
        roots.add(stick);
        // Patches as big as things on the street, so that a box can be followed when they move.
        Random random = new Random(3);
        byte[] patch = new byte[(W + ROOM) / PATCH + 1];
        for (int y = 0; y < H + ROOM; y++) {
            if (y % PATCH == 0) random.nextBytes(patch);
            for (int x = 0; x < W + ROOM; x++) light.array()[y * (W + ROOM) + x] = patch[x / PATCH];
        }
        Arrays.fill(colour.array(), (byte) 128);
        looker = new SideThread(work -> at(now, work));
        rig = new EngineRig(() -> now, looker, (ms, work) -> at(now + ms, () -> looker.execute(work)));
        rig.running = () -> {
            looking = true;
            looker.pause(wake -> at(now + LOOK_MS, wake));
            looking = false;
        };
        loop = new RecorderLoop(new RecorderLoop.Sticks() {
            @Override
            public boolean allowed() {
                return true;
            }

            @Override
            public List<File> roots() {
                return new ArrayList<>(roots);
            }
        }, (size, sps, pps, onlyKeys) -> decoder(), new RecorderLoop.Time() {
            @Override
            public long now() {
                return now;
            }

            @Override
            public long wall() {
                return now + wallAhead;
            }

            @Override
            public void sleep(long ms) {
                pass(ms);
            }
        }, new RecorderLoop.Listener() {
            private final ViewFrame[] views = new ViewFrame[4];

            @Override
            public void state(SourceState state) {
                states.add(state.name());
                rig.state(state);
            }

            @Override
            public void picture(RecorderPicture picture) {
                pictures.add(now);
                if (now - wroteMs > 200) wrong.add("a picture came " + (now - wroteMs) + " ms after the recorder has written");
                for (int i = 0; i < 4; i++) {
                    Place p = SourceConfig.RECORDER_PLACES[i];
                    if (views[i] == null) views[i] = new ViewFrame(p);
                    views[i].set(picture, p == Place.REAR);
                    rig.picture(p, views[i]);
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
        at(now, this::tick);
    }

    private void tick() {
        rig.tick(reversing);
        check();
        at(now + 250, this::tick);
    }

    /** At every moment: nothing looks live when the recorder has written nothing for a while. */
    private void check() {
        if (rig.live() > 0 && now - wroteMs > 1500) wrong.add("live at " + now + " with a picture of " + wroteMs);
    }

    private FakeDecoder decoder() {
        Yuv yuv = new Yuv();
        FakeDecoder d = new FakeDecoder(1) {
            private int shown;

            @Override
            public Yuv picture() {
                // The ground moves with each picture, as a street does. Else the picture would count as frozen.
                shown++;
                yuv.planes(light, W + ROOM, colour, colour, (W + ROOM) / 2, 1, shown % 2 * 2, shown % ROOM);
                return yuv;
            }
        };
        d.waits = this::pass;
        return d;
    }

    /** The 360 app records from this time on. A pulled stick or a sleep interrupts it. @return the end */
    private long record(long from, long ms) {
        File f = new File(new File(stick, RecorderLoop.FOLDER), String.format("N%07d_20260101_000000_3min.ts", ++videos));
        FakeVideo v = new FakeVideo().tables();
        int done = 0;
        int count = (int) (ms / FRAME_MS);
        for (int i = 0; i < count; i++) {
            boolean key = i % KEY_EACH == 0;
            long pts = i * FRAME_MS * 90L;
            if (key) v.settings(W, H, pts);
            v.picture(key, pts, key ? 4000 : 1000);
            byte[] all = v.bytes();
            byte[] piece = Arrays.copyOfRange(all, done, all.length);
            done = all.length;
            at(from + (long) i * FRAME_MS, () -> write(f, piece));
        }
        return from + (long) count * FRAME_MS;
    }

    private void write(File f, byte[] piece) {
        if (roots.isEmpty()) return;
        try (FileOutputStream o = new FileOutputStream(f, true)) {
            o.write(piece);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        wroteMs = now;
    }

    private void expect(long ms, int live, SourceState state) {
        at(ms, () -> {
            String last = states.get(states.size() - 1);
            if (rig.live() != live || !last.equals(state.name())) {
                wrong.add("at " + ms + ": " + rig.live() + " live, " + last + " instead of " + live + ", " + state);
            }
            if (live > 0 && rig.found() != live) wrong.add("at " + ms + ": people in " + rig.found() + " views");
        });
    }

    private void drive(long end) {
        at(end, loop::close);
        loop.run();
        assertEquals("[]", wrong.toString());
        assertEquals("[]", rig.faults.toString());
        assertTrue(rig.ready());
    }

    private long gap(long from, long to) {
        long last = from;
        long worst = 0;
        for (long t : pictures) {
            if (t < from || t > to) continue;
            worst = Math.max(worst, t - last);
            last = t;
        }
        return Math.max(worst, to - last);
    }

    @Test
    public void aDriveWithReversingAndTheStickOutAndIn() {
        long begin = now;
        expect(begin + 6000, 0, SourceState.NOT_RECORDING);
        long first = begin + 8000;
        long second = record(first, 12_000) + 60;
        expect(first + 4000, 4, SourceState.RUNNING);
        long end = record(second, 20_000);
        long reverse = second + 4000;
        at(reverse, () -> reversing = true);
        at(reverse + 8000, () -> reversing = false);
        expect(second + 3000, 4, SourceState.RUNNING);

        long out = end - 3000;
        at(out, () -> {
            roots.clear();
            loop.letGo();
        });
        expect(out + 1500, 0, SourceState.NO_STICK);
        at(out + 8000, () -> roots.add(stick));
        expect(out + 11_500, 0, SourceState.NOT_RECORDING);
        long third = out + 12_000;
        long last = record(third, 10_000);
        expect(third + 4000, 4, SourceState.RUNNING);
        drive(last);

        assertEquals("[OPENING, NOT_RECORDING, RUNNING, NO_STICK, NOT_RECORDING, RUNNING]", states.toString());
        assertTrue("the next video: " + gap(first + 3000, out), gap(first + 3000, out) < 600);
        assertTrue("age " + rig.worstLookAge, rig.worstLookAge < 400);
        for (Place p : SourceConfig.RECORDER_PLACES) {
            assertTrue(p + " in the first video", rig.looks(p, first + 2000, second) >= 8);
            assertTrue(p + " while reversing", rig.looks(p, reverse, reverse + 8000) >= 4);
            assertTrue(p + " after the stick", rig.looks(p, third + 3000, last) >= 5);
            assertEquals("nothing to look at", 0, rig.looks(p, out + 500, third));
            if (p == Place.REAR) continue;
            assertTrue("the rear view comes first", rig.looks(Place.REAR, reverse, reverse + 8000)
                    > rig.looks(p, reverse, reverse + 8000));
        }
    }

    /** People stand near the car on all sides; still the view behind it gets clearly more looks. */
    @Test
    public void reversingInACrowd() {
        rig.near = true;
        long first = now + 3000;
        long end = record(first, 40_000);
        long reverse = first + 8000;
        at(reverse, () -> reversing = true);
        drive(end);
        int rear = rig.looks(Place.REAR, reverse, end);
        for (Place p : SourceConfig.RECORDER_PLACES) {
            int n = rig.looks(p, reverse, end);
            assertTrue(p + " is not forgotten: " + n, n >= 22);
            if (p != Place.REAR) assertTrue("rear " + rear + ", " + p + " " + n, rear >= 1.5 * n);
        }
    }

    private void nightInTheMiddleOfALook(long hours) {
        if (looking) sleep(hours * HOUR);
        else at(now + 5, () -> nightInTheMiddleOfALook(hours));
    }

    /** The first player does not start again after some hours, it wakes up, and its clocks have jumped. */
    @Test
    public void nightsInWhichThePlayerSleeps() {
        // The first night cuts through a video, which goes on in the morning with the clock of the evening.
        long first = now + 5000;
        long goesOff = first + 8000;
        long end = record(first, 24_000);
        at(goesOff, () -> nightInTheMiddleOfALook(9));
        expect(goesOff - 500, 4, SourceState.RUNNING);
        // These are shifted by the night, like everything.
        expect(goesOff + 6000, 4, SourceState.RUNNING);
        // Before the second one the recorder stops, and in the morning it begins a new video after some seconds.
        at(end + 6000, () -> sleep(31 * HOUR));
        expect(end + 5000, 0, SourceState.NOT_RECORDING);
        expect(end + 9000, 0, SourceState.NOT_RECORDING);
        long morning = end + 12_000;
        long last = record(morning, 10_000);
        expect(morning + 4000, 4, SourceState.RUNNING);
        drive(last);

        assertEquals(40 * HOUR, slept);
        for (Place p : SourceConfig.RECORDER_PLACES) {
            assertTrue(p.toString(), rig.looks(p, wokeMs, Long.MAX_VALUE) >= 8);
        }
    }
}
