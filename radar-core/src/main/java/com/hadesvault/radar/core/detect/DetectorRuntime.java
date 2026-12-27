package com.hadesvault.radar.core.detect;

import android.content.res.AssetManager;

/**
 * A library that can run the detection model; ncnn is planned.
 *
 * <p>This version has none, so {@link #installed()} gives null and the app says "Detection is not available".
 * To add one: write a class in this package that implements this interface, and return it from {@link #installed()}.
 * The steps are in models/README.md.
 */
public interface DetectorRuntime {
    /** The value of "runtime" in model.properties, for example "ncnn". */
    String name();

    /**
     * Called on the worker thread; may be slow.
     *
     * @param model its status is READY, so its files are complete and unchanged
     */
    Detector open(AssetManager assets, ModelFile model) throws DetectorException;

    /** The runtime of this build, or null when there is none. */
    static DetectorRuntime installed() {
        return null;
    }
}
