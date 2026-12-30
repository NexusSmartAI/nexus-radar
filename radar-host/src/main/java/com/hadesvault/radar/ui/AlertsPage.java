/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.graphics.drawable.GradientDrawable;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.RadarSettings;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.feature.AlertLevel;

import java.util.Date;

/** What the alerts look like, how many there are, and which ones were shown. */
final class AlertsPage extends Page {
    private LinearLayout list;
    private int shown = -1;
    private AlertLog.Entry newest;
    private AlertLevel newestLevel;

    AlertsPage(MainActivity a) {
        super(a);
    }

    @Override
    View create() {
        RadarSettings o = a.radar().settings();
        LinearLayout l = Look.column(a);
        Look.add(l, Look.title(a, R.string.nav_alerts));
        Switch end = Rows.toggle(a, !o.muted);
        Look.add(l, new Rows.Row(a, R.drawable.ui_ic_sound_on, a.getText(R.string.set_sound), end, () -> {
            o.muted = !o.muted;
            end.setChecked(!o.muted);
            a.radar().save();
        }));
        Rows.choice(l, R.drawable.ui_ic_alerts, R.string.set_sensitivity,
                () -> a.getString(o.sensitivity == 0 ? R.string.sensitivity_low
                        : o.sensitivity == 1 ? R.string.sensitivity_normal : R.string.sensitivity_high), () -> {
                    o.sensitivity = (o.sensitivity + 1) % 3;
                    a.radar().save();
                }).detail(a.getText(R.string.set_sensitivity_text));

        Rows.head(l, R.string.levels_title);
        level(l, AlertLevel.NOTICE, R.string.level_notice);
        level(l, AlertLevel.WARNING, R.string.level_warning);
        level(l, AlertLevel.DANGER, R.string.level_danger);
        Look.add(l, Look.text(a, a.getText(R.string.main_running_text), Look.TEXT, R.color.text));

        Rows.head(l, R.string.log_title);
        Look.add(l, Look.text(a, a.getText(R.string.log_text), Look.SMALL, R.color.text_dim));
        list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        Look.add(l, list);
        return Look.scroll(l);
    }

    /** A small dark picture with the border of this level. */
    private void level(LinearLayout l, AlertLevel level, int text) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        View sample = new View(a);
        GradientDrawable d = new GradientDrawable();
        d.setColor(Marks.PLATE | 0xFF000000);
        // A notice has no border, only a coloured box around what was seen.
        int border = OverlayView.border(level);
        d.setStroke(Look.dp(a, border == 0 ? 2 : border / 2f), Marks.color(level));
        sample.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Look.dp(a, 72), Look.dp(a, 48));
        lp.rightMargin = Look.dp(a, 16);
        row.addView(sample, lp);
        row.addView(Look.text(a, a.getText(text), Look.TEXT, R.color.text),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Look.add(l, row);
    }

    @Override
    void show(RadarState state) {
        AlertLog.Entry first = a.log().entries().isEmpty() ? null : a.log().entries().iterator().next();
        int size = a.log().entries().size();
        AlertLevel level = first == null ? null : first.level;
        if (size == shown && first == newest && level == newestLevel) return;
        shown = size;
        newest = first;
        newestLevel = level;
        list.removeAllViews();
        if (size == 0) list.addView(Look.text(a, a.getText(R.string.log_empty), Look.TEXT, R.color.text));
        for (AlertLog.Entry e : a.log().entries()) {
            TextView row = Look.text(a, a.getString(R.string.log_line,
                    DateFormat.getTimeFormat(a).format(new Date(e.at)), e.text), Look.TEXT,
                    e.level == AlertLevel.DANGER ? R.color.danger
                            : e.level == AlertLevel.WARNING ? R.color.warning : R.color.text);
            row.setPadding(0, 0, 0, Look.dp(a, 8));
            list.addView(row);
        }
    }
}
