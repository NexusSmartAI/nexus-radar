/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.Manifest;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.source.CameraConsent;
import com.hadesvault.radar.core.source.CameraGuard;
import com.hadesvault.radar.host.R;

/** The plain warning before Radar may open a camera on a player that it does not know. Only its one button allows it. */
final class CameraQuestion implements Inner {
    private final MainActivity a;
    private final Runnable leave;

    CameraQuestion(MainActivity a, Runnable leave) {
        this.a = a;
        this.leave = leave;
    }

    @Override
    public void open(FrameLayout holder) {
        LinearLayout l = Look.column(a);
        Look.add(l, Look.title(a, R.string.access_cameras));
        Look.add(l, Look.text(a, a.getText(R.string.access_cameras_warning), Look.TEXT, R.color.warning));
        Look.add(l, Look.button(a, R.drawable.ui_ic_back, R.string.back, true, leave));
        Look.add(l, Look.button(a, 0, R.string.access_cameras_yes, false, this::yes));
        holder.removeAllViews();
        holder.addView(Look.scroll(l));
    }

    private void yes() {
        if (!CameraConsent.give(a)) a.say(a.getText(R.string.access_not_saved));
        // The apps of the player are looked through now, and can still say no.
        else if (!CameraGuard.forbidden(a) && !a.mayUseCamera()) a.ask(Manifest.permission.CAMERA);
        leave.run();
    }

    @Override
    public void close() {
    }

    @Override
    public void show(RadarState state) {
    }
}
