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
     * @param rgb    width * height * 3 bytes from index 0, row by row, red first, values 0 to 255. Reused after the call
     * @param width  as the engine has made the picture, see {@link #keepsShape()}
     * @param out    filled from index 0; boxes are shares of this picture. Reused after the call
     * @return how many entries of out are valid
     */
    int detect(byte[] rgb, int width, int height, Detection[] out) throws DetectorException;

    @Override
    void close();
}
