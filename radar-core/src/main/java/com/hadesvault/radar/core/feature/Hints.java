/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.detect.Kind;

/** Takes the findings of one {@link Feature#look} call. */
public interface Hints {
    /**
     * @param kind     what it is, or null when the feature does not know
     * @param objectId Track.id, or any steady number for the same cause; keeps the tones from repeating
     */
    void add(AlertLevel level, Kind kind, int objectId);

    /** The same for what is ordinary and lasts long: a warning without a tone, and a danger with only one until it is over. */
    default void quiet(AlertLevel level, Kind kind, int objectId) {
        add(level, kind, objectId);
    }
}
