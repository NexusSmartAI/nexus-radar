/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.hadesvault.radar.RadarHost;
import com.hadesvault.radar.core.Radar;

/**
 * Only for a launcher that Radar is built into: its welcome page also shows the notice of Radar, and says here that the owner
 * has read it. The settings are changed only in the process of Radar. A launcher declares it, not exported, in that process;
 * the separate app has its own page and no such receiver.
 */
public final class SetUpReceiver extends BroadcastReceiver {
    /** The result of the ordered broadcast when the notice is saved. Android waits for the file before it says so. */
    public static final int SAVED = 1;
    private static final String RECORDER = "recorder";

    /** @param recorder the notice spoke of the video of the player's own recorder */
    public static Intent intent(Context c, boolean recorder) {
        return new Intent(c, SetUpReceiver.class).addFlags(Intent.FLAG_RECEIVER_FOREGROUND).putExtra(RECORDER, recorder);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        if (RadarHost.get().ownApp()) return;
        // This reads the settings, and with that the automatic set-up is over before the notice counts as read.
        Context app = c.getApplicationContext();
        Radar radar = Radar.get(app);
        radar.settings().readNotice(intent.getBooleanExtra(RECORDER, false));
        radar.save();
        RadarService.tellHost(app);
        RadarService.startAfterSetUp(app);
        setResultCode(SAVED);
    }
}
