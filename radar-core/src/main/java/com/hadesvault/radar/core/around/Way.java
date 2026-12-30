/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

/** How a thing moves over the ground. Without the own speed that is never known. */
public enum Way {
    UNKNOWN, STANDING,
    /** The way that the own car drives. */
    SAME,
    ONCOMING,
    /** Across the own way. */
    CROSSING
}
