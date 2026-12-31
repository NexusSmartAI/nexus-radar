/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.widget.FrameLayout;

import com.hadesvault.radar.core.RadarState;

/** Something that takes the whole room of the cameras page for a while. It opens and closes again with that page. */
interface Inner {
    void open(FrameLayout holder);

    void close();

    void show(RadarState state);

    /** @return true when it went one step back by itself */
    default boolean back() {
        return false;
    }

    /** The answer to a question of Android, for example about a permission or a folder. It can come before this is opened again. */
    default void answered() {
    }
}
