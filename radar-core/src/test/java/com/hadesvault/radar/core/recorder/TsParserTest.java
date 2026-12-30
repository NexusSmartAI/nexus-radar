/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class TsParserTest {
    private final List<byte[]> units = new ArrayList<>();
    private final List<Long> times = new ArrayList<>();
    private final StringBuilder kinds = new StringBuilder();
    private final TsParser parser = new TsParser((data, length, pts, key) -> {
        units.add(Arrays.copyOf(data, length));
        times.add(pts);
        kinds.append(key ? 'K' : 'p');
    });

    private static boolean endsWith(byte[] all, byte[] end) {
        return all.length >= end.length && Arrays.equals(Arrays.copyOfRange(all, all.length - end.length, all.length), end);
    }

    @Test
    public void anyPieceSizeGivesTheSamePictures() {
        FakeVideo v = new FakeVideo().tables().settings(1920, 1080, 0);
        byte[] a = v.picture(true, 0, 5000);
        byte[] b = v.picture(false, 4050, 169);
        v.noLength = true;
        byte[] c = v.picture(false, 0x1_2345_6789L, 70_000);
        for (int piece : new int[]{1, 7, 187, 188, 189, 1000, 16384, 1 << 20}) {
            units.clear();
            times.clear();
            kinds.setLength(0);
            parser.reset();
            byte[] all = v.bytes();
            for (int i = 0; i < all.length; i += piece) parser.feed(all, i, Math.min(piece, all.length - i));
            assertEquals("piece " + piece, "Kpp", kinds.toString());
            assertTrue(endsWith(units.get(0), a));
            assertArrayEquals(b, units.get(1));
            assertArrayEquals(c, units.get(2));
            assertEquals(Arrays.asList(0L, 4050L, 0x1_2345_6789L), times);
        }
        assertArrayEquals(FakeVideo.sps(1920, 1080), parser.sps());
        assertArrayEquals(FakeVideo.PPS, parser.pps());
        // The settings came in front of their picture.
        assertTrue(units.get(0).length > a.length + 20);
    }

    @Test
    public void aPictureIsCompleteWithoutWaitingForTheNextOne() {
        for (int size : new int[]{100, 5000, 70_000}) {
            for (boolean noLength : new boolean[]{false, true}) {
                if (!noLength && size > 65_000) continue;
                units.clear();
                parser.reset();
                FakeVideo v = new FakeVideo().tables().settings(640, 480, 0);
                v.noLength = noLength;
                v.picture(true, 0, size);
                byte[] all = v.bytes();
                parser.feed(all, 0, all.length);
                // Only a small one without its length must wait: one filled up packet can be a begin too.
                assertEquals(size + " " + noLength, size == 100 && noLength ? 0 : 1, units.size());
            }
        }
    }

    @Test
    public void anotherWayOfFillingUpIsNoticed() {
        FakeVideo v = new FakeVideo().tables().settings(640, 480, 0);
        v.noLength = v.paddingFirst = true;
        byte[] a = v.picture(true, 0, 9100);
        byte[] b = v.picture(false, 4000, 9100);
        v.picture(false, 8000, 9100);
        byte[] all = v.bytes();
        parser.feed(all, 0, all.length);
        assertEquals("Kp", kinds.toString());
        assertTrue(endsWith(units.get(0), a));
        assertArrayEquals(b, units.get(1));
    }

    @Test
    public void afterALossItWaitsForAKeyPicture() {
        FakeVideo v = new FakeVideo().tables().settings(640, 480, 0);
        v.picture(true, 0, 3000);
        int cut = v.out.size() + 4 * TsParser.PACKET;
        v.picture(false, 4000, 3000);
        v.picture(false, 8000, 3000);
        v.settings(640, 480, 12000).picture(true, 12000, 3000);
        v.picture(false, 16000, 3000);
        byte[] all = v.bytes();
        parser.feed(all, 0, cut);
        parser.feed(all, cut + TsParser.PACKET, all.length - cut - TsParser.PACKET);
        assertEquals("KKp", kinds.toString());
        assertEquals(1, parser.losses());
    }

    @Test
    public void findsThePacketsAgainAfterRubbish() {
        FakeVideo v = new FakeVideo().tables().settings(640, 480, 0);
        v.picture(true, 0, 3000);
        int cut = v.out.size();
        v.settings(640, 480, 4000).picture(true, 4000, 3000);
        byte[] all = v.bytes();
        byte[] rubbish = new byte[333];
        rubbish[5] = rubbish[100] = 0x47;
        parser.feed(all, 0, cut);
        parser.feed(rubbish, 0, rubbish.length);
        parser.feed(all, cut, all.length - cut);
        assertEquals("KK", kinds.toString());
    }

    @Test
    public void aPacketThatIsSentTwiceCountsOnce() {
        FakeVideo v = new FakeVideo().tables().settings(640, 480, 0);
        int at = v.out.size();
        byte[] a = v.picture(true, 0, 3000);
        byte[] all = v.bytes();
        parser.feed(all, 0, at + 2 * TsParser.PACKET);
        parser.feed(all, at + TsParser.PACKET, all.length - at - TsParser.PACKET);
        assertTrue(endsWith(units.get(0), a));
        assertEquals(0, parser.losses());
    }

    @Test
    public void saysWhenTheVideoHasAnotherForm() {
        byte[] all = new FakeVideo().tables(0x24).bytes();
        parser.feed(all, 0, all.length);
        assertFalse(parser.ready());
        assertTrue(parser.otherVideo());
    }

    @Test
    public void nothingButNoiseGivesNothing() {
        byte[] noise = new byte[200_000];
        new java.util.Random(3).nextBytes(noise);
        parser.feed(noise, 0, noise.length);
        assertTrue(units.isEmpty());
        assertFalse(parser.ready());
    }
}
