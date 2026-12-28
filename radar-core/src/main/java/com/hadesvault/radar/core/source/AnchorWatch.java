/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import java.nio.ByteBuffer;

/**
 * Looks at the fixed place of one screen part. With a saved print it says whether the 360 picture is still shown; without
 * one, during the set-up, it learns the print. Screen thread only, except for {@link #learned}.
 */
final class AnchorWatch {
    /** So long the place must stay the same before its print is used. */
    static final long LEARN_MS = 1000;

    private final PartFrame frame = new PartFrame();
    private final byte[] sample = new byte[Anchor.W * Anchor.H];
    private SourceConfig config;
    private SourceConfig area;
    private byte[] known;
    private byte[] first;
    private long firstMs;
    private volatile String learned;

    /** @param picture the whole screen. @return false when the saved print does not fit */
    boolean look(ByteBuffer picture, int row, int pixel, int width, int height, SourceConfig c, long now) {
        if (c != config) {
            config = c;
            area = c.anchorArea();
            known = Anchor.read(c.anchor);
        }
        frame.set(picture, row, pixel, width, height, area);
        try {
            frame.grey(sample, Anchor.W, Anchor.H);
        } finally {
            frame.end();
        }
        byte[] print = Anchor.print(sample);
        if (known != null) return Anchor.fits(known, print);
        if (!Anchor.clear(print)) {
            first = null;
        } else if (first == null || !Anchor.fits(first, print)) {
            first = print;
            firstMs = now;
        }
        learned = first != null && now - firstMs >= LEARN_MS ? Anchor.write(first) : null;
        return true;
    }

    /** Any thread. The print for SourceConfig.anchor; null while the place is even or changes. */
    String learned() {
        return learned;
    }
}
