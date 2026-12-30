/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Detector;
import com.hadesvault.radar.core.detect.PostProcessTest;
import com.hadesvault.radar.core.detect.Way;
import com.hadesvault.radar.core.detect.WideView;
import com.hadesvault.radar.core.feature.Features;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** The engine with real threads and the real clock, as in the app: nothing gets stuck, and a look costs no new memory. */
public class EngineThreadsTest {
    private final List<String> faults = Collections.synchronizedList(new ArrayList<>());
    private final AtomicInteger looks = new AtomicInteger();
    private final AtomicInteger twice = new AtomicInteger();
    private final AtomicInteger closed = new AtomicInteger();
    private final AtomicBoolean inside = new AtomicBoolean();
    private final AtomicBoolean end = new AtomicBoolean();
    private volatile int lookMs = 3;

    /** Test double: finds one person and notices when two threads use it. */
    private final class Quick implements Detector {
        private final Random random = new Random(1);
        private int width = WideView.W, height = WideView.H;

        @Override
        public void shape(int width, int height) {
            use(0);
            this.width = width;
            this.height = height;
        }

        @Override
        public int inputWidth() {
            return width;
        }

        @Override
        public int inputHeight() {
            return height;
        }

        private void use(int ms) {
            if (!inside.compareAndSet(false, true)) twice.incrementAndGet();
            try {
                if (ms > 0) Thread.sleep(random.nextInt(ms + 1));
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            } finally {
                inside.set(false);
            }
        }

        @Override
        public int detect(byte[] rgb, int w, int h, Detection[] out) {
            assertEquals(width * height * 3, rgb.length);
            // The source must not write into the picture that is worked on.
            byte before = rgb[1000];
            use(lookMs);
            if (rgb[1000] != before) twice.incrementAndGet();
            out[0].set(PostProcessTest.PERSON, 0.9f, 0.47f, 0.45f, 0.5f, 0.6f);
            return 1;
        }

        @Override
        public void close() {
            use(0);
            closed.incrementAndGet();
        }
    }

    /** Test double: each picture has another brightness. */
    private static final class Picture implements RawFrame {
        private byte value;
        private long taken;

        @Override
        public int width() {
            return 960;
        }

        @Override
        public int height() {
            return 540;
        }

        @Override
        public long takenMs() {
            return taken;
        }

        @Override
        public void rgb(byte[] out, int w, int h) {
            Arrays.fill(out, value);
        }

        @Override
        public void grey(byte[] out, int w, int h) {
            for (int i = 0; i < out.length; i++) out[i] = (byte) (value + i % 7);
        }

        @Override
        public void argb(int[] out, int w, int h) {
            throw new UnsupportedOperationException();
        }
    }

    private static long now() {
        return System.nanoTime() / 1_000_000;
    }

    private static SourceConfig config(String id, Place place) {
        SourceConfig c = new SourceConfig(id);
        c.place = place;
        c.checked = true;
        return c;
    }

    private Engine engine(ScheduledExecutorService worker, ScheduledExecutorService looker) {
        return new Engine(worker, looker, (ms, work) -> looker.schedule(work, ms, TimeUnit.MILLISECONDS), 8, EngineThreadsTest::now,
                () -> -1, new Engine.Listener() {
            @Override
            public void onChange() {
            }

            @Override
            public void onFault(String tag, Throwable t) {
                faults.add(tag + " " + t);
            }

            @Override
            public void onLook(SourceConfig view, String way, long runMs, long takenMs, long at) {
                looks.incrementAndGet();
            }
        }, Features.create());
    }

    /** What a look with the real model costs on this computer: set RADAR_PACE=1, and see {@link RealModelTest} for the library. */
    @Test
    public void costOfARealLook() throws Exception {
        assumeTrue(System.getenv("RADAR_PACE") != null);
        RealModelTest real = new RealModelTest();
        real.onlyWhenItCanRun();
        ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
        ScheduledExecutorService looker = Executors.newSingleThreadScheduledExecutor();
        Engine e = engine(worker, looker);
        e.sources(views());
        for (String id : VIEWS) e.state(id, SourceState.RUNNING);
        e.motion(new Motion(30, Motion.Choice.NONE));
        e.detector(PostProcessTest.LABELS, () -> real.open(Way.SAFE));
        Thread source = source(e, 50, VIEWS);
        long[] ids = {source.getId(), worker.submit(() -> Thread.currentThread().getId()).get(),
                looker.submit(() -> Thread.currentThread().getId()).get()};
        for (int i = 0; i < 10; i++) goesOn("at the start");
        long memory = allocated(ids);
        long cpu = cpuMs();
        long begin = now();
        int from = looks.get();
        Thread.sleep(8000);
        int n = looks.get() - from;
        System.out.println(Way.SAFE + ": " + n * 1000 / (now() - begin) + " looks/s, " + (cpuMs() - cpu) / n + " ms of the processor and "
                + (allocated(ids) - memory) / n + " bytes for each");
        end.set(true);
        source.join();
        e.close();
        looker.shutdown();
        worker.shutdown();
        assertTrue(looker.awaitTermination(5, TimeUnit.SECONDS));
        assertEquals("[]", faults.toString());
    }

    private static long cpuMs() throws Exception {
        Object bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getOperatingSystemMXBean").invoke(null);
        return (long) Class.forName("com.sun.management.OperatingSystemMXBean").getMethod("getProcessCpuTime").invoke(bean) / 1_000_000;
    }

    private Thread source(Engine e, int pauseMs, String... ids) {
        Thread t = new Thread(() -> {
            Picture p = new Picture();
            while (!end.get()) {
                p.value++;
                p.taken = now();
                for (String id : ids) e.offer(id, p);
                for (int i = 0; i < pauseMs; i++) {
                    try {
                        Thread.sleep(1);
                    } catch (InterruptedException x) {
                        return;
                    }
                    for (String id : ids) if (e.wants(id, p.taken)) e.again(id, p);
                }
            }
        });
        t.start();
        return t;
    }

    private static final String[] VIEWS = {"rec:FRONT", "rec:REAR", "rec:LEFT", "rec:RIGHT"};

    private static List<SourceConfig> views() {
        List<SourceConfig> all = new ArrayList<>();
        for (String id : VIEWS) all.add(config(id, Place.valueOf(id.substring(4))));
        return all;
    }

    private void goesOn(String when) throws InterruptedException {
        int before = looks.get();
        for (int i = 0; i < 500 && looks.get() < before + 3; i++) Thread.sleep(10); // The computer can be busy.
        assertTrue("stuck " + when, looks.get() >= before + 3);
    }

    /** Cameras come and go, the shape of the input changes, reversing begins and ends, all in the middle of looks. */
    @Test
    public void nothingGetsStuck() throws InterruptedException {
        ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
        ScheduledExecutorService looker = Executors.newSingleThreadScheduledExecutor();
        Engine e = engine(worker, looker);
        List<SourceConfig> four = views();
        List<SourceConfig> mixed = new ArrayList<>(four.subList(0, 3));
        mixed.add(config("cam:9", Place.RIGHT));
        e.sources(four);
        for (String id : VIEWS) e.state(id, SourceState.RUNNING);
        e.motion(new Motion(30, Motion.Choice.NONE));
        e.detector(PostProcessTest.LABELS, Quick::new);
        List<Thread> threads = new ArrayList<>(Arrays.asList(source(e, 20, VIEWS), source(e, 7, "cam:9"), source(e, 3, "cam:9")));
        goesOn("at the start");
        for (int round = 0; round < 6; round++) {
            e.sources(mixed);
            e.state("cam:9", SourceState.RUNNING);
            e.reversing(round % 2 == 0);
            goesOn("with another shape");
            e.sources(Collections.singletonList(mixed.get(3)));
            goesOn("with one camera");
            e.sources(four);
            for (String id : VIEWS) e.state(id, SourceState.RUNNING);
            e.tick();
            goesOn("with four views");
        }
        e.close();
        end.set(true);
        for (Thread t : threads) t.join();
        looker.shutdown();
        worker.shutdown();
        assertTrue(looker.awaitTermination(5, TimeUnit.SECONDS) && worker.awaitTermination(5, TimeUnit.SECONDS));
        assertEquals(1, closed.get());
        assertEquals("two threads at the same buffers", 0, twice.get());
        assertEquals("[]", faults.toString());
    }

    /** What the lists of the threads need for a work is allowed, but no picture and no box may be new. */
    @Test
    public void aLookNeedsNoNewMemory() throws Exception {
        ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
        ScheduledExecutorService looker = Executors.newSingleThreadScheduledExecutor();
        Engine e = engine(worker, looker);
        e.sources(views());
        for (String id : VIEWS) e.state(id, SourceState.RUNNING);
        e.motion(new Motion(30, Motion.Choice.NONE));
        e.detector(PostProcessTest.LABELS, Quick::new);
        Thread source = source(e, 5, VIEWS);
        long[] ids = {source.getId(), worker.submit(() -> Thread.currentThread().getId()).get(),
                looker.submit(() -> Thread.currentThread().getId()).get()};
        for (int i = 0; i < 10; i++) goesOn("at the start");
        long before = allocated(ids);
        int from = looks.get();
        for (int i = 0; i < 15; i++) goesOn("later");
        long each = (allocated(ids) - before) / (looks.get() - from);
        end.set(true);
        source.join();
        e.close();
        looker.shutdown();
        worker.shutdown();
        assertTrue(each + " bytes", each < 8000);
        assertEquals("[]", faults.toString());
    }

    /** Android's classes, with which this is compiled, do not know it. */
    private static long allocated(long[] threads) throws Exception {
        Object bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null);
        Method m = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", long[].class);
        long sum = 0;
        for (long n : (long[]) m.invoke(bean, (Object) threads)) sum += n;
        return sum;
    }
}
