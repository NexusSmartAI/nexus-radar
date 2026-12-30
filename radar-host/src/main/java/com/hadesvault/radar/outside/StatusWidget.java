/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

import com.hadesvault.radar.host.R;
import com.hadesvault.radar.Symbols;
import com.hadesvault.radar.core.Base;

/** Home screen widget. While Radar runs, {@link WidgetFeeder} fills it. */
public final class StatusWidget extends AppWidgetProvider {
    static final String STOP = "stop";
    private static final String CHECK = "check";
    private static final long CHECK_MS = 90_000;

    /** What to show; empty texts are left out. */
    static final class Content {
        boolean running;
        String state = "";
        /** See {@link Symbols}. */
        int symbol = Symbols.NONE;
        String last = "";
        Bitmap picture;
        String pictureTime = "";
    }

    static PendingIntent intent(Context c, String action) {
        return PendingIntent.getBroadcast(c, 0, new Intent(c, StatusWidget.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE);
    }

    static int[] ids(Context c) {
        AppWidgetManager m = c.getSystemService(AppWidgetManager.class);
        // Players without home screen widgets have no such service.
        return m == null ? new int[0] : m.getAppWidgetIds(new ComponentName(c, StatusWidget.class));
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        if (STOP.equals(intent.getAction())) {
            RadarService.stop(c);
            if (!RadarService.active()) showStopped(c);
        } else if (CHECK.equals(intent.getAction())) {
            refresh(c);
        } else {
            super.onReceive(c, intent);
        }
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        refresh(c);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle options) {
        refresh(c);
    }

    private static void refresh(Context c) {
        if (RadarService.active()) RadarService.widgetChanged();
        else showStopped(c);
    }

    static void showStopped(Context c) {
        checkLater(c, false);
        Content x = new Content();
        x.state = c.getString(RadarService.hasSource(c) ? R.string.outside_stopped : R.string.outside_no_camera);
        for (int id : ids(c)) show(c, id, WidgetSize.of(height(c, id)), x);
    }

    /**
     * If Android ends Radar without a word, the widget would show the last picture for ever. This alarm, always moved on
     * while Radar runs, then brings it back to "stopped". It does not wake the player.
     */
    static void checkLater(Context c, boolean on) {
        AlarmManager a = c.getSystemService(AlarmManager.class);
        if (a == null) return;
        if (on) a.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + CHECK_MS, intent(c, CHECK));
        else a.cancel(intent(c, CHECK));
    }

    /** In dp; 0 when unknown. */
    static int height(Context c, int id) {
        return option(c, id, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
    }

    /** In dp; 0 when unknown. */
    static int width(Context c, int id) {
        return option(c, id, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
    }

    private static int option(Context c, int id, String name) {
        AppWidgetManager m = c.getSystemService(AppWidgetManager.class);
        Bundle b = m == null ? null : m.getAppWidgetOptions(id);
        return b == null ? 0 : b.getInt(name);
    }

    static void show(Context c, int id, WidgetSize size, Content x) {
        AppWidgetManager m = c.getSystemService(AppWidgetManager.class);
        if (m == null) return;
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.outside_widget);
        v.setTextViewText(R.id.outside_state, x.state);
        v.setViewVisibility(R.id.outside_symbol, x.symbol == Symbols.NONE ? View.GONE : View.VISIBLE);
        if (x.symbol != Symbols.NONE) v.setImageViewResource(R.id.outside_symbol, Symbols.drawable(x.symbol));
        boolean last = size.last && !x.last.isEmpty();
        v.setViewVisibility(R.id.outside_last, last ? View.VISIBLE : View.GONE);
        if (last) v.setTextViewText(R.id.outside_last, x.last);
        boolean picture = size.picture && x.picture != null;
        v.setViewVisibility(R.id.outside_picture_frame, picture ? View.VISIBLE : View.GONE);
        if (picture) {
            v.setImageViewBitmap(R.id.outside_picture, x.picture);
            v.setTextViewText(R.id.outside_picture_time, x.pictureTime);
        }
        v.setImageViewResource(R.id.outside_button, x.running ? R.drawable.outside_stop : R.drawable.outside_start);
        v.setContentDescription(R.id.outside_button,
                c.getText(x.running ? R.string.outside_stop : R.string.outside_start));
        v.setOnClickPendingIntent(R.id.outside_button, x.running ? intent(c, STOP)
                : RadarService.ready(c) ? Notices.start(c) : Notices.open(c));
        v.setOnClickPendingIntent(R.id.outside_widget, Notices.open(c));
        try {
            m.updateAppWidget(id, v);
        } catch (RuntimeException e) {
            Base.of(c).report("widget", e);
        }
    }
}
