/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.hadesvault.radar.RadarNeeds;
import com.hadesvault.radar.host.R;

/** Who made the app, and the notices. Inside a launcher only the notices: name and version are on its own page. */
final class AboutPage extends Page {
    AboutPage(MainActivity a) {
        super(a);
    }

    @Override
    View create() {
        LinearLayout l = Look.column(a);
        if (MainActivity.host().ownApp()) app(l);
        else Look.add(l, Look.title(a, R.string.about_title));
        part(l, R.string.about_aid_title, R.string.notice_text);
        // As in the first notice: nothing about opening cameras where Radar opens none.
        boolean recorder = RadarNeeds.readsRecorder(a);
        if (!recorder) part(l, R.string.setup_reverse_title, R.string.reverse_warning);
        part(l, R.string.about_privacy_title, recorder ? R.string.notice_recorder : R.string.notice_privacy);
        part(l, R.string.about_model_title, R.string.about_model);
        part(l, R.string.about_permissions_title, R.string.about_permissions);
        LinearLayout licence = part(l, R.string.about_licence_title, R.string.about_licence);
        Look.add(licence, Look.button(a, R.drawable.ui_ic_report, R.string.legal_read, false,
                () -> a.open(MainActivity.LEGAL)));
        Look.add(l, Look.button(a, R.drawable.ui_ic_back, R.string.back, false, () -> a.open(MainActivity.SETTINGS)));
        return Look.scroll(l);
    }

    private void app(LinearLayout l) {
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(a);
        icon.setImageResource(a.getApplicationInfo().icon);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = Look.dp(a, 80);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.rightMargin = Look.dp(a, 16);
        top.addView(icon, lp);
        LinearLayout names = new LinearLayout(a);
        names.setOrientation(LinearLayout.VERTICAL);
        names.addView(Look.title(a, R.string.app_name));
        names.addView(Look.text(a, a.getString(R.string.about_version, a.version()), Look.TEXT, R.color.text_dim));
        names.addView(Look.text(a, a.getText(R.string.about_maker), Look.TEXT, R.color.text));
        top.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Look.add(l, top);
    }

    private LinearLayout part(LinearLayout l, int title, int text) {
        LinearLayout card = Look.card(l);
        Look.add(card, Look.title(a, title));
        Look.add(card, Look.text(a, a.getText(text), Look.TEXT, R.color.text_dim));
        return card;
    }
}
