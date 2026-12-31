/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.StallWatch;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.road.RoadMarks;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

/** Everything a feature may use for one call. Reused; keep nothing of it after the call. */
public final class Sight {
    /** Size of the grey picture for the plain features. */
    public static final int GREY_W = 320;
    public static final int GREY_H = 180;

    public SourceConfig source;
    public SourceState state;
    public StallWatch.State flow;
    public Motion motion = Motion.UNKNOWN;
    /** The car drives backwards, as it says itself or as the driver has chosen. */
    public boolean backwards;
    /** Milliseconds since the start of the device. */
    public long now;
    /** Followed objects of this source; null on a tick, and when the detector did not look at this picture. */
    public Tracker objects;
    /** How long an object may be missing, at least Tracker.KEEP_MS; longer when this source is looked at rarely. */
    public long keepMs = Tracker.KEEP_MS;
    /** GREY_W * GREY_H brightness values 0 to 255, upright and row by row; null on a tick. The whole picture is stretched to it. */
    public byte[] grey;
    /** All views come from the video of the recorder, and it gives no pictures now. */
    public boolean blind;
    /** The lines of the own lane; null when nobody looks for them in this view. */
    public RoadMarks road;
}
