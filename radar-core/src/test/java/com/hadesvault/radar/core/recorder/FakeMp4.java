/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Makes an mp4 in pieces, each with its own index. The pictures are only noise. */
final class FakeMp4 {
    static final int TICKS = 12_800, STEP = 512, SOUND = 1, VIDEO = 2;

    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    /** All pictures without their lengths, but with start codes, as the decoder must get them. */
    final List<byte[]> pictures = new ArrayList<>();
    boolean newer;
    /** The settings come with the pictures, and the index has none. */
    boolean settingsInside;
    /** Says when a piece begins. */
    boolean timed = true;
    int lengthBytes = 4;
    private final Random random = new Random(5);
    private long time;
    private int number;

    private static byte[] box(String name, byte[]... parts) {
        byte[] all = join(parts);
        return join(number(all.length + 8), name.getBytes(java.nio.charset.StandardCharsets.US_ASCII), all);
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : parts) o.write(p, 0, p.length);
        return o.toByteArray();
    }

    private static byte[] number(int v) {
        return new byte[]{(byte) (v >> 24), (byte) (v >> 16), (byte) (v >> 8), (byte) v};
    }

    private static byte[] numbers(int... v) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int n : v) o.write(number(n), 0, 4);
        return o.toByteArray();
    }

    private static byte[] small(byte[] nal) {
        return join(new byte[]{(byte) (nal.length >> 8), (byte) nal.length}, nal);
    }

    FakeMp4 begin(int width, int height) {
        byte[] sps = newer ? FakeVideo.sps265(width, height) : FakeVideo.sps(width, height);
        byte[] set;
        if (settingsInside) {
            set = box(newer ? "hvcC" : "avcC");
        } else if (newer) {
            byte[] head = new byte[23];
            head[0] = 1;
            head[21] = (byte) (lengthBytes - 1);
            head[22] = 3;
            set = box("hvcC", head, new byte[]{32, 0, 1}, small(FakeVideo.VPS265), new byte[]{33, 0, 1}, small(sps),
                    new byte[]{34, 0, 1}, small(FakeVideo.PPS265));
        } else {
            set = box("avcC", new byte[]{1, 66, 0, 41, (byte) (0xFC | lengthBytes - 1), (byte) 0xE1}, small(sps),
                    new byte[]{1}, small(FakeVideo.PPS));
        }
        byte[] entry = box(newer ? "hvc1" : "avc1", new byte[78], set, box("pasp", numbers(1, 1)));
        byte[] video = track(VIDEO, "vide", box("stsd", numbers(0, 1), entry));
        byte[] sound = track(SOUND, "soun", box("stsd", numbers(0, 1), box("mp4a", new byte[28])));
        add(box("ftyp", "iso5".getBytes(java.nio.charset.StandardCharsets.US_ASCII), number(512), "iso5iso6mp41".getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        add(box("moov", box("mvhd", new byte[100]), sound, video,
                box("mvex", box("trex", numbers(0, SOUND, 1, 0, 0, 0)), box("trex", numbers(0, VIDEO, 1, STEP, 0, 0x10000)))));
        return this;
    }

    private static byte[] track(int id, String kind, byte[] stsd) {
        return box("trak", box("tkhd", numbers(0, 0, 0, id), new byte[68]),
                box("mdia", box("mdhd", numbers(0, 0, 0, TICKS, 0, 0)),
                        box("hdlr", numbers(0, 0), kind.getBytes(java.nio.charset.StandardCharsets.US_ASCII), new byte[13]),
                        box("minf", box("dinf"), box("stbl", stsd, box("stts", numbers(0, 0))))));
    }

    private void add(byte[] b) {
        out.write(b, 0, b.length);
    }

    /** @param key the piece begins with a key picture */
    FakeMp4 piece(boolean key, int... sizes) {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int[] table = new int[sizes.length];
        for (int i = 0; i < sizes.length; i++) {
            boolean first = key && i == 0;
            byte[] body = new byte[sizes[i]];
            for (int k = 0; k < body.length; k++) body[k] = (byte) (1 + random.nextInt(255));
            body[0] = (byte) (newer ? first ? 0x26 : 0x02 : first ? 0x65 : 0x41);
            if (newer) body[1] = 1;
            List<byte[]> units = new ArrayList<>();
            if (first && settingsInside) {
                if (newer) units.add(FakeVideo.VPS265);
                units.add(newer ? FakeVideo.sps265(1280, 720) : FakeVideo.sps(1280, 720));
                units.add(newer ? FakeVideo.PPS265 : FakeVideo.PPS);
            }
            units.add(body);
            ByteArrayOutputStream wanted = new ByteArrayOutputStream();
            int before = data.size();
            for (byte[] u : units) {
                byte[] n = number(u.length);
                data.write(n, 4 - lengthBytes, lengthBytes);
                data.write(u, 0, u.length);
                wanted.write(new byte[]{0, 0, 0, 1}, 0, 4);
                wanted.write(u, 0, u.length);
            }
            pictures.add(wanted.toByteArray());
            table[i] = data.size() - before;
        }
        byte[] sound = box("traf", box("tfhd", numbers(0x020000, SOUND)), box("trun", numbers(0x201, 1, 0, 9)));
        byte[] head = box("tfhd", numbers(0x020000, VIDEO));
        byte[] start = timed ? box("tfdt", numbers(0x01000000, (int) (time >> 32), (int) time)) : new byte[0];
        // Each picture has its size; only the first one says what it is.
        int moof = 8 + 16 + sound.length + 8 + head.length + start.length + 8 + 16 + 4 * table.length;
        byte[] run = box("trun", numbers(0x205, table.length, moof + 8, key ? 0x02000000 : 0x10000), numbers(table));
        add(box("moof", box("mfhd", numbers(0, ++number)), sound, box("traf", head, start, run)));
        add(box("mdat", data.toByteArray()));
        time += (long) sizes.length * STEP;
        return this;
    }

    byte[] bytes() {
        return out.toByteArray();
    }
}
