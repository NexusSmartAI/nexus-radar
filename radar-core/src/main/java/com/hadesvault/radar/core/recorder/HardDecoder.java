/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * The decoder of the player's processor, with pictures in normal memory. It has low priority: when Android needs the decoder
 * for the 360 app or for a film, it takes it away here, and this ends with an ordinary fault.
 */
final class HardDecoder implements Decoder {
    static final Factory FACTORY = HardDecoder::new;

    /** Room for one coded picture. Key pictures of the first recorder have up to 450 KB. */
    private static final int ROOM = 1024 * 1024;
    /** Microseconds between two pictures. Only the order counts, but some decoders want believable times. */
    private static final long STEP_US = 40_000;
    private static final byte[] START = {0, 0, 0, 1};

    private final MediaCodec codec;
    private final Sps size;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private final Yuv yuv = new Yuv();
    private int held = -1;
    private int heldAt;
    private int heldSize;
    private Image image;
    private int form;
    private int stride;
    private int slice;
    private int left;
    private int top;

    private HardDecoder(Sps size, byte[] sps, byte[] pps, boolean plain) throws IOException {
        this.size = size;
        yuv.fullRange = size.fullRange;
        String name = name(plain, size.codec.mime);
        if (name == null) throw new IOException("no decoder");
        MediaCodec c = null;
        boolean ok = false;
        try {
            c = MediaCodec.createByCodecName(name);
            MediaFormat f = MediaFormat.createVideoFormat(size.codec.mime, size.width, size.height);
            f.setByteBuffer("csd-0", settings(sps));
            if (pps.length > 0) f.setByteBuffer("csd-1", settings(pps));
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, ROOM);
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            f.setInteger(MediaFormat.KEY_PRIORITY, 1); // Best effort: the recorder and the 360 app come first.
            f.setInteger("low-latency", 1); // Known from Android 11 on; others ignore it.
            c.configure(f, null, null, 0);
            c.start();
            ok = true;
        } catch (RuntimeException e) {
            throw new IOException("start", e);
        } finally {
            if (!ok && c != null) release(c);
        }
        codec = c;
    }

    private static ByteBuffer settings(byte[] nal) {
        ByteBuffer b = ByteBuffer.allocate(START.length + nal.length);
        b.put(START).put(nal);
        b.rewind();
        return b;
    }

    private static String name(boolean plain, String mime) {
        for (MediaCodecInfo i : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (i.isEncoder()) continue;
            String name = i.getName();
            boolean soft = name.startsWith("OMX.google.") || name.startsWith("c2.android.");
            // The ones for protected films give no picture to an app.
            if (soft != plain || name.endsWith(".secure")) continue;
            for (String type : i.getSupportedTypes()) if (type.equalsIgnoreCase(mime)) return name;
        }
        return null;
    }

    @Override
    public boolean put(byte[] data, int length, long number, boolean key) throws IOException {
        try {
            int at = codec.dequeueInputBuffer(0);
            if (at < 0) return false;
            ByteBuffer to = codec.getInputBuffer(at);
            if (to == null || to.capacity() < length) {
                codec.queueInputBuffer(at, 0, 0, number * STEP_US, 0);
                throw new IOException("picture too big");
            }
            to.clear();
            to.put(data, 0, length);
            codec.queueInputBuffer(at, 0, length, number * STEP_US, key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
            return true;
        } catch (RuntimeException e) {
            throw new IOException("put", e);
        }
    }

    @Override
    public long take(int waitMs) throws IOException {
        try {
            drop();
            long wait = waitMs * 1000L;
            while (true) {
                int at = codec.dequeueOutputBuffer(info, wait);
                if (at == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    format(codec.getOutputFormat());
                } else if (at >= 0) {
                    if (held >= 0) codec.releaseOutputBuffer(held, false);
                    held = at;
                    heldAt = info.offset;
                    heldSize = info.size;
                    number = info.presentationTimeUs / STEP_US;
                    wait = 0;
                } else if (at == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    return held >= 0 ? number : NONE;
                }
            }
        } catch (RuntimeException e) {
            throw new IOException("take", e);
        }
    }

    private long number;

    private void format(MediaFormat f) {
        form = number(f, MediaFormat.KEY_COLOR_FORMAT, 0);
        stride = Math.max(number(f, MediaFormat.KEY_STRIDE, 0), number(f, MediaFormat.KEY_WIDTH, size.codedWidth));
        slice = Math.max(number(f, MediaFormat.KEY_SLICE_HEIGHT, 0), number(f, MediaFormat.KEY_HEIGHT, size.codedHeight));
        left = number(f, "crop-left", 0);
        top = number(f, "crop-top", 0);
    }

    private static int number(MediaFormat f, String key, int other) {
        return f.containsKey(key) ? f.getInteger(key) : other;
    }

    @Override
    public Yuv picture() throws IOException {
        if (held < 0 || heldSize == 0) throw new IOException("no picture");
        try {
            image = codec.getOutputImage(held);
            if (image != null) {
                Image.Plane[] p = image.getPlanes();
                Rect crop = image.getCropRect();
                if (p[0].getPixelStride() == 1 && p[1].getPixelStride() == p[2].getPixelStride()) {
                    yuv.planes(p[0].getBuffer(), p[0].getRowStride(), p[1].getBuffer(), p[2].getBuffer(),
                            p[1].getRowStride(), p[1].getPixelStride(), crop.left, crop.top);
                    return yuv;
                }
            }
            ByteBuffer all = codec.getOutputBuffer(held);
            // A wrong guess would show a mixed up picture, so an unknown form is a fault.
            if (all == null || !yuv.memory(all, heldAt, heldSize, form, stride, slice, left, top)) {
                throw new IOException("form of the picture 0x" + Integer.toHexString(form));
            }
            return yuv;
        } catch (RuntimeException e) {
            throw new IOException("picture", e);
        }
    }

    @Override
    public void drop() throws IOException {
        if (image != null) image.close();
        image = null;
        int old = held;
        held = -1;
        if (old < 0) return;
        try {
            codec.releaseOutputBuffer(old, false);
        } catch (RuntimeException e) {
            throw new IOException("drop", e);
        }
    }

    @Override
    public void close() {
        if (image != null) image.close();
        image = null;
        release(codec);
    }

    private static void release(MediaCodec c) {
        try {
            c.stop();
        } catch (RuntimeException e) {
            // It had a fault before; only the release counts.
        }
        try {
            c.release();
        } catch (RuntimeException e) {
            // Nothing is left to do.
        }
    }
}
