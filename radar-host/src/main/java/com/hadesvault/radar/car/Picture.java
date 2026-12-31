/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/** A picture that is made once and then only copied: a bitmap on Android, in tests something else. See {@link Pen#picture}. */
interface Picture {
    /** What it takes of the memory. */
    int bytes();
}
