/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/** The gate of one view of the recorder for tests of other packages. */
public final class GateRig {
    private final FrameGate gate = new FrameGate(true);

    public boolean due(long now, boolean wanted) {
        return gate.due(now, wanted);
    }

    public void finished(long startMs, long endMs) {
        gate.finished(startMs, endMs, Strain.NONE);
    }
}
