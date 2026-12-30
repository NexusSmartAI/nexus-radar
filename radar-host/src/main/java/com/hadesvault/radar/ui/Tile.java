/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hadesvault.radar.host.R;

/** An icon with a word below. For the main navigation and the tools of the live screen. */
final class Tile extends LinearLayout {
    private final ImageView icon;
    private final TextView label;
    private int shown;

    Tile(Context c, int image, int text, int areaColor, int color, Runnable tap) {
        super(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setMinimumHeight(Look.dp(c, Look.TOUCH));
        int pad = Look.dp(c, 4);
        setPadding(pad, pad, pad, pad);
        icon = Look.icon(c, image, color);
        shown = image;
        label = Look.text(c, c.getText(text), Look.SMALL, color);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        int size = Look.dp(c, Look.ICON);
        addView(icon, new LayoutParams(size, size));
        addView(label, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Look.touch(this, areaColor, tap);
    }

    void show(int image, int text) {
        if (shown != image) icon.setImageResource(image);
        shown = image;
        Look.set(label, getContext().getText(text));
    }

    /** Marks the page that is open. The colour is not the only sign: the area behind it changes too. */
    void choose(boolean on) {
        Context c = getContext();
        int color = c.getColor(on ? R.color.on_accent : R.color.text_dim);
        icon.setImageTintList(ColorStateList.valueOf(color));
        label.setTextColor(color);
        setBackgroundTintList(ColorStateList.valueOf(c.getColor(on ? R.color.accent : R.color.surface)));
        setSelected(on);
    }
}
