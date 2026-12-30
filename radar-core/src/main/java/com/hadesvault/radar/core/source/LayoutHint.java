/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/**
 * Looks at whole pictures of the recorder while the owner is on the page that asks how they are divided, and proposes an
 * answer. The page only shows the proposal; the owner decides. Without one the page works too. See {@link LayoutHints}.
 */
public interface LayoutHint {
    /**
     * One whole picture, some times a second. Thread of the recorder, so it must be quick, and it keeps nothing of the frame.
     *
     * @param nowMs time that only goes on, for the distance between two pictures
     */
    void look(RawFrame whole, long nowMs);

    /**
     * What it is sure of by now, or null. A black part has no place. A side that is only guessed is given as well, because the
     * owner checks each one. Any thread.
     */
    PictureLayout found();
}
