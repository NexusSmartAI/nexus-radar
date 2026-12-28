/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.hadesvault.radar.core.source.RawFrame;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class PicturesTest {
    private long now = 1000;
    private int arrived;
    private int color = 7;
    private boolean broken;
    private final Pictures pictures = new Pictures(100, () -> now, () -> arrived++);
    private final RawFrame frame = new RawFrame() {
        @Override
        public int width() {
            return 640;
        }

        @Override
        public int height() {
            return 480;
        }

        @Override
        public void rgb(byte[] out, int width, int height) {
            fail();
        }

        @Override
        public void grey(byte[] out, int width, int height) {
            fail();
        }

        @Override
        public void argb(int[] out, int width, int height) {
            Arrays.fill(out, 0, width * height, color);
            if (broken) throw new IllegalStateException();
        }
    };

    private int read(String id) {
        int[] seen = {-1};
        pictures.read(id, (p, w, h) -> {
            assertEquals(w * h, p.length);
            seen[0] = p[p.length - 1];
        });
        return seen[0];
    }

    @Test
    public void onlyWantedViews() {
        pictures.onPicture("a", frame);
        assertEquals(0, arrived);
        pictures.want(Collections.singletonList("a"), 320, 240);
        pictures.onPicture("b", frame);
        assertEquals(0, arrived);
        pictures.onPicture("a", frame);
        assertEquals(7, read("a"));
        assertEquals(-1, read("b"));
        pictures.want(Collections.<String>emptyList(), 320, 240);
        assertEquals(-1, read("a"));
    }

    @Test
    public void rateIsLimited() {
        pictures.want(Collections.singletonList("a"), 320, 240);
        pictures.onPicture("a", frame);
        color = 8;
        now += 99;
        pictures.onPicture("a", frame);
        assertEquals(7, read("a"));
        now += 1;
        pictures.onPicture("a", frame);
        assertEquals(8, read("a"));
        assertEquals(2, arrived);
    }

    @Test
    public void oldPictureIsNeverShown() {
        pictures.want(Collections.singletonList("a"), 320, 240);
        pictures.onPicture("a", frame);
        now += Pictures.TOO_OLD_MS;
        assertEquals(7, read("a"));
        now++;
        assertEquals(-1, read("a"));
        pictures.onPicture("a", frame);
        assertEquals(7, read("a"));
    }

    @Test
    public void halfPictureIsNeverShown() {
        pictures.want(Collections.singletonList("a"), 320, 240);
        pictures.onPicture("a", frame);
        now += 100;
        broken = true;
        try {
            pictures.onPicture("a", frame);
            fail();
        } catch (IllegalStateException expected) {
            assertEquals(-1, read("a"));
        }
    }

    @Test
    public void keepsPicturesWhenTheRoomChanges() {
        pictures.want(Collections.singletonList("a"), 320, 240);
        pictures.onPicture("a", frame);
        pictures.want(Arrays.asList("a", "b"), 160, 120);
        assertEquals(7, read("a"));
    }

    @Test
    public void sizes() {
        assertEquals(320L << 32 | 240, Pictures.size(640, 480, 300, 400));
        assertEquals(160L << 32 | 120, Pictures.size(640, 480, 20, 20));
        assertEquals(640L << 32 | 360, Pictures.size(1920, 1080, 1900, 1100));
        assertEquals(0, Pictures.size(0, 480, 300, 300));
        assertEquals(0, Pictures.size(640, 480, 0, 300));
        assertTrue((int) Pictures.size(1, 100000, 2000, 2000) <= 1280);
        assertFalse((int) Pictures.size(100000, 1, 2000, 2000) < 1);
    }
}
