/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import android.app.Application;

import com.hadesvault.radar.core.Base;

/** Keeps crash traces. The engine is created only when something asks for it. */
public final class RadarApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Base.of(this).catchCrashes();
    }
}
