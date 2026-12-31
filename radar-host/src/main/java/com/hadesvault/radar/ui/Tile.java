/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hadesvault.radar.host.R;

/**
 * An icon with a word below. For the main navigation and the tools of the live screen. A tool is either a button, whose word
 * says what a tap does, or a switch, whose word says what it switches; a small drawn switch beside its icon tells them apart.
 */
final class Tile extends LinearLayout {
    private final ImageView icon;
    private final TextView label;
    private final LinearLayout head;
    /** Null for a button. */
    private SwitchMark mark;
    private int shown;
    private int area;

    Tile(Context c, int image, int text, int areaColor, int color, Runnable tap) {
        super(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setMinimumHeight(Look.dp(c, Look.TOUCH));
        int pad = Look.dp(c, 4);
        setPadding(pad, pad, pad, pad);
        icon = Look.icon(c, image, color);
        shown = image;
        area = areaColor;
        label = Look.text(c, c.getText(text), Look.SMALL, color);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        int size = Look.dp(c, Look.ICON);
        head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER);
        head.addView(icon, new LayoutParams(size, size));
        addView(head, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(label, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Look.touch(this, areaColor, tap);
    }

    void show(int image, int text) {
        if (shown != image) icon.setImageResource(image);
        shown = image;
        Look.set(label, getContext().getText(text));
    }

    /** For a switch: what is on now. */
    void on(boolean on) {
        Context c = getContext();
        if (mark == null) {
            mark = new SwitchMark(c);
            LayoutParams lp = new LayoutParams(Look.dp(c, 34), Look.dp(c, 20));
            lp.leftMargin = Look.dp(c, 6);
            head.addView(mark, lp);
        } else if (mark.on == on) {
            return;
        }
        mark.on = on;
        mark.invalidate();
        setContentDescription(c.getString(on ? R.string.switch_on : R.string.switch_off, label.getText()));
    }

    /** Another kind of button. */
    void look(int areaColor, int color) {
        if (area == areaColor) return;
        area = areaColor;
        Context c = getContext();
        icon.setImageTintList(ColorStateList.valueOf(c.getColor(color)));
        label.setTextColor(c.getColor(color));
        setBackgroundTintList(ColorStateList.valueOf(c.getColor(areaColor)));
    }

    /** Marks the page that is open. The colour is not the only sign: the area behind it changes too. */
    void choose(boolean on) {
        Context c = getContext();
        icon.setImageTintList(ColorStateList.valueOf(c.getColor(on ? R.color.accent : R.color.text_dim)));
        label.setTextColor(c.getColor(on ? R.color.text : R.color.text_dim));
        setBackgroundTintList(ColorStateList.valueOf(c.getColor(on ? R.color.chosen : R.color.surface)));
        setSelected(on);
    }

    /** On: full, with the knob at the right. Off: only an outline, with the knob at the left. So the colour is not the only sign. */
    private static final class SwitchMark extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean on;

        SwitchMark(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float line = Look.dp(getContext(), 2);
            float half = getHeight() / 2f;
            paint.setColor(getContext().getColor(on ? R.color.accent : R.color.text_dim));
            paint.setStyle(on ? Paint.Style.FILL : Paint.Style.STROKE);
            paint.setStrokeWidth(line);
            float in = on ? 0 : line / 2;
            canvas.drawRoundRect(in, in, getWidth() - in, getHeight() - in, half, half, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(getContext().getColor(on ? R.color.on_accent : R.color.text_dim));
            canvas.drawCircle(on ? getWidth() - half : half, half, half - 2 * line, paint);
        }
    }
}
