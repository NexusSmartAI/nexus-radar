/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.source.SourceConfig;

/**
 * One feature. One object serves all sources, so keep memory of earlier pictures per source ID.
 * All calls except {@link #id()}, {@link #onTick()}, {@link #linesReady} and {@link #waitsFor} come from the worker thread.
 */
public interface Feature {
    FeatureId id();

    /**
     * Looks at one picture and says what it means. It is called only when the switch, the view and the speed fit.
     * Hints of the last call for the same source are replaced, so no call to out means that nothing is there to report.
     */
    void look(Sight sight, Hints out);

    /** Forget everything about this source: it is new, was changed, or there was a pause. */
    default void reset(String sourceId) {
    }

    /** true: called about four times a second for each source, also without a picture, instead of once per picture. */
    default boolean onTick() {
        return false;
    }

    /** Whether the user has drawn the lines this feature needs. Must depend on s only. Any thread. */
    default boolean linesReady(SourceConfig s) {
        return true;
    }

    /** Whether it can do nothing with this source while places in metres are off. Must depend on s only. Any thread. */
    default boolean needsPlaces(SourceConfig s) {
        return false;
    }

    /** Whether it can do anything with this source at this speed. Only for one whose sources differ; else FeatureId says it. Any thread. */
    default boolean worksAt(SourceConfig s, float kmh) {
        return true;
    }

    /** What the picture itself must show before the feature can do anything, or NONE. Any thread. */
    default Reason waitsFor() {
        return Reason.NONE;
    }
}
