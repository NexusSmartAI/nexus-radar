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
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private Look() {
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
        t.setTextColor(c.getColor(colorRes));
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
        v.setImageTintList(ColorStateList.valueOf(c.getColor(colorRes)));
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
            d.setTint(c.getColor(color));
            d.setBounds(0, 0, dp(c, ICON), dp(c, ICON));
            t.setCompoundDrawables(d, null, null, null);
            t.setCompoundDrawablePadding(dp(c, GAP));
        }
        touch(t, main ? R.color.accent : R.color.raised, tap);
        return t;
    }

    /** Gives the view a coloured, rounded area that reacts to taps. */
    static void touch(View v, int colorRes, Runnable tap) {
        Context c = v.getContext();
        int press = (c.getColor(R.color.text) & 0xFFFFFF) | 0x33000000;
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(press), area(c, colorRes), null));
        v.setFocusable(true);
        v.setOnClickListener(x -> tap.run());
    }

    static GradientDrawable area(Context c, int colorRes) {
        GradientDrawable area = new GradientDrawable();
        area.setColor(c.getColor(colorRes));
        area.setCornerRadius(dp(c, 14));
        return area;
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
