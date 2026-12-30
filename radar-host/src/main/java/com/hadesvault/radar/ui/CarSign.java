/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.source.Place;

/** A car from above, front up, with a ring of views around it. One place can be lit. */
final class CarSign extends View {
    private static final Place[] SIDES = {Place.FRONT, Place.RIGHT, Place.REAR, Place.LEFT};

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path car = new Path();
    private final RectF box = new RectF();
    private Place lit;
    private int litColor;
    private int quiet;
    private float unit;

    /** A button with the car, one side of it lit, and the name of that side. */
    static View tile(Context c, Place p, boolean chosen, Runnable tap) {
        LinearLayout tile = new LinearLayout(c);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        int pad = Look.dp(c, 8);
        tile.setPadding(pad, pad, pad, pad);
        CarSign sign = new CarSign(c);
        sign.colors(chosen ? R.color.on_accent : R.color.accent, chosen ? R.color.on_accent : R.color.text_dim);
        sign.light(p);
        int size = Look.dp(c, 52);
        tile.addView(sign, new LinearLayout.LayoutParams(size, size));
        TextView name = Look.text(c, c.getText(Names.of(p)), Look.SMALL, chosen ? R.color.on_accent : R.color.text);
        name.setGravity(Gravity.CENTER);
        tile.addView(name);
        Look.touch(tile, chosen ? R.color.accent : R.color.raised, tap);
        tile.setSelected(chosen);
        return tile;
    }

    CarSign(Context c) {
        super(c);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        body.setStyle(Paint.Style.STROKE);
        body.setStrokeJoin(Paint.Join.ROUND);
        body.setStrokeCap(Paint.Cap.ROUND);
        colors(R.color.accent, R.color.text_dim);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void colors(int litRes, int restRes) {
        int now = getContext().getColor(litRes);
        int rest = getContext().getColor(restRes);
        if (now == litColor && body.getColor() == rest) return;
        litColor = now;
        body.setColor(rest);
        quiet = rest & 0xFFFFFF | 0x55000000;
        invalidate();
    }

    /** @param place null when no side is meant */
    void light(Place place) {
        if (lit == place) return;
        lit = place;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        unit = Math.min(w, h) / 48f;
        float x = w / 2f;
        float y = h / 2f;
        box.set(x - 20 * unit, y - 20 * unit, x + 20 * unit, y + 20 * unit);
        body.setStrokeWidth(2 * unit);
        car.rewind();
        car.moveTo(x - 6 * unit, y - 7 * unit);
        car.quadTo(x - 6 * unit, y - 12 * unit, x, y - 12 * unit);
        car.quadTo(x + 6 * unit, y - 12 * unit, x + 6 * unit, y - 7 * unit);
        car.lineTo(x + 6 * unit, y + 8 * unit);
        car.quadTo(x + 6 * unit, y + 12 * unit, x, y + 12 * unit);
        car.quadTo(x - 6 * unit, y + 12 * unit, x - 6 * unit, y + 8 * unit);
        car.close();
        // The windscreen shows where the front is.
        car.moveTo(x - 3.5f * unit, y - 3.5f * unit);
        car.quadTo(x, y - 6 * unit, x + 3.5f * unit, y - 3.5f * unit);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        for (Place p : SIDES) {
            boolean on = lit == p || lit == Place.TOP;
            ring.setColor(on ? litColor : quiet);
            ring.setStrokeWidth((on ? 5 : 2.5f) * unit);
            canvas.drawArc(box, SignShape.start(p), SignShape.sweep(p), false, ring);
        }
        canvas.drawPath(car, body);
        if (lit == Place.INSIDE) {
            ring.setColor(litColor);
            ring.setStrokeWidth(6 * unit);
            canvas.drawPoint(box.centerX(), box.centerY() + 3 * unit, ring);
        }
    }
}
