/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.source.RawFrame;

/**
 * Makes the strip of a {@link WideView} straight from the picture of the decoder, without the colour picture in between. For one
 * view; one thread at a time.
 */
public final class DirectMap {
    public DirectMap(WideView view) {
    }

    /**
     * @param strip gets the same as {@link WideView#fill}
     * @return false when it cannot do it for this picture; then the usual way must be taken, and what is in the strip does not count
     */
    public boolean fill(RawFrame frame, byte[] strip) {
        return false;
    }
}
