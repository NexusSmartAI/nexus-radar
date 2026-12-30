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

import com.hadesvault.radar.RadarHost;
import com.hadesvault.radar.core.Outage;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.host.R;

/** The notifications and the intents behind the buttons outside of the app. */
final class Notices {
    static final int RUNNING = 1;
    private static final int START = 2;

    /** What the lasting notification says. It must not say "running" while a side is still without its first answer. */
    enum Face {
        /** Radar does not run; it only reads the screen while a part of it is chosen. */
        SETTING_UP(R.string.outside_setting_up, R.string.outside_setting_up_text),
        STARTING(R.string.outside_starting, R.string.outside_starting_text),
        NO_PICTURES(R.string.outside_blind, R.string.outside_blind_text),
        NOT_WATCHED(R.string.title_no_side, R.string.outside_unwatched_text),
        RUNNING(R.string.outside_running, R.string.outside_running_text);

        final int title;
        final int text;

        Face(int title, int text) {
            this.title = title;
            this.text = text;
        }

        static Face of(RadarState s) {
            return of(s.outage, s.starting());
        }

        /** @param starting not every side has had an answer yet */
        static Face of(Outage.State outage, boolean starting) {
            if (outage == Outage.State.NO_PICTURES) return NO_PICTURES;
            return outage == Outage.State.NOT_WATCHED ? NOT_WATCHED : starting ? STARTING : RUNNING;
        }
    }

    private Notices() {
    }

    /** The same notification with other words. */
    static void change(Context c, Face face) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        if (m != null) m.notify(RUNNING, running(c, face));
    }

    /** Radar is over. Android can leave the notification there when its words were changed in the last moment. */
    static void stopped(Context c) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        if (m != null) m.cancel(RUNNING);
    }

    static Notification running(Context c, Face face) {
        return builder(c, "running", R.string.outside_channel, NotificationManager.IMPORTANCE_LOW)
                .setContentTitle(c.getText(face.title))
                .setContentText(c.getText(face.text))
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
        return PendingIntent.getActivity(c, 0, RadarHost.get().pages(c), PendingIntent.FLAG_IMMUTABLE);
    }

    /** A tap on a widget or notification may start the service with the camera also from Android 11 on. */
    static PendingIntent start(Context c) {
        return PendingIntent.getForegroundService(c, 0, new Intent(c, RadarService.class), PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent stop(Context c) {
        return StatusWidget.intent(c, StatusWidget.STOP);
    }
}
