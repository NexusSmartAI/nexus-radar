/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.format.DateFormat;

import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.Radar;
import com.hadesvault.radar.core.feature.AlertLevel;

import java.util.Date;
import java.util.function.Supplier;

/** Keeps the widgets up to date while Radar runs. Main thread, called about four times a second. */
final class WidgetFeeder {
    private static final long PICTURE_MS = 2000;
    private static final long TEXT_MS = 500;
    private static final long SEARCH_MS = 3000;
    /** Without a widget; Android tells when one is added, see {@link #changed}. */
    private static final long NONE_MS = 60_000;
    private static final long CHECK_MS = 30_000;
    private static final int WIDTH = 320;
    private static final int HEIGHT = 180;

    private final Context context;
    private final Pictures pictures = new Pictures(PICTURE_MS / 2, SystemClock::elapsedRealtime, () -> { });
    private final Painter painter;
    private final PowerManager power;
    private final StatusWidget.Content content = new StatusWidget.Content();
    private Bitmap bitmap;
    private int[] ids = {};
    private WidgetSize[] sizes = {};
    private boolean wantsPicture;
    private boolean sink;
    private long searchedMs = -NONE_MS;
    private long pushedMs = -PICTURE_MS;
    private long checkMs = -CHECK_MS;
    private String pushed = "";
    private String lastAlert = "";
    private String lastTime = "";

    WidgetFeeder(Context c) {
        context = c;
        painter = new Painter(c);
        power = c.getSystemService(PowerManager.class);
    }

    /** A widget was added, removed or got a new size. */
    void changed() {
        searchedMs = SystemClock.elapsedRealtime() - NONE_MS;
        pushed = "";
    }

    /** @param seen makes what is shown, which is not needed without a widget */
    void show(Supplier<Shown> seen) {
        long now = SystemClock.elapsedRealtime();
        if (now - searchedMs >= (ids.length == 0 ? NONE_MS : SEARCH_MS)) search(now);
        if (ids.length == 0) {
            if (sink) Radar.get(context).removeSink(pictures);
            sink = false;
            return;
        }
        Shown s = seen.get();
        if (s.level != AlertLevel.NONE && !s.alert.equals(lastAlert)) {
            lastAlert = s.alert;
            lastTime = DateFormat.getTimeFormat(context).format(new Date());
        }
        boolean screenOn = power == null || power.isInteractive();
        boolean draw = wantsPicture && screenOn && s.running;
        if (draw != sink) {
            sink = draw;
            if (draw) Radar.get(context).addSink(pictures);
            else Radar.get(context).removeSink(pictures);
        }
        pictures.want(s.ids(), WIDTH, HEIGHT);
        if (now - checkMs >= CHECK_MS) {
            checkMs = now;
            StatusWidget.checkLater(context, true);
        }
        content.running = s.running;
        content.state = !s.alert.isEmpty() ? s.alert
                : !s.running || !s.live() ? s.message : s.note().isEmpty() ? context.getString(R.string.outside_running)
                : context.getString(R.string.outside_running_note, s.note());
        content.symbol = s.symbol;
        content.last = lastAlert.isEmpty() ? "" : context.getString(R.string.outside_last, lastAlert, lastTime);
        // A picture that is lost goes at once, not only when the next one is due.
        String text = content.state + '\n' + content.last + '\n' + (draw && s.live());
        boolean changed = !text.equals(pushed);
        if (now - pushedMs < (changed ? TEXT_MS : PICTURE_MS) || !changed && !draw) return;
        pushed = text;
        pushedMs = now;
        content.picture = null;
        if (draw && s.live()) {
            if (bitmap == null) bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.RGB_565);
            painter.draw(new Canvas(bitmap), WIDTH, HEIGHT, s, pictures);
            content.picture = bitmap;
            content.pictureTime = DateFormat.format("HH:mm:ss", new Date()).toString();
        }
        for (int i = 0; i < ids.length; i++) StatusWidget.show(context, ids[i], sizes[i], content);
    }

    /** The same picture goes to all widgets, so the smallest one decides. */
    private float leastText() {
        float least = 0;
        float font = context.getResources().getConfiguration().fontScale;
        for (int i = 0; i < ids.length; i++) {
            if (!sizes[i].picture) continue;
            least = Math.max(least, TextFit.inWidget(StatusWidget.width(context, ids[i]), StatusWidget.height(context, ids[i]),
                    WIDTH, HEIGHT, font));
        }
        return least;
    }

    private void search(long now) {
        searchedMs = now;
        int before = ids.length;
        ids = StatusWidget.ids(context);
        if (ids.length > before) pushed = "";
        sizes = new WidgetSize[ids.length];
        wantsPicture = false;
        for (int i = 0; i < ids.length; i++) {
            sizes[i] = WidgetSize.of(StatusWidget.height(context, ids[i]));
            wantsPicture |= sizes[i].picture;
        }
        if (wantsPicture) painter.leastText(leastText());
    }

    void end() {
        Radar.get(context).removeSink(pictures);
        StatusWidget.showStopped(context);
    }
}
