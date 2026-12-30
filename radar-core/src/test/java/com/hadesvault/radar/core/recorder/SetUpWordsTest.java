/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import com.hadesvault.radar.core.R;
import com.hadesvault.radar.core.layout.LayoutSession;
import com.hadesvault.radar.core.source.SourceState;

import org.junit.Test;

public class SetUpWordsTest {
    @Test
    public void eachStateHasItsSentence() {
        for (SourceState s : SourceState.values()) {
            for (LayoutSession.State l : LayoutSession.State.values()) assertNotEquals(0, SetUpWords.look(s, null, l));
        }
        assertEquals(R.string.radar_look_ask, SetUpWords.look(SourceState.RUNNING, null, LayoutSession.State.ASK));
        assertEquals(R.string.radar_look_none, SetUpWords.look(SourceState.NOT_RECORDING, null, LayoutSession.State.LOOKING));
        assertEquals(R.string.radar_look_found, SetUpWords.look(SourceState.NOT_RECORDING, null, LayoutSession.State.FOUND));
        assertEquals(R.string.radar_video_index_end,
                SetUpWords.look(SourceState.UNAVAILABLE, VideoKind.MP4_INDEX_AT_END, LayoutSession.State.LOOKING));
        assertEquals(R.string.radar_video_other,
                SetUpWords.look(SourceState.UNAVAILABLE, VideoKind.AVI, LayoutSession.State.LOOKING));
    }

    /** No kind of video is the reason here, so nobody may be told to change it. */
    @Test
    public void aFolderThatAndroidKeepsClosedIsChosenByTheUser() {
        assertEquals(R.string.radar_look_folder, SetUpWords.look(SourceState.UNAVAILABLE, null, LayoutSession.State.LOOKING));
    }

    /** The recording is on, so nobody may be told to switch it on. */
    @Test
    public void aPlayerThatCannotShowTheVideoIsNotTakenForNoVideo() {
        assertEquals(R.string.radar_look_failed, SetUpWords.look(SourceState.FAILED, null, LayoutSession.State.LOOKING));
    }
}
