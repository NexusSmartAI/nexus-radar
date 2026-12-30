/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

import com.hadesvault.radar.core.car.Attention;
import com.hadesvault.radar.core.car.Turn;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.Reversing;
import com.hadesvault.radar.ui.RadarPages;

/**
 * What differs between the apps that Radar is built into. This class itself stands for the separate app NexusRadar. A
 * launcher names its own host in Application.onCreate(), in the process in which Radar runs, before anything else of Radar.
 * Its words are not here: a text of the app with the same name replaces the one of the library.
 */
public class RadarHost {
    private static RadarHost current = new RadarHost();

    public static void use(RadarHost host) {
        current = host;
    }

    public static RadarHost get() {
        return current;
    }

    /**
     * True for the separate app: it chooses its colours itself, lets other apps show the panel, and says its name and
     * version. A launcher tells its colours, shows the panel only to itself, and has pages of its own about the app.
     */
    public boolean ownApp() {
        return true;
    }

    /** Opens the pages of Radar from outside of them: from the notification, the widget and the floating window. */
    public Intent pages(Context c) {
        // The way of the app icon, so that Android brings back what is open.
        Intent own = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        return own != null ? own : RadarPages.intent(c);
    }

    /** For the fault report. */
    public String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    /**
     * Another installed app with a Radar of its own, or null. Two of them would take the cameras from each other, so this one
     * does not start then. Any thread.
     */
    public String otherRadar(Context c) {
        return null;
    }

    /**
     * Whether the car drives backwards. Some players tell it, but there is no common way, so the separate app does not know it.
     * Asked about twice a second while Radar runs, so it must be quick. Main thread.
     */
    public Reversing reversing() {
        return Reversing.UNKNOWN;
    }

    /**
     * The view that the car asks for now, for the live page: REAR while reversing, LEFT or RIGHT with the turn signal of that
     * side, else null. Only a hint: the driver can choose another view. Asked about four times a second. Main thread.
     *
     * @param signal what Radar has read; the same for every app that Radar is built into
     */
    public Place wantedView(Turn signal) {
        return Attention.of(signal, reversing() == Reversing.YES).first();
    }

    /** Radar has begun to run. Main thread. */
    public void started(Context c) {
    }

    /** The owner has switched "start with the car" on or off. Main thread. */
    public void startsWithCar(Context c, boolean on) {
    }
}
