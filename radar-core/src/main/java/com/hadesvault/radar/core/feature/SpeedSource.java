/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.function.Consumer;

/**
 * Speed of the car from GPS, only while Radar runs. Positions are used at once and never kept. Without the permission,
 * without GPS or without reception the speed is unknown. Main thread only.
 */
public final class SpeedSource {
    /** Hears about each answer of GPS that was good enough for the speed. */
    public interface Course {
        /** @param bearing NaN when not known. @param takenMs when it was measured, on the clock since the start of the player */
        void onAnswer(float bearing, long takenMs);
    }

    /** Also finds out that the user has just given the permission, or that answers stopped coming. */
    private static final long CHECK_MS = 1000;

    private final Context context;
    private final Consumer<Float> listener;
    private final Course course;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SpeedFilter filter = new SpeedFilter();
    private final Runnable check = this::check;
    private boolean started;
    private boolean asking;
    /** This player has no GPS or refuses it; asking again each second would not help. */
    private boolean refused;
    private float told = Float.NaN;

    /** All methods are needed: before API 30 they have no default. */
    private final LocationListener positions = new LocationListener() {
        @Override
        public void onLocationChanged(Location l) {
            if (!started) return;
            float error = l.hasSpeedAccuracy()
                    ? l.getSpeedAccuracyMetersPerSecond() : Float.NaN;
            long takenMs = l.getElapsedRealtimeNanos() / 1_000_000;
            tell(filter.position(l.hasSpeed() ? l.getSpeed() : Float.NaN, error,
                    l.hasAccuracy() ? l.getAccuracy() : Float.NaN, takenMs, SystemClock.elapsedRealtime()));
            if (filter.took()) course.onAnswer(l.hasBearing() ? l.getBearing() : Float.NaN, takenMs);
        }

        @Override
        public void onProviderDisabled(String provider) {
            filter.clear();
            if (started) tell(Float.NaN);
        }

        @Override
        public void onProviderEnabled(String provider) {
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onStatusChanged(String provider, int status, Bundle extras) {
        }
    };

    /**
     * @param listener gets km/h, or NaN as soon as the speed is not known any more
     * @param course   comes just after the listener
     */
    public SpeedSource(Context context, Consumer<Float> listener, Course course) {
        this.context = context;
        this.listener = listener;
        this.course = course;
    }

    /** Without the location permission the speed stays unknown until the user gives it. */
    public void start() {
        if (started) return;
        started = true;
        refused = false;
        filter.clear();
        told = Float.NaN;
        check();
    }

    public void stop() {
        if (!started) return;
        started = false;
        main.removeCallbacks(check);
        LocationManager gps = context.getSystemService(LocationManager.class);
        if (asking && gps != null) gps.removeUpdates(positions);
        asking = false;
        filter.clear();
    }

    private void check() {
        if (!started) return;
        if (!asking && !refused) ask();
        tell(filter.speed(SystemClock.elapsedRealtime()));
        main.postDelayed(check, CHECK_MS);
    }

    private void ask() {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        LocationManager gps = context.getSystemService(LocationManager.class);
        try {
            if (gps == null || gps.getProvider(LocationManager.GPS_PROVIDER) == null) {
                refused = true;
                return;
            }
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, positions, Looper.getMainLooper());
            asking = true;
        } catch (SecurityException | IllegalArgumentException e) {
            // Taken back in this moment, or a player without real GPS. The features then say that the speed is unknown.
            refused = true;
        }
    }

    private void tell(float kmh) {
        if (Float.compare(kmh, told) == 0) return;
        told = kmh;
        listener.accept(kmh);
    }
}
