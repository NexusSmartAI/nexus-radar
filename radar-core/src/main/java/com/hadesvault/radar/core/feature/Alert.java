/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.detect.Kind;

/** The one alert that is shown now. NONE means "nothing to report" and never "the way is clear". */
public final class Alert {
    public static final Alert NONE = new Alert(AlertLevel.NONE, null, null, null);

    public final AlertLevel level;
    /** Null with NONE. */
    public final FeatureId feature;
    /** Null with NONE. */
    public final String sourceId;
    /** Null when unknown. */
    public final Kind kind;

    public Alert(AlertLevel level, FeatureId feature, String sourceId, Kind kind) {
        this.level = level;
        this.feature = feature;
        this.sourceId = sourceId;
        this.kind = kind;
    }
}
