/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Process;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** Knows whether a screen of Radar itself is visible; then the floating window is not needed. Main thread, except where a comment says otherwise. */
final class OpenScreens implements Application.ActivityLifecycleCallbacks {
    private static OpenScreens one;

    private final Set<Activity> visible = Collections.newSetFromMap(new IdentityHashMap<>());

    private OpenScreens() {
    }

    /** @param from whoever starts Radar; a screen that does so is visible */
    static OpenScreens of(Context from) {
        if (one == null) {
            one = new OpenScreens();
            ((Application) from.getApplicationContext()).registerActivityLifecycleCallbacks(one);
            if (from instanceof Activity && !((Activity) from).isDestroyed()) one.visible.add((Activity) from);
        }
        return one;
    }

    boolean any() {
        return !visible.isEmpty();
    }

    /** The same for the whole app, also when its screen belongs to another process: a launcher that Radar is built into. Any thread. */
    static boolean inFront(Context c) {
        ActivityManager m = c.getSystemService(ActivityManager.class);
        List<ActivityManager.RunningAppProcessInfo> own = m == null ? null : m.getRunningAppProcesses();
        if (own == null) return false;
        for (ActivityManager.RunningAppProcessInfo p : own) {
            // A service with a notification, like Radar itself, counts a little less.
            if (p.uid == Process.myUid() && p.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) return true;
        }
        return false;
    }

    @Override
    public void onActivityStarted(Activity a) {
        visible.add(a);
    }

    @Override
    public void onActivityStopped(Activity a) {
        visible.remove(a);
    }

    @Override
    public void onActivityDestroyed(Activity a) {
        visible.remove(a);
    }

    @Override
    public void onActivityCreated(Activity a, Bundle saved) {
    }

    @Override
    public void onActivityResumed(Activity a) {
    }

    @Override
    public void onActivityPaused(Activity a) {
    }

    @Override
    public void onActivitySaveInstanceState(Activity a, Bundle out) {
    }
}
