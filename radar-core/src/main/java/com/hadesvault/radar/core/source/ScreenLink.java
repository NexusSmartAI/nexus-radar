/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import com.hadesvault.radar.core.Base;

import java.util.Collections;
import java.util.concurrent.CountDownLatch;

/**
 * One use of Android's screen capture, shared by all screen parts. Android can only hand over the whole screen; it stays in
 * two small buffers in memory, only the chosen parts are read, and nothing is written anywhere. Main thread, except for
 * the pictures.
 */
public final class ScreenLink {
    interface Listener {
        /** Main thread: Android or the user has ended the capture. Not called after close(). */
        void onScreenEnded();

        /** Screen thread. The image is closed after the call. */
        void onScreen(Image image);
    }

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MediaProjection projection;
    private final HandlerThread thread = new HandlerThread("screen");
    private final Handler handler;
    private VirtualDisplay display;
    private ImageReader reader;
    private long size;
    private volatile boolean paused;
    private volatile boolean closed;

    /**
     * Android's question for the user; hand the answer to Radar.screenAllowed. Where Android offers a single app instead of
     * the screen (from 14), this asks for the screen, because the parts are places on the screen. Some players do not have
     * the question: starting it then throws ActivityNotFoundException.
     *
     * @return null when this player has no screen capture
     */
    public static Intent question(Context c) {
        MediaProjectionManager m = c.getSystemService(MediaProjectionManager.class);
        if (m == null) return null;
        return Build.VERSION.SDK_INT >= 34
                ? m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                : m.createScreenCaptureIntent();
    }

    /** Throws a RuntimeException when Android refuses, for example without the running service. */
    ScreenLink(Context context, int resultCode, Intent data, Listener listener) {
        this.context = context;
        this.listener = listener;
        MediaProjectionManager m = context.getSystemService(MediaProjectionManager.class);
        projection = m == null ? null : m.getMediaProjection(resultCode, data);
        if (projection == null) throw new IllegalStateException("no screen capture");
        thread.start();
        handler = new Handler(thread.getLooper());
        projection.registerCallback(ended, main);
    }

    private final MediaProjection.Callback ended = new MediaProjection.Callback() {
        @Override
        public void onStop() {
            if (!closed) listener.onScreenEnded();
        }
    };

    /** Starts, or changes the size of the picture. @param size width in the high and height in the low half */
    void show(long size, int density) {
        paused = false;
        if (size == this.size || closed) return;
        int w = (int) (size >> 32);
        int h = (int) size;
        ImageReader old = reader;
        ImageReader fresh = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
        fresh.setOnImageAvailableListener(this::onImage, handler);
        reader = fresh;
        if (display == null) {
            display = projection.createVirtualDisplay("radar", w, h, density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, fresh.getSurface(), null, null);
            if (display == null) throw new IllegalStateException("no virtual display");
        } else {
            display.setSurface(null);
            display.resize(w, h, density);
            display.setSurface(fresh.getSurface());
        }
        this.size = size;
        if (old != null) handler.post(old::close); // Its last picture may still be in use there.
    }

    /** No pictures from now on; the permission stays until show() or close(). */
    void pause() {
        paused = true;
    }

    private void onImage(ImageReader r) {
        if (closed) return;
        try (Image image = r.acquireLatestImage()) {
            if (image != null && !paused) listener.onScreen(image);
        } catch (RuntimeException e) {
            Base.of(context).report("screen_frame", e);
        }
    }

    /** Ends the capture; Android's sign for it goes away. Works in every half-open state. */
    void close() {
        if (closed) return;
        closed = true;
        projection.unregisterCallback(ended);
        quietly(() -> {
            if (display != null) display.release();
        });
        quietly(projection::stop);
        ImageReader last = reader;
        CountDownLatch done = new CountDownLatch(1);
        handler.post(() -> {
            if (last != null) last.close();
            done.countDown();
        });
        thread.quitSafely();
        CameraLink.await(Collections.singletonList(done));
    }

    private void quietly(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            Base.of(context).report("screen_close", e);
        }
    }
}
