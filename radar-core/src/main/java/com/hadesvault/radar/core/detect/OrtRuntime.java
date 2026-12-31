/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import android.system.ErrnoException;
import android.system.Os;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxJavaType;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;

/**
 * Runs a YOLOX model with ONNX Runtime, on the processor only. The library can report its use to its maker. Radar promises
 * that nothing is reported, so that part is switched off in four ways: its start-up class and the internet permission are
 * taken out of the manifest, and here the variable that stops it before the library is loaded, and its own switch.
 */
final class OrtRuntime implements DetectorRuntime {
    static final String NAME = "onnxruntime";
    /** See "Disabling Telemetry" in the Privacy.md of ONNX Runtime. */
    static final String NO_REPORTS = "ORT_DISABLE_TELEMETRY";
    /** Names of the free sizes in the file, see training/radar_train/free_shape.py. */
    private static final String HEIGHT = "height", WIDTH = "width";
    /** The network halves its picture five times. */
    private static final int STEP = 32;
    private static final int MAX_SIDE = 1024;
    private static final float PADDING = 114;

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public Detector open(ModelFile.Assets assets, ModelFile model, Way way, int width, int height)
            throws DetectorException {
        if (!side(width) || !side(height)) throw new DetectorException("size");
        try {
            forbidReports();
            if (model.files.size() != 1) throw new DetectorException("one file expected");
            // Memory outside of the Java heap, so the library reads it where it is.
            ByteBuffer bytes = read(assets, model.files.get(0));
            OrtEnvironment env = OrtEnvironment.getEnvironment();
            env.setTelemetry(false);
            OrtSession session;
            try (OrtSession.SessionOptions o = options(way, width, height)) {
                session = env.createSession(bytes, o);
            }
            try {
                return new Yolox(env, session, model, way, width, height);
            } catch (OrtException | DetectorException | RuntimeException e) {
                closeQuietly(session);
                throw e;
            }
        } catch (OrtException | IOException e) {
            throw new DetectorException("open", e);
        }
    }

    private static OrtSession.SessionOptions options(Way way, int width, int height) throws OrtException {
        OrtSession.SessionOptions o = new OrtSession.SessionOptions();
        try {
            // With fixed sizes the memory is planned once, and XNNPACK can take over the steps of the network at all.
            o.setSymbolicDimensionValue(HEIGHT, height);
            o.setSymbolicDimensionValue(WIDTH, width);
            boolean own = way.kernels.equals(Way.XNNPACK);
            // XNNPACK has threads of its own; two groups of threads would only disturb each other, if a trial does not show else.
            o.setIntraOpNumThreads(own ? way.outside : way.threads);
            o.setInterOpNumThreads(1);
            o.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
            o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            o.setMemoryPatternOptimization(true);
            // Waiting threads sleep instead of using up the processor.
            o.addConfigEntry("session.intra_op.allow_spinning", "0");
            // The weights get just the memory that they need, not a share of a pool that grows in big steps.
            o.addConfigEntry("session.use_device_allocator_for_initializers", "1");
            // Nothing else than the processor is used. NNAPI drivers of players are not trusted.
            if (own) o.addXnnpack(Collections.singletonMap("intra_op_num_threads", String.valueOf(way.threads)));
            return o;
        } catch (OrtException | RuntimeException e) {
            o.close();
            throw e;
        }
    }

    private static boolean side(long s) {
        return s >= STEP && s <= MAX_SIDE && s % STEP == 0;
    }

    /** Must come before the first use of any class of the library. */
    private static void forbidReports() throws DetectorException {
        if ("1".equals(System.getenv(NO_REPORTS))) return;
        try {
            Os.setenv(NO_REPORTS, "1", true);
        } catch (ErrnoException e) {
            throw new DetectorException("setenv", e);
        }
        if (!"1".equals(System.getenv(NO_REPORTS))) throw new DetectorException("reports are not switched off");
    }

    private static ByteBuffer read(ModelFile.Assets assets, String path) throws IOException {
        byte[] part = new byte[64 * 1024];
        int size = 0;
        // The size is not known before for a compressed file, so it is read twice.
        try (InputStream in = assets.open(path)) {
            for (int n; (n = in.read(part)) > 0; ) size += n;
        }
        ByteBuffer out = ByteBuffer.allocateDirect(size);
        try (InputStream in = assets.open(path)) {
            for (int n; (n = in.read(part)) > 0; ) {
                if (n > out.remaining()) throw new IOException("size has changed");
                out.put(part, 0, n);
            }
        }
        out.flip();
        return out;
    }

    private static void closeQuietly(OrtSession s) {
        try {
            s.close();
        } catch (OrtException e) {
            // Nothing is left to do with it.
        }
    }

    /** Input: 1 x 3 x height x width, blue first, 0 to 255 without scaling, as this model was trained. */
    private static final class Yolox implements Detector {
        private final OrtSession session;
        private final Way way;
        private final int width;
        private final int height;
        private final boolean keepsShape;
        private final YoloxOutput output;
        // Both tensors use the memory of these buffers, so nothing is allocated for a picture here.
        private final FloatBuffer input;
        private final FloatBuffer answer;
        private final OnnxTensor inputTensor;
        private final OnnxTensor answerTensor;
        private final Map<String, OnnxTensor> inputs;
        private final Map<String, OnnxTensor> outputs;
        private final float[] line;

        Yolox(OrtEnvironment env, OrtSession session, ModelFile model, Way way, int wantedWidth, int wantedHeight)
                throws OrtException, DetectorException {
            this.session = session;
            this.way = way;
            keepsShape = model.keepsShape;
            Map.Entry<String, NodeInfo> in = only(session.getInputInfo());
            Map.Entry<String, NodeInfo> out = only(session.getOutputInfo());
            long[] inShape = shape(in.getValue());
            long[] outShape = shape(out.getValue());
            if (inShape.length != 4 || inShape[0] != 1 || inShape[1] != 3 || !sizeFits(inShape, 2, wantedHeight) || !sizeFits(inShape, 3, wantedWidth)) {
                throw new DetectorException("input shape");
            }
            height = (int) inShape[2];
            width = (int) inShape[3];
            int classes = model.labels.size();
            output = new YoloxOutput(width, height, model.labels);
            if (outShape.length == 3 && outShape[1] < 0) outShape[1] = output.lines;
            if (!Arrays.equals(outShape, new long[]{1, output.lines, 5 + classes})) {
                throw new DetectorException("output shape");
            }
            input = floats(3 * width * height);
            answer = floats(output.lines * (5 + classes));
            line = new float[width];
            inputTensor = OnnxTensor.createTensor(env, input, inShape);
            answerTensor = OnnxTensor.createTensor(env, answer, outShape);
            inputs = Collections.singletonMap(in.getKey(), inputTensor);
            outputs = Collections.singletonMap(out.getKey(), answerTensor);
        }

        private static FloatBuffer floats(int size) {
            return ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        }

        private static Map.Entry<String, NodeInfo> only(Map<String, NodeInfo> all) throws DetectorException {
            if (all.size() != 1) throw new DetectorException("one input and one output expected");
            return all.entrySet().iterator().next();
        }

        private static long[] shape(NodeInfo n) throws DetectorException {
            if (!(n.getInfo() instanceof TensorInfo)) throw new DetectorException("tensor expected");
            TensorInfo t = (TensorInfo) n.getInfo();
            if (t.type != OnnxJavaType.FLOAT) throw new DetectorException("float expected");
            return t.getShape();
        }

        /** A free size gets the wanted value; a fixed one stays. */
        private static boolean sizeFits(long[] shape, int at, int wanted) {
            if (shape[at] < 0) shape[at] = wanted;
            return side(shape[at]);
        }

        @Override
        public String way() {
            return way.toString();
        }

        @Override
        public int threads() {
            return way.threads;
        }

        @Override
        public int inputWidth() {
            return width;
        }

        @Override
        public int inputHeight() {
            return height;
        }

        @Override
        public boolean keepsShape() {
            return keepsShape;
        }

        @Override
        public int detect(byte[] rgb, int w, int h, Detection[] out) throws DetectorException {
            if (w < 1 || h < 1 || w > width || h > height || rgb.length < w * h * 3) throw new DetectorException("picture");
            for (int colour = 0; colour < 3; colour++) fill(rgb, w, h, colour);
            try (OrtSession.Result r = session.run(inputs, outputs)) {
                return output.read(answer, w, h, out);
            } catch (OrtException e) {
                throw new DetectorException("run", e);
            }
        }

        /** One of the three planes: 0 blue, 1 green, 2 red. The picture is at the upper left, the rest is grey. */
        private void fill(byte[] rgb, int w, int h, int colour) {
            input.position(colour * width * height);
            Arrays.fill(line, PADDING);
            for (int y = 0; y < height; y++) {
                if (y == h) Arrays.fill(line, PADDING);
                if (y < h) {
                    int at = y * w * 3 + 2 - colour;
                    for (int x = 0; x < w; x++, at += 3) line[x] = rgb[at] & 0xFF;
                }
                input.put(line);
            }
            input.rewind();
        }

        @Override
        public void close() {
            inputTensor.close();
            answerTensor.close();
            closeQuietly(session);
        }
    }
}
