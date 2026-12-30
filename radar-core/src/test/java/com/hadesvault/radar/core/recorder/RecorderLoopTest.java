/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.SourceState;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/** The loop against a simulated recorder and a simulated clock: what happens while the loop waits is done in the wait. */
public class RecorderLoopTest {
    private static final int FRAME_MS = 44, KEY_EACH = 15;

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private long now = 100_000;
    private long order;
    private final PriorityQueue<Job> jobs = new PriorityQueue<>();
    private final List<File> roots = new ArrayList<>();
    private boolean allowed = true;
    private int looksForSticks;
    private final List<String> states = new ArrayList<>();
    private final List<String> events = new ArrayList<>();
    private final List<Long> shownAt = new ArrayList<>();
    private final List<Long> ages = new ArrayList<>();
    private final List<FakeDecoder> decoders = new ArrayList<>();
    private final List<Boolean> plain = new ArrayList<>();
    private final List<Long> openedAt = new ArrayList<>();
    private int holds = 1;
    private int agains;
    private long lastAgain;
    private boolean silent;
    private boolean fails;
    private boolean onlyPlainWorks;
    private boolean asks;
    /** How long a picture is on its way to the file, after the first one. */
    private long slow;
    private File camera;
    /** The storage of the player itself. */
    private File inside;
    private RecorderLoop loop;
    private RecorderPicture last;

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
        now = Math.max(now, to); // The player can have slept meanwhile.
    }

    @Before
    public void setUp() throws IOException {
        File root = folder.newFolder("stick");
        roots.add(root);
        camera = new File(root, RecorderLoop.FOLDER);
        assertTrue(camera.mkdirs());
        loop = new RecorderLoop(new RecorderLoop.Sticks() {
            @Override
            public boolean allowed() {
                return allowed;
            }

            @Override
            public List<File> roots() {
                looksForSticks++;
                return new ArrayList<>(roots);
            }

            @Override
            public File inside() {
                return inside;
            }
        }, (size, sps, pps, onlyKeys) -> {
            assertEquals(1080, size.height);
            FakeDecoder d = new FakeDecoder(holds);
            d.silent = silent;
            d.fails = fails && !(onlyPlainWorks && onlyKeys);
            d.waits = this::pass;
            decoders.add(d);
            plain.add(onlyKeys);
            openedAt.add(now);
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
                states.add(state.name());
            }

            @Override
            public void picture(RecorderPicture picture) {
                last = picture;
                assertFalse(picture.over());
                shownAt.add(now);
                ages.add(now - picture.takenMs());
                if (asks) picture.yuv();
            }

            @Override
            public void again(RecorderPicture picture) {
                agains++;
                lastAgain = now;
            }

            @Override
            public void event(String what) {
                events.add(what);
            }

            @Override
            public void fault(String tag, Throwable t) {
            }
        });
    }

    private static void write(File f, byte[] bytes, int from, int to) {
        try (FileOutputStream o = new FileOutputStream(f, true)) {
            o.write(bytes, from, to - from);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Writes a video from this time on, each picture when it is taken. @return the time after its last picture */
    private long record(String name, long from, int pictures, int size) {
        return record(name, from, pictures, size, 0);
    }

    /** @param pause after 20 pictures the recorder takes and writes nothing for so long */
    private long record(String name, long from, int pictures, int size, long pause) {
        File f = new File(camera, name);
        FakeVideo v = new FakeVideo().tables();
        int done = 0;
        for (int i = 0; i < pictures; i++) {
            boolean key = i % KEY_EACH == 0;
            long taken = i * (long) FRAME_MS + (i >= 20 ? pause : 0);
            long pts = taken * 90L;
            if (key) v.settings(1920, 1080, pts);
            v.picture(key, pts, key ? size * 4 : size);
            byte[] all = v.bytes();
            int start = done;
            int end = all.length;
            done = end;
            byte[] piece = java.util.Arrays.copyOfRange(all, start, end);
            at(from + taken + (i > 5 ? slow : 0), () -> write(f, piece, 0, piece.length));
        }
        return from + pictures * (long) FRAME_MS + pause;
    }

    private static String name(int i) {
        return "N000000" + i + "_20260101_00000" + i + "_3min.ts";
    }

    private void runUntil(long ms) {
        at(ms, loop::close);
        loop.run();
        for (FakeDecoder d : decoders) assertTrue(d.closed);
    }

    /** The longest time without a picture between these times. */
    private long gap(long from, long to) {
        long last = from;
        long worst = 0;
        for (long t : shownAt) {
            if (t < from || t > to) continue;
            worst = Math.max(worst, t - last);
            last = t;
        }
        return Math.max(worst, to - last);
    }

    @Test
    public void followsARunningVideoAndGoesOnWithTheNextOne() {
        long end = record(name(1), 100_000, 200, 2000);
        end = record(name(2), end + 60, 200, 2000);
        runUntil(end);
        assertEquals("[OPENING, RUNNING]", states.toString());
        assertTrue("gap " + gap(102_000, end), gap(102_000, end) < 450);
        assertTrue(Collections.max(ages) <= 2 * FRAME_MS + 30);
        assertTrue(shownAt.size() > 360);
        assertEquals(1, decoders.size());
        assertTrue(decoders.get(0).most <= 4);
    }

    /** The recorder writes several pictures at once: only the newest one is read out, the others only go through the decoder. */
    @Test
    public void ofSeveralPicturesAtOnceOnlyTheNewestIsHandedOver() {
        File f = new File(camera, name(1));
        FakeVideo v = new FakeVideo().tables();
        int each = 8;
        int done = 0;
        for (int i = 0; i < 160; i++) {
            long pts = i * FRAME_MS * 90L;
            if (i % KEY_EACH == 0) v.settings(1920, 1080, pts);
            v.picture(i % KEY_EACH == 0, pts, 2000);
            if (i % each != each - 1) continue;
            byte[] all = v.bytes();
            byte[] piece = java.util.Arrays.copyOfRange(all, done, all.length);
            done = all.length;
            at(100_000 + (long) i * FRAME_MS, () -> write(f, piece, 0, piece.length));
        }
        holds = 0;
        runUntil(100_000 + 160 * FRAME_MS);
        assertTrue(shownAt.size() + "", shownAt.size() >= 17 && shownAt.size() <= 22);
        assertTrue("age " + Collections.max(ages), Collections.max(ages) <= 60);
        assertTrue("between them the last one is offered again: " + agains, agains > 100);
    }

    /** A thread that has hung goes on after its loop was closed, while a new one does its work already. */
    @Test
    public void aClosedLoopHandsNothingOverAnyMore() {
        record(name(1), 100_000, 200, 2000);
        runUntil(103_003);
        int before = agains;
        long shown = Collections.max(shownAt);
        assertTrue("shown " + shown, shown > 102_500 && shown <= 103_003 && before > 0);
        assertTrue("who still holds it can see that", last.over());
        loop.run();
        assertEquals(shown, (long) Collections.max(shownAt));
        assertEquals(before, agains);
    }

    /** The recorder has stopped, and nobody may look at its last picture for ever. */
    @Test
    public void theLastPictureIsNotOfferedWhenItIsOld() {
        long end = record(name(1), 100_000, 60, 2000);
        runUntil(end + 10_000);
        assertTrue(agains > 0);
        assertTrue("" + (lastAgain - end), lastAgain <= end + RecorderLoop.MAX_AGE_MS);
    }

    @Test
    public void emptyVideosAndASilentRecorderAreNotLive() throws IOException {
        long end = record(name(1), 100_000, 60, 2000);
        for (int i = 0; i < 6; i++) {
            File f = new File(camera, name(2 + i));
            at(end + i * 3000L, () -> write(f, new byte[0], 0, 0));
        }
        runUntil(end + 18_000);
        assertEquals("[OPENING, RUNNING, NOT_RECORDING]", states.toString());
        assertTrue(Collections.max(shownAt) <= end + 100);
        assertTrue(events.contains("lost_no_new_pictures"));
        // The memory of the decoder is given back.
        assertTrue(decoders.get(0).closed);
    }

    @Test
    public void startsNearTheEndOfALongVideo() throws IOException {
        // Written before Radar starts: about 8 MB in 26 seconds.
        long from = now;
        long end = record(name(1), from, 600, 11_000);
        pass(500 * FRAME_MS);
        long begin = now;
        shownAt.clear();
        runUntil(end);
        assertTrue("first after " + (shownAt.get(0) - begin), shownAt.get(0) - begin < 700);
        assertTrue(shownAt.size() < 110);
        assertTrue(Collections.max(ages) <= 2 * FRAME_MS + 30);
    }

    @Test
    public void latePicturesAreNotShown() throws IOException {
        // From the sixth picture on the way takes 2.5 seconds longer.
        slow = 2500;
        long end = record(name(1), 100_300, 200, 2000);
        runUntil(end);
        for (long age : ages) assertTrue(age <= RecorderLoop.MAX_AGE_MS);
        assertTrue(shownAt.isEmpty() || Collections.max(shownAt) < 101_000);
    }

    @Test
    public void saysWhatIsMissing() {
        allowed = false;
        roots.clear();
        at(105_000, () -> allowed = true);
        at(110_000, () -> roots.add(camera.getParentFile().getParentFile()));
        long end = record(name(1), 120_000, 100, 2000);
        runUntil(end);
        assertEquals("[OPENING, BLOCKED, NO_STICK, NOT_RECORDING, RUNNING]", states.toString());
    }

    @Test
    public void followsAVideoInsideOfThePlayerWithoutAStick() throws IOException {
        inside = folder.newFolder("inside");
        File stick = camera;
        camera = new File(inside, RecorderLoop.FOLDER);
        assertTrue(camera.mkdirs());
        roots.clear();
        long end = record(name(1), 100_000, 200, 2000);
        runUntil(end + 6000);
        // This recorder has shown that it needs no stick, so none is asked for.
        assertEquals("[OPENING, RUNNING, NOT_RECORDING]", states.toString());
        assertTrue(gap(102_000, end) < 450);
        assertTrue(stick.isDirectory());
    }

    @Test
    public void withoutAnyVideoInsideTheStickIsAskedFor() throws IOException {
        inside = folder.newFolder("inside");
        File photos = new File(inside, RecorderLoop.FOLDER);
        assertTrue(photos.mkdirs());
        write(new File(photos, "IMG_20260101_000000.jpg"), new byte[9], 0, 9);
        roots.clear();
        runUntil(110_000);
        assertEquals("[OPENING, NO_STICK]", states.toString());
    }

    @Test
    public void theStickCountsAlsoWhenOldVideosLieInside() throws IOException {
        inside = folder.newFolder("inside");
        File old = new File(inside, RecorderLoop.FOLDER);
        assertTrue(old.mkdirs());
        write(new File(old, "N0000009_20300101_000000_3min.ts"), new byte[500], 0, 500);
        long end = record(name(1), 100_000, 200, 2000);
        runUntil(end);
        assertEquals("[OPENING, RUNNING]", states.toString());
    }

    @Test
    public void aStickThatIsTakenOutIsLetGoAndComesBack() {
        File root = roots.get(0);
        long end = record(name(1), 100_000, 400, 2000);
        at(105_000, () -> {
            loop.letGo();
            roots.clear();
        });
        at(110_000, () -> roots.add(root));
        runUntil(end);
        // The first look at it cannot tell yet whether a video grows, so it says nothing.
        assertEquals("[OPENING, RUNNING, NO_STICK, RUNNING]", states.toString());
        assertTrue(gap(105_100, 110_000) > 4800);
        assertTrue(gap(112_000, end) < 300);
    }

    @Test
    public void aDecoderThatNeedsMorePicturesGetsThem() {
        holds = 7;
        long end = record(name(1), 100_000, 200, 2000);
        runUntil(end);
        assertTrue(events.toString(), events.contains("decoder_holds_8"));
        assertEquals(1, decoders.size());
        assertTrue(shownAt.size() > 100);
    }

    @Test
    public void aSilentDecoderIsStartedAgainWithLongerPausesAndThenOnlyWithKeyPictures() {
        silent = true;
        long end = record(name(1), 100_000, 1000, 2000);
        at(125_000, () -> silent = false);
        runUntil(end);
        assertTrue(states.contains("FAILED"));
        assertEquals(Boolean.FALSE, plain.get(0));
        assertTrue(plain.contains(Boolean.TRUE));
        assertTrue("" + decoders.size(), decoders.size() <= 7);
        assertEquals("RUNNING", states.get(states.size() - 1));
    }

    /** At a cold start the 360 app and the recorder can have all decoders for some seconds. */
    @Test
    public void afterFaultsAtTheStartThePlayersDecoderIsUsedAgain() {
        fails = true;
        at(110_000, () -> fails = false);
        long end = record(name(1), 100_000, 1500, 2000);
        runUntil(end);
        assertTrue("key pictures first", plain.contains(Boolean.TRUE));
        assertEquals("then all of them", Boolean.FALSE, plain.get(plain.size() - 1));
        assertTrue("from " + openedAt, openedAt.get(openedAt.size() - 1) < 135_000);
        assertTrue(gap(136_000, end) < 300);
        assertEquals("RUNNING", states.get(states.size() - 1));
    }

    /** Then only key pictures are possible, and each new try costs a moment, so they get rarer. */
    @Test
    public void aDecoderThatNeverWorksIsTriedLessAndLess() {
        fails = true;
        onlyPlainWorks = true;
        long end = record(name(1), 100_000, 7000, 300);
        runUntil(end);
        int tried = 0;
        for (boolean p : plain) if (!p) tried++;
        assertTrue("" + plain, tried >= 5 && tried <= 8);
        assertEquals("nothing is said again after the start", states.indexOf("RUNNING"), states.size() - 1);
        assertTrue("" + gap(120_000, end), gap(120_000, end) < 2500);
    }

    /** The recorder writes out the rest of the evening's video in the morning. */
    @Test
    public void theRestOfAnOldVideoAfterTheNightIsNotLive() {
        long off = record(name(1), 100_000, 200, 2000);
        long night = 9 * 3_600_000L;
        at(off + 6000, () -> now += night);
        long morning = off + 6000 + night;
        record(name(1), morning + 50, 25, 2000);
        long begin = morning + 8000;
        long end = record(name(2), begin, 200, 2000);
        runUntil(end);
        for (long t : shownAt) assertTrue("at " + (t - morning), t < off + 1000 || t >= begin);
        assertEquals("[OPENING, RUNNING, NOT_RECORDING, RUNNING]", states.toString());
        assertTrue(gap(begin + 1500, end) < 450);
    }

    /** The last piece of a finished video comes after the next one has begun, on a slow stick with pauses. */
    @Test
    public void aFinishedVideoIsNotTakenAgain() {
        long end = record(name(1), 100_000, 200, 2000);
        File old = new File(camera, name(1));
        long second = end + 60;
        at(second + 400, () -> write(old, new byte[188 * 40], 0, 188 * 40));
        at(second + 700, () -> write(old, new byte[188 * 40], 0, 188 * 40));
        at(second + 1200, () -> write(old, new byte[188 * 40], 0, 188 * 40));
        long last = record(name(2), second, 120, 2000, 700);
        runUntil(last);
        assertEquals("[OPENING, RUNNING]", states.toString());
        assertTrue("" + gap(second, last), gap(second, last) < 800);
    }

    /** Its time belongs to the video before, and with the clock of the new one it would come from the future. */
    @Test
    public void aPictureThatTheDecoderHoldsOverAChangeIsLeftOut() {
        holds = 2;
        long end = record(name(1), 100_000, 400, 2000);
        end = record(name(2), end + 60, 200, 2000);
        runUntil(end);
        assertTrue("" + Collections.min(ages), Collections.min(ages) >= 0);
        assertEquals(1, decoders.size());
        assertTrue(shownAt.size() > 550);
    }

    @Test
    public void withoutARecorderTheStickIsLeftInPeace() {
        runUntil(100_000 + 600_000);
        // 60 seconds quickly, then every two seconds.
        assertTrue("" + looksForSticks, looksForSticks < 500);
    }

    @Test
    public void aDecoderWithFaultsIsClosedEachTime() {
        fails = true;
        runUntil(record(name(1), 100_000, 700, 2000));
        assertTrue(decoders.size() >= 3 && decoders.size() <= 6);
        assertTrue(shownAt.isEmpty());
        assertFalse(states.contains("RUNNING"));
    }

    @Test
    public void aPictureThatCannotBeReadIsAFaultOfTheDecoder() {
        asks = true;
        runUntil(record(name(1), 100_000, 300, 2000));
        assertTrue(states.contains("FAILED"));
    }
}
