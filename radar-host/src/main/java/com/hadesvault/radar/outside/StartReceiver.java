/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.hadesvault.radar.RadarHost;

/**
 * "Start with the car": only when the user has chosen it, see {@link RunPlan#withCar}. A launcher that has Radar built in asks
 * here too, each time when its own process starts. Its card on the home screen cannot do that alone: when a map or phone app
 * comes to the front first, the card is hidden before Radar has answered, and Radar would stay away until home is seen again.
 */
public final class StartReceiver extends BroadcastReceiver {
    private static final String ASK = "com.hadesvault.radar.action.ASK_TO_START";

    /**
     * From the process of the launcher. Does nothing, and starts no process, while the launcher keeps this receiver switched
     * off. Any thread.
     */
    public static void ask(Context c) {
        c.sendBroadcast(new Intent(c, StartReceiver.class).setAction(ASK).addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        if (ASK.equals(intent.getAction())) {
            if (!RadarHost.get().ownApp()) RadarService.startOnce(c.getApplicationContext(), false);
            return;
        }
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        Context app = c.getApplicationContext();
        if (RadarHost.get().ownApp()) RadarService.startAsAllowed(app);
        else RadarService.startOnce(app, true);
    }
}
