/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.road.RoadWatch;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

/** What to show for one source. Does not change, except for the scene behind {@link #scene}. */
public final class SourceView {
    /** Read only. */
    public final SourceConfig config;
    public final SourceState state;
    /** RUNNING: the picture is live. Never show an old picture as a live one. */
    public final StallWatch.State flow;
    public final Banner banner;
    /** Read it with copyTo, and only while banner.live(). */
    public final Scene scene;
    /** Has the newest lines of the lane; null when nobody looks for them in this view. */
    public final RoadWatch road;
    /** When the last look at it gave an answer, on the clock of the engine; 0 for never. */
    public final long answeredMs;

    SourceView(SourceConfig config, SourceState state, StallWatch.State flow, Banner banner, Scene scene) {
        this(config, state, flow, banner, scene, null, 0);
    }

    SourceView(SourceConfig config, SourceState state, StallWatch.State flow, Banner banner, Scene scene, RoadWatch road, long answeredMs) {
        this.config = config;
        this.state = state;
        this.flow = flow;
        this.banner = banner;
        this.scene = scene;
        this.road = road;
        this.answeredMs = answeredMs;
    }

    public boolean live() {
        return state == SourceState.RUNNING && flow != StallWatch.State.NO_FRAMES
                && flow != StallWatch.State.FROZEN && flow != StallWatch.State.STARTING;
    }
}
