/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** "Start with the car": only when the user has chosen it, see {@link RunPlan#withCar}. */
public final class StartReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            RadarService.startAsAllowed(c.getApplicationContext());
        }
    }
}
