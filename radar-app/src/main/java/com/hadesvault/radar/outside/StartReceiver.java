package com.hadesvault.radar.outside;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** "Start with the car": only when the user has chosen it, see {@link RunPlan#withCar}. */
public final class StartReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        switch (RadarService.withCar(c)) {
            case DIRECT:
                RadarService.startWithCar(c);
                break;
            case ASK:
                Notices.askToStart(c);
                break;
            default:
                break;
        }
    }
}
