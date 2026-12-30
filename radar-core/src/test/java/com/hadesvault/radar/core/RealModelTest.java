/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Detector;
import com.hadesvault.radar.core.detect.DetectorException;
import com.hadesvault.radar.core.detect.DetectorRuntime;
import com.hadesvault.radar.core.detect.ModelFile;
import com.hadesvault.radar.core.detect.Way;
import com.hadesvault.radar.core.detect.WideView;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.feature.Features;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;

/**
 * The model of this repository with the real library. Skipped without the library for this computer, see
 * radar-core/build.gradle. What was found in real pictures is in models/MODEL_CARD.md.
 */
public class RealModelTest {
    private static final ModelFile.Assets ASSETS = path -> new FileInputStream(new File("../models/assets", path));
    /** ONNX Runtime ends Java when an older one is loaded, and some versions of Java bring it with them. */
    private static final int RUNTIME_DLL = 14 << 16 | 40;

    private final ModelFile model = ModelFile.inspect(ASSETS, "onnxruntime");

    @Before
    public void onlyWhenItCanRun() throws IOException {
        assertEquals(ModelFile.Status.READY, model.status);
        boolean windows = System.getProperty("os.name", "").startsWith("Windows");
        String natives = "/ai/onnxruntime/native/" + (windows ? "win" : "linux") + "-x64/"
                + (windows ? "onnxruntime.dll" : "libonnxruntime.so");
        assumeTrue("no library for this computer", getClass().getResource(natives) != null);
        assumeTrue("the library may report", "1".equals(System.getenv("ORT_DISABLE_TELEMETRY")));
        File dll = new File(System.getProperty("java.home"), "bin/msvcp140.dll");
        assumeTrue("this Java has an old " + dll.getName(), !dll.exists() || version(dll) >= RUNTIME_DLL);
    }

    /** Main and second number of the file version of a Windows program. */
    private static int version(File f) throws IOException {
        byte[] b = new byte[(int) f.length()];
        try (RandomAccessFile in = new RandomAccessFile(f, "r")) {
            in.readFully(b);
        }
        for (int i = 0; i + 12 < b.length; i += 4) {
            if (number(b, i) == 0xFEEF04BD) return number(b, i + 8);
        }
        return 0;
    }

    private static int number(byte[] b, int at) {
        return b[at] & 0xFF | (b[at + 1] & 0xFF) << 8 | (b[at + 2] & 0xFF) << 16 | b[at + 3] << 24;
    }

    private static Detector open(ModelFile m, Way way, int width, int height) throws Exception {
        return DetectorRuntime.installed().open(ASSETS, m, way, width, height);
    }

    /** For the strips of the recorder. */
    Detector open(Way way) {
        try {
            return open(model, way, WideView.W, WideView.H);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    public void opensAndAnswersInEachShape() throws Exception {
        assertEquals(80, model.labels.size());
        Detection[] out = Detection.array(Engine.MAX_RAW);
        for (int[] size : new int[][]{{WideView.W, WideView.H}, {Engine.PLAIN_W, Engine.PLAIN_H}, {416, 416}, {320, 192}}) {
            int w = size[0];
            int h = size[1];
            try (Detector d = open(model, Way.SAFE, w, h)) {
                assertEquals(w, d.inputWidth());
                assertEquals(h, d.inputHeight());
                assertTrue(d.keepsShape());
                assertEquals("cpu2", d.way());
                byte[] rgb = new byte[w * h * 3];
                Arrays.fill(rgb, (byte) 114);
                assertEquals("nothing in a grey picture", 0, d.detect(rgb, w, h, out));
                assertEquals("lower than the input", 0, d.detect(rgb, w, h * 3 / 4, out));
            }
        }
        assertThrows(DetectorException.class, () -> open(model, Way.SAFE, 480, 270));
    }

    /**
     * RADAR_ORIGINAL names a folder with the file of its makers, together with a model.properties for it. In its one size
     * it must say the same as ours, and RADAR_PICTURES as in {@link #ownPictures}.
     */
    @Test
    public void saysTheSameAsTheOriginal() throws Exception {
        String original = System.getenv("RADAR_ORIGINAL");
        String folder = System.getenv("RADAR_PICTURES");
        assumeTrue(original != null && !original.isEmpty() && folder != null && !folder.isEmpty());
        ModelFile.Assets files = path -> new FileInputStream(new File(original, new File(path).getName()));
        ModelFile old = ModelFile.inspect(files, "onnxruntime");
        assertEquals(ModelFile.Status.READY, old.status);
        Detection[] a = Detection.array(Engine.MAX_RAW);
        Detection[] b = Detection.array(Engine.MAX_RAW);
        int found = 0;
        try (Detector one = DetectorRuntime.installed().open(files, old, Way.SAFE, 480, 160);
                Detector two = open(model, Way.SAFE, 416, 416)) {
            assertEquals("its size is fixed", 416, one.inputHeight());
            byte[] rgb = new byte[416 * 416 * 3];
            for (File f : pictures(folder)) {
                new Ppm(f).rgb(rgb, 416, 416);
                int n = one.detect(rgb, 416, 416, a);
                assertEquals(f.getName(), n, two.detect(rgb, 416, 416, b));
                found += n;
                for (int i = 0; i < n; i++) {
                    assertEquals(a[i].label, b[i].label);
                    assertEquals(a[i].score, b[i].score, 0);
                    assertEquals(a[i].left, b[i].left, 0);
                    assertEquals(a[i].bottom, b[i].bottom, 0);
                }
            }
        }
        System.out.println("the same answers: " + found);
    }

    private static File[] pictures(String folder) {
        File[] files = new File(folder).listFiles((d, name) -> name.endsWith(".ppm"));
        assertTrue(folder, files != null && files.length > 0);
        Arrays.sort(files);
        return files;
    }

    /** Shows what the app would find in your own pictures: RADAR_PICTURES names a folder with PPM files (P6), RADAR_SCORE the least score. */
    @Test
    public void ownPictures() throws Exception {
        String folder = System.getenv("RADAR_PICTURES");
        assumeTrue(folder != null && !folder.isEmpty());
        for (File f : pictures(folder)) System.out.println(f.getName() + ": " + look(new Ppm(f), view(f.getName())));
    }

    /** A file with the name front-, rear-, left- or right- at its start is a view of the recorder, which is made straight. */
    private static Place view(String name) {
        for (Place p : Place.values()) {
            if (WideView.of(p) != null && name.startsWith(p.name().toLowerCase(Locale.ROOT) + "-")) return p;
        }
        return null;
    }

    /** The same way as in the app: engine, model, tracker and scene, with three equal pictures. */
    private String look(RawFrame picture, Place wide) {
        ArrayDeque<Runnable> work = new ArrayDeque<>();
        long[] now = {0};
        Throwable[] fault = {null};
        Engine e = new Engine(work::add, () -> now[0], new Engine.Listener() {
            @Override
            public void onChange() {
            }

            @Override
            public void onFault(String tag, Throwable t) {
                fault[0] = t;
            }
        }, Features.create());
        String score = System.getenv("RADAR_SCORE");
        if (score != null && !score.isEmpty()) e.tune(Float.parseFloat(score), EnumSet.allOf(FeatureId.class));
        SourceConfig c = new SourceConfig(wide == null ? "cam:1" : "rec:" + wide);
        c.place = wide == null ? Place.FRONT : wide;
        c.checked = true;
        e.sources(Collections.singletonList(c));
        e.state(c.id, SourceState.RUNNING);
        e.detector(model.labels, () -> DetectorRuntime.installed().open(ASSETS, model, Way.SAFE, e.firstWidth(), e.firstHeight()));
        while (!work.isEmpty()) work.poll().run();
        for (int i = 0; i < 4; i++) {
            now[0] += 750;
            e.offer(c.id, picture);
            while (!work.isEmpty()) work.poll().run();
        }
        assertNull(fault[0]);
        Scene s = new Scene();
        e.scene(c.id).copyTo(s);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.count; i++) {
            b.append(s.kinds[i]).append(String.format(" [%.3f %.3f %.3f %.3f] ", s.boxes[i * 4], s.boxes[i * 4 + 1],
                    s.boxes[i * 4 + 2], s.boxes[i * 4 + 3]));
        }
        e.close();
        while (!work.isEmpty()) work.poll().run();
        return b.length() == 0 ? "nothing" : b.toString();
    }

    private static final class Ppm implements RawFrame {
        private final int width;
        private final int height;
        private final byte[] pixels;

        Ppm(File f) throws IOException {
            try (InputStream in = new FileInputStream(f)) {
                if (!"P6".equals(word(in))) throw new IOException(f + " is not a PPM file");
                width = Integer.parseInt(word(in));
                height = Integer.parseInt(word(in));
                word(in);
                ByteArrayOutputStream all = new ByteArrayOutputStream();
                byte[] part = new byte[65536];
                for (int n; (n = in.read(part)) > 0; ) all.write(part, 0, n);
                pixels = all.toByteArray();
            }
        }

        private static String word(InputStream in) throws IOException {
            StringBuilder b = new StringBuilder();
            for (int c; (c = in.read()) > ' '; ) b.append((char) c);
            return b.toString();
        }

        @Override
        public int width() {
            return width;
        }

        @Override
        public int height() {
            return height;
        }

        private int at(int x, int y, int w, int h) {
            return ((int) ((2L * y + 1) * height / (2L * h)) * width + (int) ((2L * x + 1) * width / (2L * w))) * 3;
        }

        @Override
        public void rgb(byte[] out, int w, int h) {
            for (int y = 0, to = 0; y < h; y++) {
                for (int x = 0; x < w; x++, to += 3) System.arraycopy(pixels, at(x, y, w, h), out, to, 3);
            }
        }

        @Override
        public void grey(byte[] out, int w, int h) {
            for (int y = 0, to = 0; y < h; y++) {
                for (int x = 0; x < w; x++) out[to++] = pixels[at(x, y, w, h) + 1];
            }
        }

        @Override
        public void argb(int[] out, int w, int h) {
            throw new UnsupportedOperationException();
        }
    }
}
