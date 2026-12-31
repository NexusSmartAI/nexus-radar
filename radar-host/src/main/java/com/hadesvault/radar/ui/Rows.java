/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import com.hadesvault.radar.host.R;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Rows for settings, features and set-up. */
final class Rows {
    private Rows() {
    }

    /** Icon, name, a second line and something at the end. */
    static final class Row extends LinearLayout {
        final ImageView icon;
        final TextView name;
        final TextView detail;
        private int shown;

        /** @param image 0 for none. @param end may be null */
        Row(Context c, int image, CharSequence title, View end, Runnable tap) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(Look.dp(c, Look.TOUCH));
            int pad = Look.dp(c, 14);
            setPadding(pad, pad / 2, pad, pad / 2);
            icon = Look.icon(c, image, R.color.text_dim);
            shown = image;
            int size = Look.dp(c, Look.ICON);
            LayoutParams lp = new LayoutParams(size, size);
            lp.rightMargin = pad;
            addView(icon, lp);
            Look.visible(icon, image != 0);
            LinearLayout texts = new LinearLayout(c);
            texts.setOrientation(VERTICAL);
            name = Look.text(c, title, Look.TEXT, R.color.text);
            detail = Look.text(c, "", Look.SMALL, R.color.text_dim);
            detail.setVisibility(GONE);
            texts.addView(name);
            texts.addView(detail);
            addView(texts, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (end != null) {
                LayoutParams endLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                endLp.leftMargin = pad;
                addView(end, endLp);
            }
            Look.touch(this, R.color.surface, tap);
        }

        void detail(CharSequence text) {
            Look.set(detail, text);
            Look.visible(detail, text.length() > 0);
        }

        void icon(int image, int colorRes) {
            if (shown == image) return;
            shown = image;
            icon.setImageResource(image);
            icon.setImageTintList(android.content.res.ColorStateList.valueOf(Look.color(colorRes)));
        }
    }

    static void head(LinearLayout l, int text) {
        TextView t = Look.title(l.getContext(), text);
        t.setPadding(0, l.getChildCount() == 0 ? 0 : Look.dp(l.getContext(), Look.GAP), 0, 0);
        Look.add(l, t);
    }

    /** Leads to something else. */
    static Row link(LinearLayout l, int icon, int name, Runnable tap) {
        return Look.add(l, new Row(l.getContext(), icon, l.getContext().getText(name), null, tap));
    }

    /** A row that goes to the next value with each tap. Only for what cannot stand side by side. */
    static void choice(LinearLayout l, int icon, int name, Supplier<String> value, Runnable next) {
        Context c = l.getContext();
        TextView now = Look.text(c, value.get(), Look.TEXT, R.color.accent);
        Look.add(l, new Row(c, icon, c.getText(name), now, () -> {
            next.run();
            Look.set(now, value.get());
        }));
    }

    /** All answers side by side, and one tap chooses. */
    static final class Choice extends LinearLayout {
        private final TextView[] answers;
        private final IntSupplier now;

        /** @param detail 0 for none. @param now which answer holds; another number for none of them */
        Choice(Context c, int name, int detail, int[] labels, IntSupplier now, IntConsumer choose) {
            super(c);
            this.now = now;
            setOrientation(VERTICAL);
            int pad = Look.dp(c, 14);
            setPadding(pad, pad, pad, pad);
            setBackground(Look.area(c, R.color.surface));
            addView(Look.text(c, c.getText(name), Look.TEXT, R.color.text));
            if (detail != 0) addView(Look.text(c, c.getText(detail), Look.SMALL, R.color.text_dim));
            LinearLayout row = new LinearLayout(c);
            int in = Look.dp(c, 4);
            row.setPadding(in, in, in, in);
            row.setBackground(Look.well(c));
            answers = new TextView[labels.length];
            for (int i = 0; i < labels.length; i++) {
                int mine = i;
                answers[i] = Look.answer(c, labels[i], () -> {
                    if (now.getAsInt() == mine) return;
                    choose.accept(mine);
                    show();
                });
                LayoutParams lp = new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
                if (i > 0) lp.leftMargin = in;
                row.addView(answers[i], lp);
            }
            LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Look.dp(c, 10);
            addView(row, lp);
            show();
        }

        /** Shows the value once more after it has changed by itself. */
        void show() {
            for (int i = 0; i < answers.length; i++) Look.chosen(answers[i], i == now.getAsInt());
        }

        void offer(int answer, boolean on) {
            Look.visible(answers[answer], on);
        }
    }

    /** Only shows; the row takes the tap. */
    static Switch toggle(Context c, boolean on) {
        Switch s = new Switch(c);
        // Without this Android takes its own colour, which belongs to none of the themes.
        int accent = Look.color(R.color.accent);
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{accent, Look.color(R.color.text_dim)}));
        s.setTrackTintList(new ColorStateList(states, new int[]{accent & 0xFFFFFF | 110 << 24, Look.color(R.color.line)}));
        s.setChecked(on);
        s.setClickable(false);
        s.setFocusable(false);
        return s;
    }

    /** A number with "less" and "more". set must keep the value in its limits. */
    static Runnable steps(LinearLayout l, int name, IntSupplier value, IntConsumer set, int step) {
        Context c = l.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView text = Look.text(c, "", Look.TEXT, R.color.text);
        Runnable show = () -> Look.set(text, c.getString(name, value.getAsInt()));
        show.run();
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        for (int sign = -1; sign <= 1; sign += 2) {
            int by = sign * step;
            LinearLayout b = new LinearLayout(c);
            b.setGravity(Gravity.CENTER);
            int size = Look.dp(c, Look.ICON);
            b.addView(Look.icon(c, sign < 0 ? R.drawable.ui_ic_less : R.drawable.ui_ic_more, R.color.text),
                    new LinearLayout.LayoutParams(size, size));
            Look.touch(b, R.color.raised, () -> {
                set.accept(value.getAsInt() + by);
                show.run();
            });
            b.setContentDescription(c.getText(sign < 0 ? R.string.less : R.string.more));
            int touch = Look.dp(c, Look.TOUCH);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(touch, touch);
            lp.leftMargin = Look.dp(c, 8);
            row.addView(b, lp);
        }
        Look.add(l, row);
        return show;
    }
}
