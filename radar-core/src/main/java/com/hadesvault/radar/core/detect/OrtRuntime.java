/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import android.system.ErrnoException;
import android.system.Os;

import java.io.ByteArrayOutputStream;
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
    /** The rest of the processor is for the pictures and for other apps. */
    private static final int THREADS = 2;
    private static final int MAX_SIDE = 1024;
    private static final float PADDING = 114;

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public Detector open(ModelFile.Assets assets, ModelFile model) throws DetectorException {
        try {
            forbidReports();
            if (model.files.size() != 1) throw new DetectorException("one file expected");
            byte[] bytes = read(assets, model.files.get(0));
            OrtEnvironment env = OrtEnvironment.getEnvironment();
            env.setTelemetry(false);
            OrtSession session;
            try (OrtSession.SessionOptions o = new OrtSession.SessionOptions()) {
                o.setIntraOpNumThreads(THREADS);
                o.setInterOpNumThreads(1);
                o.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
                // Waiting threads sleep instead of using up the processor.
                o.addConfigEntry("session.intra_op.allow_spinning", "0");
                // Without any other provider everything runs on the processor. NNAPI drivers of players are not trusted.
                session = env.createSession(bytes, o);
            }
            try {
                return new Yolox(env, session, model);
            } catch (OrtException | DetectorException | RuntimeException e) {
                closeQuietly(session);
                throw e;
            }
        } catch (OrtException | IOException e) {
            throw new DetectorException("open", e);
        }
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

    private static byte[] read(ModelFile.Assets assets, String path) throws IOException {
        try (InputStream in = assets.open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[64 * 1024];
            for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
            return out.toByteArray();
        }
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

        Yolox(OrtEnvironment env, OrtSession session, ModelFile model) throws OrtException, DetectorException {
            this.session = session;
            keepsShape = model.keepsShape;
            Map.Entry<String, NodeInfo> in = only(session.getInputInfo());
            Map.Entry<String, NodeInfo> out = only(session.getOutputInfo());
            long[] inShape = shape(in.getValue());
            long[] outShape = shape(out.getValue());
            if (inShape.length != 4 || inShape[0] != 1 || inShape[1] != 3 || !side(inShape[2]) || !side(inShape[3])) {
                throw new DetectorException("input shape");
            }
            height = (int) inShape[2];
            width = (int) inShape[3];
            int classes = model.labels.size();
            output = new YoloxOutput(width, height, classes);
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

        private static boolean side(long s) {
            return s >= 32 && s <= MAX_SIDE && s % 32 == 0;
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
