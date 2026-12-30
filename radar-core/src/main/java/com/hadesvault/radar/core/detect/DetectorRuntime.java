/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

/**
 * A library that can run the detection model; at present ONNX Runtime. Another one needs a class in this package that
 * implements this interface, see models/README.md.
 */
public interface DetectorRuntime {
    /** The value of "runtime" in model.properties. */
    String name();

    /**
     * Called on the worker thread; may be slow.
     *
     * @param model its status is READY, so its files are complete and unchanged
     * @param way   how to use the processor
     * @param width and height: wanted size of the input; a model that allows only one size keeps its own
     */
    Detector open(ModelFile.Assets assets, ModelFile model, Way way, int width, int height) throws DetectorException;

    /** The runtime of this build, or null when there is none. Does not load the library yet. */
    static DetectorRuntime installed() {
        return new OrtRuntime();
    }
}
