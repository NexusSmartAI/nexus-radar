/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import com.hadesvault.radar.core.Base;

import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Range;

import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * One use of one camera: open() once, close() once. It never takes the camera from another app: it opens only after
 * Android has said that the camera is free. After an error it releases the camera and stays closed; there is no
 * automatic second try, because the factory reversing view may need the camera. {@link CameraGuard} has the last word.
 */
final class CameraLink {
    interface Listener {
        /**
         * Main thread; not called any more after close().
         *
         * @param asked Android had said that the camera is free, and it was asked for it
         */
        void onCamera(SourceState state, boolean asked);
    }

    interface Frames {
        /** Camera thread. The image is closed after the call. */
        void onFrame(Image image);
    }

    /** Close() waits at most this long, so that the next app finds the camera free. */
    private static final long CLOSE_WAIT_MS = 400;
    /**
     * Android tells the state of every camera at once. The rest is for a last use that is still closing: ours, or the
     * preview of a home screen, which on a slow player is stopped only some time after this app is on the screen.
     */
    private static final long FREE_WAIT_MS = 3000;
    /** Late callbacks of a closed camera still need a living thread. */
    private static final long THREAD_REST_MS = 3000;

    private final Context context;
    private final CameraInfo info;
    private final Frames frames;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler handler;
    private volatile boolean closed;

    // Camera thread only.
    private boolean asked;
    private boolean waiting;
    private boolean opening;
    private boolean released;
    private CameraManager manager;
    private CameraDevice device;
    private ImageReader reader;

    CameraLink(Context context, CameraInfo info, Frames frames, Listener listener) {
        this.context = context.getApplicationContext();
        this.info = info;
        this.frames = frames;
        this.listener = listener;
    }

    void open() {
        thread = new HandlerThread("camera");
        thread.start();
        handler = new Handler(thread.getLooper());
        handler.post(this::waitUntilFree);
    }


    /** Main thread. Starts closing; several cameras can close side by side. @return for {@link #await} */
    CountDownLatch beginClose() {
        CountDownLatch done = new CountDownLatch(1);
        closeThen(done::countDown);
        return done;
    }

    /** Main thread. Does not wait. @param done called as soon as the camera is released, on any thread */
    void closeThen(Runnable done) {
        if (closed || handler == null) {
            done.run();
            return;
        }
        closed = true;
        boolean alive = handler.postAtFrontOfQueue(() -> {
            try {
                release();
            } finally {
                done.run();
            }
        });
        if (!alive) done.run(); // Ended after an error; the camera is free already.
    }

    /** Waits a short time for all of them together. */
    static void await(Iterable<CountDownLatch> all) {
        long end = SystemClock.elapsedRealtime() + CLOSE_WAIT_MS;
        try {
            for (CountDownLatch one : all) {
                one.await(Math.max(0, end - SystemClock.elapsedRealtime()), TimeUnit.MILLISECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private final CameraManager.AvailabilityCallback free = new CameraManager.AvailabilityCallback() {
        @Override
        public void onCameraAvailable(String id) {
            // The news about the other cameras can come just after this one.
            if (waiting && id.equals(info.id)) handler.postDelayed(CameraLink.this::openNow, CameraGuard.NEWS_MS + 50);
        }
    };

    private final Runnable notFree = () -> {
        if (waiting) fail(SourceState.IN_USE, null);
    };

    private void waitUntilFree() {
        if (closed) return;
        manager = context.getSystemService(CameraManager.class);
        if (manager == null) {
            fail(SourceState.MISSING, null);
            return;
        }
        waiting = true;
        try {
            CameraGuard.of(context).listen(manager);
            manager.registerAvailabilityCallback(free, handler);
            handler.postDelayed(notFree, FREE_WAIT_MS);
        } catch (RuntimeException e) {
            fail(SourceState.FAILED, e);
        }
    }

    private void stopWaiting() {
        if (!waiting) return;
        waiting = false;
        handler.removeCallbacks(notFree);
        manager.unregisterAvailabilityCallback(free);
    }

    private void openNow() {
        if (!waiting) return;
        stopWaiting();
        if (closed) return;
        opening = true;
        asked = true;
        try {
            SourceState no = CameraGuard.of(context).open(manager, info.id, deviceEvents, handler, end);
            if (no == null) return;
            opening = false;
            asked = false;
            fail(no, null);
        } catch (CameraAccessException e) {
            opening = false;
            fail(state(e.getReason()), e);
        } catch (SecurityException e) {
            opening = false;
            fail(SourceState.BLOCKED, e);
        } catch (IllegalArgumentException e) {
            opening = false;
            fail(SourceState.MISSING, e);
        } catch (RuntimeException e) {
            opening = false;
            fail(SourceState.FAILED, e);
        }
    }

    private static SourceState state(int reason) {
        switch (reason) {
            case CameraAccessException.CAMERA_IN_USE: return SourceState.IN_USE;
            case CameraAccessException.MAX_CAMERAS_IN_USE: return SourceState.LIMIT;
            case CameraAccessException.CAMERA_DISABLED: return SourceState.BLOCKED;
            case CameraAccessException.CAMERA_DISCONNECTED: return SourceState.LOST;
            default: return SourceState.FAILED;
        }
    }

    private final CameraDevice.StateCallback deviceEvents = new CameraDevice.StateCallback() {
        @Override
        public void onOpened(CameraDevice d) {
            arrived(d);
            if (closed) {
                release();
            } else {
                configure();
            }
        }

        @Override
        public void onDisconnected(CameraDevice d) {
            arrived(d);
            fail(SourceState.LOST, null);
        }

        @Override
        public void onError(CameraDevice d, int error) {
            arrived(d);
            Base.of(context).report("camera_error_" + error, null);
            SourceState s = error == ERROR_CAMERA_IN_USE ? SourceState.IN_USE
                    : error == ERROR_MAX_CAMERAS_IN_USE ? SourceState.LIMIT
                    : error == ERROR_CAMERA_DISABLED ? SourceState.BLOCKED : SourceState.FAILED;
            fail(s, null);
        }
    };

    /** Also after release(): this device came late and must be closed too. */
    private void arrived(CameraDevice d) {
        opening = false;
        released = false;
        device = d;
    }

    private void configure() {
        try {
            int p = SizePicker.preview(info.previewSizes);
            int f = SizePicker.analysis(info.frameSizes, info.previewSizes[p], info.previewSizes[p + 1]);
            reader = ImageReader.newInstance(info.frameSizes[f], info.frameSizes[f + 1], ImageFormat.YUV_420_888, 2);
            reader.setOnImageAvailableListener(this::onImage, handler);
            device.createCaptureSession(Collections.singletonList(reader.getSurface()), sessionEvents, handler);
        } catch (CameraAccessException e) {
            fail(state(e.getReason()), e);
        } catch (RuntimeException e) {
            fail(SourceState.FAILED, e);
        }
    }

    private final CameraCaptureSession.StateCallback sessionEvents = new CameraCaptureSession.StateCallback() {
        @Override
        public void onConfigured(CameraCaptureSession s) {
            if (closed || device == null) return; // Closing the device has closed the session too.
            try {
                CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                b.addTarget(reader.getSurface());
                if (info.videoFocus) {
                    b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
                }
                int rate = SizePicker.rate(info.rates);
                if (rate >= 0) {
                    b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, new Range<>(info.rates[rate], info.rates[rate + 1]));
                }
                s.setRepeatingRequest(b.build(), null, handler);
                tell(SourceState.RUNNING);
            } catch (CameraAccessException e) {
                fail(state(e.getReason()), e);
            } catch (RuntimeException e) {
                fail(SourceState.FAILED, e);
            }
        }

        @Override
        public void onConfigureFailed(CameraCaptureSession s) {
            if (closed || device == null) return;
            Base.of(context).report("camera_configure", null);
            fail(SourceState.FAILED, null);
        }
    };

    /** The guard says that all cameras must be closed. Any thread. */
    private final Runnable end = this::endNow;

    private void endNow() {
        handler.postAtFrontOfQueue(() -> {
            if (!closed && !released) fail(SourceState.GUARDED, null);
        });
    }

    /** Always takes the newest picture out at once; a full reader would stop the camera. */
    private void onImage(ImageReader r) {
        if (closed || released) return;
        try (Image image = r.acquireLatestImage()) {
            if (image != null) frames.onFrame(image);
        } catch (RuntimeException e) {
            Base.of(context).report("camera_frame", e);
        }
    }

    private void fail(SourceState state, Throwable t) {
        if (t != null && !closed) Base.of(context).report("camera", t);
        release();
        tell(state);
    }

    private void tell(SourceState state) {
        boolean wasFree = asked;
        main.post(() -> {
            if (!closed) listener.onCamera(state, wasFree);
        });
    }

    /** Camera thread. Works in every half-open state. */
    private void release() {
        if (released) return;
        released = true;
        stopWaiting();
        if (reader != null) reader.setOnImageAvailableListener(null, null);
        // Closing the device stops the pictures and closes the session faster than closing the session first.
        close(device);
        close(reader);
        device = null;
        reader = null;
        CameraGuard.of(context).closed(info.id, end);
        // While Android is still opening the camera, onOpened() must arrive so that it can be closed again.
        if (!opening) handler.postDelayed(thread::quitSafely, THREAD_REST_MS);
    }

    private void close(AutoCloseable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (Exception e) {
            Base.of(context).report("camera_close", e);
        }
    }
}
