/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.detect.Track;

/** How important a thing is whose place in metres is known, see {@link Track#gap}. */
final class InMetres {
    private InMetres() {
    }

    /**
     * @param old what the picture alone says, see {@link AlertRules}
     * @return the level that counts
     */
    static AlertLevel level(Track t, AlertLevel old, Sight s) {
        return old;
    }
}
