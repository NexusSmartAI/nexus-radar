/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.hadesvault.radar.host.R;

/** The few view types of this app. */
final class Look {
    /** Text sizes, sp. SMALL is for labels below icons and for long explanations. */
    static final int SMALL = 15;
    static final int TEXT = 18;
    static final int TITLE = 23;
    /** Smallest touch target, dp. */
    static final int TOUCH = 64;
    static final int GAP = 12;
    static final int ICON = 28;
    /** Corners of areas and of everything that can be tapped, dp. */
    private static final int RADIUS = 20;
    private static final int KEY_RADIUS = 14;
    private static final int ANSWER_RADIUS = 11;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private Look() {
    }

    /** @param res one of R.color, which every theme has in its own way */
    static int color(int res) {
        return Skin.now().color(res);
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static float sp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.getResources().getDisplayMetrics());
    }

    static TextView text(Context c, CharSequence s, int size, int colorRes) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(color(colorRes));
        if (size == TITLE) t.setTypeface(MEDIUM);
        return t;
    }

    static TextView title(Context c, int text) {
        TextView t = text(c, c.getText(text), TITLE, R.color.text);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        return t;
    }

    static ImageView icon(Context c, int icon, int colorRes) {
        ImageView v = new ImageView(c);
        v.setImageResource(icon);
        v.setImageTintList(ColorStateList.valueOf(color(colorRes)));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    /** @param icon 0 for none. @param main for the one thing to do on this screen */
    static TextView button(Context c, int icon, int label, boolean main, Runnable tap) {
        int color = main ? R.color.on_accent : R.color.text;
        TextView t = text(c, c.getText(label), TEXT, color);
        t.setTypeface(MEDIUM);
        t.setGravity(icon == 0 ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(c, TOUCH));
        t.setMinWidth(dp(c, TOUCH));
        t.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
        if (icon != 0) {
            Drawable d = c.getDrawable(icon).mutate();
            d.setTint(color(color));
            d.setBounds(0, 0, dp(c, ICON), dp(c, ICON));
            t.setCompoundDrawables(d, null, null, null);
            t.setCompoundDrawablePadding(dp(c, GAP));
        }
        touch(t, main ? R.color.accent : R.color.raised, tap);
        return t;
    }

    /** Gives the view the look of a tile or a key that reacts to taps. */
    static void touch(View v, int colorRes, Runnable tap) {
        ground(v, colorRes);
        v.setFocusable(true);
        v.setOnClickListener(x -> tap.run());
    }

    /** @param colorRes surface for a tile, another area colour for a raised key, 0 for a part of the tile around it */
    static void ground(View v, int colorRes) {
        Context c = v.getContext();
        boolean tile = colorRes == R.color.surface;
        v.setBackground(ripple(c, colorRes == 0 ? null : tile ? area(c, colorRes) : key(c, colorRes, KEY_RADIUS), tile ? RADIUS : KEY_RADIUS));
    }

    private static Drawable key(Context c, int colorRes, int radius) {
        GradientDrawable under = new GradientDrawable();
        under.setColor(0x40000000);
        under.setCornerRadius(dp(c, radius));
        LayerDrawable all = new LayerDrawable(new Drawable[]{under, face(c, Skin.now().pair(colorRes), radius)});
        // The shadow lies inside the bounds, so that no neighbour has to leave room for it.
        all.setLayerInset(0, 0, dp(c, 2), 0, 0);
        all.setLayerInset(1, 0, 0, 0, dp(c, 2));
        return all;
    }

    /** A sunken field behind answers that stand side by side. */
    static Drawable well(Context c) {
        GradientDrawable d = face(c, Skin.WELL, KEY_RADIUS);
        d.setStroke(dp(c, 1), 0x12FFFFFF);
        return d;
    }

    private static GradientDrawable face(Context c, int pair, int radius) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, Skin.now().gradient(pair));
        d.setCornerRadius(dp(c, radius));
        d.setStroke(dp(c, 1), 0x1CFFFFFF);
        return d;
    }

    private static Drawable ripple(Context c, Drawable content, int radius) {
        int press = (color(R.color.text) & 0xFFFFFF) | 0x33000000;
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(c, radius));
        return new RippleDrawable(ColorStateList.valueOf(press), content, mask);
    }

    /** A tile. */
    static GradientDrawable area(Context c, int colorRes) {
        return face(c, Skin.now().pair(colorRes), RADIUS);
    }

    /**
     * One of a few answers side by side in a well. The chosen one is a raised key in it, so that it can be told by its shape and
     * not only by its colour.
     */
    static TextView answer(Context c, int label, Runnable tap) {
        TextView t = text(c, c.getText(label), TEXT, R.color.text);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, TOUCH));
        t.setPadding(dp(c, 10), dp(c, 8), dp(c, 10), dp(c, 8));
        t.setFocusable(true);
        t.setOnClickListener(x -> tap.run());
        return t;
    }

    static void chosen(TextView answer, boolean on) {
        Context c = answer.getContext();
        answer.setBackground(ripple(c, on ? key(c, R.color.chosen, ANSWER_RADIUS) : null, ANSWER_RADIUS));
        answer.setTextColor(color(on ? R.color.text : R.color.text_dim));
        answer.setTypeface(on ? MEDIUM : Typeface.DEFAULT);
        // Android says "selected" then.
        answer.setSelected(on);
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, GAP);
        l.setPadding(p, p, p, p);
        return l;
    }

    /** A block of related rows. */
    static LinearLayout card(LinearLayout to) {
        LinearLayout l = column(to.getContext());
        l.setBackground(area(to.getContext(), R.color.surface));
        add(to, l);
        return l;
    }

    static ScrollView scroll(View content) {
        ScrollView s = new ScrollView(content.getContext());
        s.setFillViewport(true);
        s.addView(content);
        return s;
    }

    /** Full width, with a gap above. */
    static <T extends View> T add(LinearLayout to, T v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = to.getChildCount() == 0 ? 0 : dp(to.getContext(), GAP);
        to.addView(v, lp);
        return v;
    }

    /** The part takes this share of the free space along the layout. */
    static void fill(LinearLayout to, View v) {
        boolean flat = to.getOrientation() == LinearLayout.HORIZONTAL;
        int match = ViewGroup.LayoutParams.MATCH_PARENT;
        to.addView(v, new LinearLayout.LayoutParams(flat ? 0 : match, flat ? match : 0, 1));
    }

    /** Changes the text only when it is new, so that nothing is laid out again four times a second. */
    static void set(TextView v, CharSequence text) {
        if (!text.toString().contentEquals(v.getText())) v.setText(text);
    }

    static void visible(View v, boolean on) {
        int now = on ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != now) v.setVisibility(now);
    }
}
