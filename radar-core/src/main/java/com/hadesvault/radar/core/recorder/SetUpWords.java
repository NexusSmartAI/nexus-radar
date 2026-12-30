/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import com.hadesvault.radar.core.R;
import com.hadesvault.radar.core.detect.LensShape;
import com.hadesvault.radar.core.layout.LayoutSession;
import com.hadesvault.radar.core.source.SourceState;

/** Which sentence belongs to the state of a set-up. Says plainly what is not possible. */
public final class SetUpWords {
    private SetUpWords() {
    }

    /** @param refused see {@link LayoutLook#refused} */
    public static int look(SourceState state, VideoKind refused, LayoutSession.State session) {
        switch (state) {
            case RUNNING:
                break;
            case OPENING:
                return R.string.radar_look_open;
            case BLOCKED:
                return R.string.radar_look_blocked;
            case NO_STICK:
                return R.string.radar_look_stick;
            case UNAVAILABLE:
                if (refused != null) return video(refused);
                return R.string.radar_look_folder;
            case FAILED:
                return R.string.radar_look_failed;
            default:
                // What was found before the video ended is still true.
                if (session == LayoutSession.State.LOOKING) return R.string.radar_look_none;
        }
        switch (session) {
            case FOUND:
                return R.string.radar_look_found;
            case ASK:
                return R.string.radar_look_ask;
            case DARK:
                return R.string.radar_look_dark;
            default:
                return R.string.radar_look_wait;
        }
    }

    private static int video(VideoKind kind) {
        if (kind == VideoKind.MP4_INDEX_AT_END) return R.string.radar_video_index_end;
        return kind == VideoKind.MP4_FINISHED ? R.string.radar_video_finished : R.string.radar_video_other;
    }

    /** See {@link LayoutLook#alike}. */
    public static int alike() {
        return R.string.radar_look_alike;
    }

    /** With the sides of the car that no view shows. */
    public static int notWatched() {
        return R.string.radar_look_not_watched;
    }

    public static int lens(LensShape.Kind kind) {
        return kind == LensShape.Kind.NORMAL ? R.string.radar_lens_normal
                : kind == LensShape.Kind.WIDE ? R.string.radar_lens_wide : R.string.radar_lens_fisheye;
    }
}
