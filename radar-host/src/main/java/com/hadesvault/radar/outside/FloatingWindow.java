/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.hadesvault.radar.RadarHost;
import com.hadesvault.radar.car.Pace;
import com.hadesvault.radar.car.Redraw;
import com.hadesvault.radar.core.Base;
import com.hadesvault.radar.core.Radar;
import com.hadesvault.radar.core.RadarSettings;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.host.R;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Small window over other apps: drag to move, tap to open Radar, and a button that hides it until the next start. It is
 * away while Radar's own screen is open, while another app has a camera and while the driver has chosen reversing, so that
 * it does not cover the factory reversing view. Main thread.
 */
final class FloatingWindow {
    /** It stands over a map that needs the processor too. */
    private static final long CAMERAS_MS = 125, CAR_MS = 66;
    private static final long RETRY_MS = 3000;

    private final Context context;
    private final WindowManager windows;
    private final SharedPreferences saved;
    private final Content content;
    private final FrameLayout frame;
    private final Pictures pictures;
    private final WindowManager.LayoutParams at;
    private final Point screen = new Point();
    private Shown shown;
    private List<int[]> parts = new ArrayList<>();
    private boolean added;
    private boolean closedByUser;
    private long triedMs = -RETRY_MS;
    private int wantedX;
    private int wantedY;

    @SuppressWarnings("deprecation")
    FloatingWindow(Context service) {
        // From Android 12 on views of a window need a context that belongs to a display.
        Display display = service.getSystemService(android.hardware.display.DisplayManager.class)
                .getDisplay(Display.DEFAULT_DISPLAY);
        context = Build.VERSION.SDK_INT >= 31
                ? service.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null) : service;
        windows = context.getSystemService(WindowManager.class);
        saved = service.getSharedPreferences("window", Context.MODE_PRIVATE);
        wantedX = saved.getInt("x", Integer.MAX_VALUE);
        wantedY = saved.getInt("y", Integer.MAX_VALUE);
        content = new Content(context);
        pictures = new Pictures(CAMERAS_MS, SystemClock::elapsedRealtime, content::postInvalidate);
        frame = new FrameLayout(context);
        frame.addView(content);
        ImageView close = new ImageView(context);
        close.setImageResource(R.drawable.outside_close);
        close.setScaleType(ImageView.ScaleType.FIT_END);
        close.setContentDescription(context.getText(R.string.outside_hide));
        close.setOnClickListener(v -> {
            closedByUser = true;
            remove();
        });
        frame.addView(close, new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.TOP | Gravity.END));
        at = new WindowManager.LayoutParams(dp(240), dp(160), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_SECURE, PixelFormat.OPAQUE);
        at.gravity = Gravity.TOP | Gravity.LEFT;
        at.setTitle("Radar");
        if (Build.VERSION.SDK_INT >= 30) at.setFitInsetsTypes(0); // Positions count from the corner of the screen.
        drag();
    }

    /** @param seen makes what is shown, which is not needed while the window is away */
    void show(RadarState state, RadarSettings settings, boolean ownScreen, Supplier<Shown> seen) {
        long now = SystemClock.elapsedRealtime();
        Shown before = shown;
        boolean want = settings.floating && !closedByUser && !ownScreen && state.running && !state.settingUp;
        if (want) {
            shown = seen.get();
            want = !WindowSpot.reversing(shown.takenAway, state.motion.choice);
        }
        if (!want) {
            remove();
            triedMs = -RETRY_MS;
            return;
        }
        measure(settings);
        long spot = WindowSpot.place(wantedX, wantedY, at.width, at.height, screen.x, screen.y, parts);
        if (spot == -1) {
            remove();
            return;
        }
        if (!added && (now - triedMs < RETRY_MS || !add(now, spot))) return;
        move(spot);
        pictures.want(shown.ids(), at.width, at.height);
        content.redraw.changed(now, shown.alertDiffers(before)); // Also hides a picture that has become too old.
    }

    void remove() {
        if (!added) return;
        added = false;
        Radar.get(context).removeSink(pictures);
        try {
            windows.removeViewImmediate(frame);
        } catch (IllegalArgumentException e) {
            Base.of(context).report("window_remove", e);
        }
        content.painter.rest();
    }

    private boolean add(long now, long spot) {
        triedMs = now;
        if (!Settings.canDrawOverlays(context)) return false;
        at.x = (int) (spot >> 32);
        at.y = (int) spot;
        try {
            windows.addView(frame, at);
        } catch (RuntimeException e) { // The permission can go away at any time, and some players refuse such windows.
            Base.of(context).report("window", e);
            return false;
        }
        added = true;
        Radar.get(context).addSink(pictures);
        return true;
    }

    private void move(long spot) {
        int x = (int) (spot >> 32);
        int y = (int) spot;
        if (at.x == x && at.y == y) return;
        at.x = x;
        at.y = y;
        try {
            windows.updateViewLayout(frame, at);
        } catch (IllegalArgumentException e) {
            Base.of(context).report("window_move", e);
        }
    }

    @SuppressWarnings("deprecation")
    private void measure(RadarSettings settings) {
        windows.getDefaultDisplay().getRealSize(screen);
        parts.clear();
        for (SourceConfig c : settings.sources()) WindowSpot.keepFree(parts, c, screen.x, screen.y);
    }

    private void drag() {
        int slop = ViewConfiguration.get(context).getScaledTouchSlop();
        content.setOnClickListener(v -> {
            try {
                context.startActivity(RadarHost.get().pages(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (ActivityNotFoundException | SecurityException e) {
                Base.of(context).report("window_open", e);
            }
        });
        content.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            private int startX;
            private int startY;
            private boolean moving;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                float dx = e.getRawX() - downX;
                float dy = e.getRawY() - downY;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = at.x;
                        startY = at.y;
                        moving = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        moving |= Math.hypot(dx, dy) > slop;
                        if (!moving || !added) return true;
                        wantedX = Math.max(0, Math.min(screen.x - at.width, startX + Math.round(dx)));
                        wantedY = Math.max(0, Math.min(screen.y - at.height, startY + Math.round(dy)));
                        long spot = WindowSpot.place(wantedX, wantedY, at.width, at.height, screen.x, screen.y, parts);
                        if (spot != -1) move(spot);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (moving) saved.edit().putInt("x", wantedX).putInt("y", wantedY).apply();
                        else v.performClick();
                        return true;
                    default:
                        return true;
                }
            }
        });
    }

    private int dp(float v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    private final class Content extends View implements Redraw.Host {
        private final Painter painter;
        private final Redraw redraw = new Redraw(this, new Pace(CAR_MS), 3);

        Content(Context c) {
            super(c);
            painter = new Painter(c);
            setContentDescription(c.getText(R.string.outside_window));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (shown == null || getWidth() == 0 || getHeight() == 0) return;
            long now = SystemClock.elapsedRealtime();
            boolean moving = painter.draw(canvas, getWidth(), getHeight(), shown, pictures);
            redraw.drawn(now, SystemClock.elapsedRealtime(), moving);
        }
    }
}
