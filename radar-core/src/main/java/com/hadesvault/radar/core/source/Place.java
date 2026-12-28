/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/** Where a source looks. The names are saved in the settings, so do not rename them. */
public enum Place {
    FRONT, REAR, LEFT, RIGHT, TOP, INSIDE;

    /** All views of the surroundings. */
    public static final Place[] OUTSIDE = {FRONT, REAR, LEFT, RIGHT, TOP};
}
