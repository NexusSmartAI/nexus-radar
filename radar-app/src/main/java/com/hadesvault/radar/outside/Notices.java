/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;

import com.hadesvault.radar.R;
import com.hadesvault.radar.ui.MainActivity;

/** The notifications and the intents behind the buttons outside of the app. */
final class Notices {
    static final int RUNNING = 1;
    private static final int START = 2;

    private Notices() {
    }

    /** @param setUp Radar does not run; it only reads the screen while a part of it is chosen */
    static Notification running(Context c, boolean setUp) {
        return builder(c, "running", R.string.outside_channel, NotificationManager.IMPORTANCE_LOW)
                .setContentTitle(c.getText(setUp ? R.string.outside_setting_up : R.string.outside_running))
                .setContentText(c.getText(setUp ? R.string.outside_setting_up_text : R.string.outside_running_text))
                .setContentIntent(open(c))
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.radar_notification),
                        c.getText(R.string.outside_stop), stop(c)).build())
                .build();
    }

    static void askToStart(Context c) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        if (m == null) return;
        m.notify(START, builder(c, "start", R.string.outside_start_channel, NotificationManager.IMPORTANCE_DEFAULT)
                .setContentTitle(c.getText(R.string.outside_start_title))
                .setContentText(c.getText(R.string.outside_start_text))
                .setContentIntent(start(c))
                .setAutoCancel(true)
                .build());
    }

    static void started(Context c) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        if (m != null) m.cancel(START);
    }

    private static Notification.Builder builder(Context c, String channel, int name, int importance) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        if (m != null) m.createNotificationChannel(new NotificationChannel(channel, c.getText(name), importance));
        return new Notification.Builder(c, channel).setSmallIcon(R.drawable.radar_notification);
    }

    static PendingIntent open(Context c) {
        return PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
    }

    /** A tap on a widget or notification may start the service with the camera also from Android 11 on. */
    static PendingIntent start(Context c) {
        return PendingIntent.getForegroundService(c, 0, new Intent(c, RadarService.class), PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent stop(Context c) {
        return StatusWidget.intent(c, StatusWidget.STOP);
    }
}
