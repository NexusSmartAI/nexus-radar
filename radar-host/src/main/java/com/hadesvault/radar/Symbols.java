/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import com.hadesvault.radar.host.R;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.Alert;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.FeatureId;

/**
 * The picture symbols of all things that Radar knows: persons, vehicles, animals, signs, plain words for them, and "something moved". A symbol is the
 * number of its Kind, or {@link #MOVED}. One object for each thread; the pictures behind it are shared. Drawing allocates
 * nothing.
 */
public final class Symbols {
    public static final int NONE = -1;
    /** Something moved, and nobody knows what it is. */
    public static final int MOVED = Kind.values().length;
    /** Pixels of the shared pictures; enough for the biggest size on a screen of a car. */
    private static final int SIDE = 128;
    private static Bitmap[] shared;

    private final Bitmap[] pictures;
    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF at = new RectF();

    public Symbols(Context c) {
        pictures = load(c.getApplicationContext());
    }

    private static synchronized Bitmap[] load(Context c) {
        if (shared != null) return shared;
        Bitmap[] all = new Bitmap[MOVED + 1];
        for (int i = 0; i < all.length; i++) {
            Drawable d = c.getDrawable(drawable(i));
            all[i] = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, SIDE, SIDE);
            d.draw(new Canvas(all[i]));
        }
        return shared = all;
    }

    /** NONE when a symbol would say nothing, for example for a dirty lens. */
    public static int of(Alert a) {
        if (a.level == AlertLevel.NONE) return NONE;
        if (a.kind != null) return a.kind.ordinal();
        return a.feature == FeatureId.MOVED_NEAR ? MOVED : NONE;
    }

    /** @return a drawable, 0 for NONE */
    public static int drawable(int symbol) {
        if (symbol == NONE) return 0;
        if (symbol == MOVED) return R.drawable.kind_moved;
        switch (Kind.values()[symbol]) {
            case PERSON: return R.drawable.kind_person;
            case BICYCLE: return R.drawable.kind_bicycle;
            case CAR: return R.drawable.kind_car;
            case MOTORCYCLE: return R.drawable.kind_motorcycle;
            case BUS: return R.drawable.kind_bus;
            case TRUCK: return R.drawable.kind_truck;
            case TRAIN: return R.drawable.kind_train;
            case DOG: return R.drawable.kind_dog;
            case CAT: return R.drawable.kind_cat;
            case COW: return R.drawable.kind_cow;
            case ELEPHANT: return R.drawable.kind_elephant;
            case HORSE: return R.drawable.kind_horse;
            case SHEEP: return R.drawable.kind_sheep;
            case VEHICLE: case VEHICLE_OR_CYCLE: return R.drawable.kind_vehicle;
            case VAN: return R.drawable.kind_van;
            case THREE_WHEELER: return R.drawable.kind_three_wheeler;
            case ANIMAL: return R.drawable.kind_animal;
            case TRAFFIC_LIGHT: return R.drawable.kind_traffic_light;
            case STOP_SIGN: return R.drawable.kind_stop_sign;
            case ROAD_SIGN: return R.drawable.kind_road_sign;
            case CONE: return R.drawable.kind_cone;
            case POLE: return R.drawable.kind_pole;
            case KERB: return R.drawable.kind_kerb;
            case BARRIER: return R.drawable.kind_barrier;
            case POTHOLE: return R.drawable.kind_pothole;
            case SPEED_HUMP: return R.drawable.kind_speed_hump;
            default: return R.drawable.kind_object;
        }
    }

    public void draw(Canvas c, int symbol, float left, float top, float size) {
        draw(c, symbol, left, top, size, smooth);
    }

    /** @param with for example with other colours */
    public void draw(Canvas c, int symbol, float left, float top, float size, Paint with) {
        at.set(left, top, left + size, top + size);
        c.drawBitmap(pictures[symbol], null, at, with);
    }
}
