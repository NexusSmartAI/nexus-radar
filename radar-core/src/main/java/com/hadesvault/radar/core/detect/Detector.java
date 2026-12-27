package com.hadesvault.radar.core.detect;

/** An object detection model that is ready to run. Used by one thread only. */
public interface Detector extends AutoCloseable {
    int inputWidth();

    int inputHeight();

    /**
     * @param rgb inputWidth * inputHeight * 3 bytes, row by row, red first, values 0 to 255. Reused after the call.
     * @param out filled from index 0. Reused after the call.
     * @return how many entries of out are valid
     */
    int detect(byte[] rgb, Detection[] out) throws DetectorException;

    @Override
    void close();
}
