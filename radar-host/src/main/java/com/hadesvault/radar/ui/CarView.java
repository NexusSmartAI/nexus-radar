/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.Watched;
import com.hadesvault.radar.car.CarPainter;
import com.hadesvault.radar.car.CarReading;
import com.hadesvault.radar.car.CarState;
import com.hadesvault.radar.car.Pace;
import com.hadesvault.radar.car.Redraw;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.host.R;

/** The car on its road on the live page, drawn from the state of Radar. */
@SuppressLint("ViewConstructor")
final class CarView extends View implements Redraw.Host {
    private final Redraw redraw = new Redraw(this, new Pace(), 3);
    private final CarPainter painter;
    private CarState state;
    /** The alert that is shown, with its level in words. */
    private String told = "";

    CarView(Context c) {
        super(c);
        painter = new CarPainter(c, true);
        painter.theme(Skin.now().name());
        setContentDescription(c.getText(R.string.car_picture));
    }

    void show(RadarState s) {
        Context c = getContext();
        AlertLevel level = s.running ? s.alert.level : AlertLevel.NONE;
        String alert = s.running ? Names.of(c, s.alert, s) : "";
        // The title is said only while there is no picture at all.
        state = CarReading.of(s, new CarState.Say(level, alert, s.running ? Names.brief(c, s.alert, s) : "",
                Names.title(c, Watched.of(s)), Names.help(c, s), Names.word(c, level), s.running ? Names.what(c, s.alert) : "",
                s.running ? Names.side(c, s.alert, s) : ""));
        redraw.changed(SystemClock.elapsedRealtime(), !alert.equals(told));
        told = alert;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (state == null || getWidth() == 0 || getHeight() == 0) return;
        long now = SystemClock.elapsedRealtime();
        boolean moving = painter.draw(canvas, getWidth(), getHeight(), state, now);
        redraw.drawn(now, SystemClock.elapsedRealtime(), moving);
    }
}
