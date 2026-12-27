package com.hadesvault.radar.core.detect;

/** The model could not be opened or did not give an answer. */
public final class DetectorException extends Exception {
    private static final long serialVersionUID = 1L;

    public DetectorException(String message) {
        super(message);
    }

    public DetectorException(String message, Throwable cause) {
        super(message, cause);
    }
}
