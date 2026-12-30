/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

/** An object detection model that is ready to run. Used by one thread only. */
public interface Detector extends AutoCloseable {
    /** Widest picture that it takes. */
    int inputWidth();

    /** Highest picture that it takes. */
    int inputHeight();

    /**
     * How the picture is made smaller. True: it keeps its shape, so that it may be narrower or lower than the input; the
     * detector fills up the rest. False: it is stretched to the whole input. It has to be as in the training of the model.
     */
    default boolean keepsShape() {
        return false;
    }

    /**
     * The shape that fits the pictures best. A detector that can change its input does it before it returns; the sizes
     * above are valid afterwards.
     */
    default void shape(int width, int height) throws DetectorException {
    }

    /** Threads that work during a picture. */
    default int threads() {
        return 1;
    }

    /** Whether it may do something now that takes a moment, for example measure itself. Before each picture. */
    default void calm(boolean now) {
    }

    /** How it runs, for the numbers of the performance. */
    default String way() {
        return "";
    }

    /**
     * @param rgb    width * height * 3 bytes from index 0, row by row, red first, values 0 to 255. Reused after the call
     * @param width  as the engine has made the picture, see {@link #keepsShape()}
     * @param out    filled from index 0; boxes are shares of this picture. Reused after the call
     * @return how many entries of out are valid
     */
    int detect(byte[] rgb, int width, int height, Detection[] out) throws DetectorException;

    @Override
    void close();
}
