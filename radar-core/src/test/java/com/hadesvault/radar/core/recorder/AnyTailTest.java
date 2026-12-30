/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class AnyTailTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private final List<byte[]> units = new ArrayList<>();
    private final List<Long> times = new ArrayList<>();
    private final AnyTail tail = new AnyTail((data, length, pts, key) -> {
        units.add(Arrays.copyOf(data, length));
        times.add(pts);
    }, Shelf.PLAIN);
    private File file;

    @Before
    public void setUp() throws IOException {
        file = folder.newFile("video");
    }

    @After
    public void close() {
        tail.close();
    }

    private void write(byte[] b, int from, int to) throws IOException {
        try (FileOutputStream o = new FileOutputStream(file, true)) {
            o.write(b, from, to - from);
        }
    }

    /** The file grows by so many bytes and is read after each step. */
    private void grow(byte[] all, int by) throws IOException {
        tail.close();
        units.clear();
        times.clear();
        new FileOutputStream(file).close();
        boolean open = false;
        for (int i = 0; i < all.length; i += by) {
            write(all, i, Math.min(all.length, i + by));
            if (!open) {
                open = tail.open(file);
                // Looking at the begin can give pictures; the loop does not want these.
                units.clear();
                times.clear();
            }
            assertFalse("still beginning", !open && tail.otherVideo());
            while (open && tail.read() > 0) assertTrue(units.size() <= 1000);
        }
        assertTrue(open);
        assertEquals(0, tail.behind());
    }

    private static byte[] withFourMore(byte[] stream) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int i = 0; i < stream.length; i += TsParser.PACKET) {
            o.write(new byte[]{1, 0x47, 3, 4}, 0, 4);
            o.write(stream, i, TsParser.PACKET);
        }
        return o.toByteArray();
    }

    @Test
    public void packetsWithFourMoreBytesGiveTheSamePictures() throws IOException {
        FakeVideo v = new FakeVideo().tables().settings(1280, 720, 0);
        for (int i = 0; i < 12; i++) v.picture(i % 6 == 0, i * 4050L, 3000 + i * 777);
        byte[] plain = v.bytes();
        grow(plain, 50_000);
        assertEquals(VideoKind.STREAM, tail.kind());
        List<byte[]> wanted = new ArrayList<>(units);
        assertEquals(12, wanted.size());
        for (int by : new int[]{777, 192 * 5, 50_001}) {
            grow(withFourMore(plain), by);
            assertEquals(VideoKind.STREAM_192, tail.kind());
            assertEquals(12, units.size());
            for (int i = 0; i < 12; i++) assertArrayEquals(wanted.get(i), units.get(i));
        }
        assertEquals(720, tail.size().height);
    }

    @Test
    public void mp4InPiecesIsReadWhileItGrows() throws IOException {
        for (int form = 0; form < 16; form++) {
            FakeMp4 v = new FakeMp4();
            v.newer = (form & 1) != 0;
            v.settingsInside = (form & 2) != 0;
            v.timed = (form & 4) == 0;
            v.lengthBytes = (form & 8) == 0 || v.settingsInside ? 4 : 2;
            v.begin(1280, 720).piece(true, 4000, 300, 500).piece(false, 700).piece(true, 5000, 200);
            for (int by : new int[]{100, 5003, 1 << 20}) {
                grow(v.bytes(), by);
                String name = "form " + form + " by " + by;
                assertEquals(name, VideoKind.MP4_PIECES, tail.kind());
                assertEquals(name, 6, units.size());
                for (int i = 0; i < 6; i++) {
                    assertArrayEquals(name, v.pictures.get(i), units.get(i));
                    assertEquals(name, i * 90_000L * FakeMp4.STEP / FakeMp4.TICKS, (long) times.get(i));
                }
                assertEquals(name, 1280, tail.size().width);
                assertEquals(name, 720, tail.size().height);
                assertEquals(name, v.newer ? Codec.H265 : Codec.H264, tail.size().codec);
                assertArrayEquals(name, v.newer ? TsParser.join(FakeVideo.VPS265, FakeVideo.sps265(1280, 720), FakeVideo.PPS265)
                        : FakeVideo.sps(1280, 720), tail.sps());
                assertArrayEquals(name, v.newer ? new byte[0] : FakeVideo.PPS, tail.pps());
            }
        }
    }

    /** Else the first pictures would be from the begin of the drive. */
    @Test
    public void aLongMp4IsReadFromItsLastKeyPicture() throws IOException {
        for (boolean timed : new boolean[]{true, false}) {
            FakeMp4 v = new FakeMp4();
            v.timed = timed;
            v.begin(1280, 720);
            for (int i = 0; i < 30; i++) v.piece(i % 5 == 0, 90_000, 90_000);
            tail.close();
            units.clear();
            times.clear();
            new FileOutputStream(file).close();
            byte[] all = v.bytes();
            write(all, 0, all.length);
            assertTrue(tail.open(file));
            while (tail.read() > 0) assertTrue(units.size() < 100);
            // Piece 25 has the last one.
            assertEquals(10, units.size());
            assertArrayEquals(v.pictures.get(50), units.get(0));
            assertEquals(50 * 90_000L * FakeMp4.STEP / FakeMp4.TICKS, (long) times.get(0));

            // Radar slept: some pieces were written meanwhile.
            int before = v.bytes().length;
            for (int i = 0; i < 4; i++) v.piece(i == 2, 1000, 1000);
            all = v.bytes();
            write(all, before, all.length);
            units.clear();
            times.clear();
            assertTrue(tail.skip());
            while (tail.read() > 0) assertTrue(units.size() < 100);
            assertEquals(4, units.size());
            assertArrayEquals(v.pictures.get(64), units.get(0));
            assertEquals(64 * 90_000L * FakeMp4.STEP / FakeMp4.TICKS, (long) times.get(0));
            assertFalse("nothing new", tail.skip());
        }
    }

    @Test
    public void whatCannotBeFollowedIsNamed() throws IOException {
        Object[][] all = {
                {"\0\0\0\u0010ftypisom\0\0\0\0\0\0\0\bfree\0\0\0\0mdatxxxxxxxxxxxx", VideoKind.MP4_INDEX_AT_END},
                {"\0\0\0\u0010ftypisom\0\0\0\0\0\0\0\u0020moov\0\0\0\u0010mvhdxxxxxxxxxxxxxxxxxxxx", VideoKind.MP4_FINISHED},
                {"RIFFxxxxAVI LISTxxxxxxxxx", VideoKind.AVI},
                {"\u001AE\u00DF\u00A3xxxxxxxxxxxxxxxxxxxx", VideoKind.MKV},
                {"what is this? nobody knows", VideoKind.OTHER}};
        for (Object[] one : all) {
            byte[] b = ((String) one[0]).getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
            new FileOutputStream(file).close();
            write(b, 0, b.length);
            assertFalse(tail.open(file));
            assertEquals(one[1], tail.kind());
            assertTrue(tail.otherVideo());
            assertNull(tail.sps());
        }
    }

    @Test
    public void anEmptyBeginSaysNothingYet() throws IOException {
        assertFalse(tail.open(file));
        assertFalse(tail.otherVideo());
        write(new byte[100_000], 0, 100_000); // The room is taken before the video comes.
        assertFalse(tail.open(file));
        assertEquals(VideoKind.NOT_YET, tail.kind());
        assertFalse(tail.otherVideo());
    }

    /** Damaged files must end in an ordinary fault. */
    @Test
    public void damagedVideosDoNoHarm() throws IOException {
        java.util.Random r = new java.util.Random(3);
        byte[] good = new FakeMp4().begin(1280, 720).piece(true, 900, 300).piece(false, 400).bytes();
        for (int i = 0; i < 400; i++) {
            byte[] bad = good.clone();
            for (int k = 0; k < 3; k++) bad[r.nextInt(bad.length)] = (byte) r.nextInt(256);
            new FileOutputStream(file).close();
            write(bad, 0, bad.length);
            try {
                if (!tail.open(file)) continue;
                for (int k = 0; k < 100 && tail.read() > 0; k++) assertTrue(units.size() < 5000);
            } catch (IOException e) {
                // Then the loop looks for the next video.
            }
        }
    }
}
