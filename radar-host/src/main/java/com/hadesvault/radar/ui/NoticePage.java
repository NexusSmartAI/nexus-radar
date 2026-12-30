/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hadesvault.radar.RadarNeeds;
import com.hadesvault.radar.core.source.CameraGuard;
import com.hadesvault.radar.host.R;

/** First start: says what the app can not do, before anything else. The button is always in sight. */
final class NoticePage extends Page {
    NoticePage(MainActivity a) {
        super(a);
    }

    @Override
    View create() {
        LinearLayout text = Look.column(a);
        Look.add(text, Look.title(a, R.string.notice_title));
        point(text, R.drawable.ui_ic_about, R.string.notice_text, R.color.text);
        // With the recorder Radar opens no camera, so there is nothing that the reversing picture could suffer from.
        boolean recorder = RadarNeeds.readsRecorder(a);
        if (!recorder) point(text, R.drawable.ui_ic_reversing, CameraGuard.forbidden(a) ? R.string.notice_unknown
                : R.string.reverse_warning, R.color.warning);
        point(text, R.drawable.ui_ic_cameras, recorder ? R.string.notice_recorder : R.string.notice_privacy, R.color.text);

        LinearLayout all = new LinearLayout(a);
        all.setOrientation(LinearLayout.VERTICAL);
        Look.fill(all, Look.scroll(text));
        TextView accept = Look.button(a, 0, R.string.notice_accept, true, a::noticeRead);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        int gap = Look.dp(a, Look.GAP);
        lp.setMargins(gap, gap / 2, gap, gap);
        all.addView(accept, lp);
        return all;
    }

    private void point(LinearLayout to, int icon, int text, int color) {
        LinearLayout row = new LinearLayout(a);
        int size = Look.dp(a, Look.ICON);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.rightMargin = Look.dp(a, 16);
        row.addView(Look.icon(a, icon, color), lp);
        row.addView(Look.text(a, a.getText(text), Look.TEXT, color),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Look.add(to, row);
    }

    @Override
    boolean navigation() {
        return false;
    }
}
