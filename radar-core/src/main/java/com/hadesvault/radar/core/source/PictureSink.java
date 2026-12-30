/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/**
 * Takes pictures to show them: an app screen, the widget, the live panel, the floating window. All get them from the one
 * open camera. Register it with Radar.addSink, and remove it as soon as it is not visible.
 */
public interface PictureSink {
    /**
     * Thread of the source; several sources can call at the same time. Copy what you need at once and return: skip the
     * picture if your last one is not drawn yet or came a moment ago.
     */
    void onPicture(String sourceId, RawFrame frame);

    /** True for one that reads big pictures: it gets each picture after the detection has taken its small one. Any thread. */
    default boolean last() {
        return false;
    }
}
