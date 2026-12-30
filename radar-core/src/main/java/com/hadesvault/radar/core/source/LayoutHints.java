/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/** The one place that knows which {@link LayoutHint} there is. */
public final class LayoutHints {
    private LayoutHints() {
    }

    /** @return a new one, or null: the owner answers without a proposal */
    public static LayoutHint make() {
        return null;
    }
}
