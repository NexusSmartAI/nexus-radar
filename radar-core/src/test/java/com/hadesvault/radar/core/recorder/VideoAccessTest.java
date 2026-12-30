/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

/** Each Android from 8 to 16 has its own way to allow the videos. */
public class VideoAccessTest {
    private static final String OLD = "android.permission.READ_EXTERNAL_STORAGE";
    private static final String VIDEO = "android.permission.READ_MEDIA_VIDEO";
    private static final String PICKED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED";

    private static VideoAccess with(int sdk, String... granted) {
        Set<String> all = new HashSet<>(Arrays.asList(granted));
        return VideoAccess.of(sdk, all::contains);
    }

    @Test
    public void asksForTheRightOne() {
        for (int sdk = 26; sdk <= 32; sdk++) assertArrayEquals(new String[]{OLD}, VideoAccess.question(sdk));
        assertArrayEquals(new String[]{VIDEO}, VideoAccess.question(33));
        for (int sdk = 34; sdk <= 36; sdk++) assertArrayEquals(new String[]{PICKED, VIDEO}, VideoAccess.question(sdk));
        for (int sdk = 26; sdk <= 36; sdk++) {
            String[] q = VideoAccess.question(sdk);
            assertEquals("the answer to the last one decides", VideoAccess.needed(sdk), q[q.length - 1]);
        }
    }

    @Test
    public void nothingIsAllowedByItself() {
        for (int sdk = 26; sdk <= 36; sdk++) assertEquals("" + sdk, VideoAccess.NONE, with(sdk));
        assertEquals("the old one is of no use any more", VideoAccess.NONE, with(33, OLD));
        assertEquals("the new one does not exist yet", VideoAccess.NONE, with(32, VIDEO));
    }

    @Test
    public void pickedVideosAreNotAll() {
        assertEquals(VideoAccess.SOME, with(34, PICKED));
        assertEquals(VideoAccess.SOME, with(36, PICKED));
        assertEquals(VideoAccess.ALL, with(34, PICKED, VIDEO));
        assertEquals(VideoAccess.ALL, with(33, VIDEO));
        assertEquals(VideoAccess.ALL, with(28, OLD));
    }
}
