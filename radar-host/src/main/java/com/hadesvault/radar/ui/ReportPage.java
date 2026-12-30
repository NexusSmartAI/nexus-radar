/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.Base;
import com.hadesvault.radar.core.FaultReport;

/** Shows the whole fault report before the user saves it. */
final class ReportPage extends Page {
    private TextView text;
    private boolean started;

    ReportPage(MainActivity a) {
        super(a);
    }

    @Override
    View create() {
        LinearLayout l = Look.column(a);
        Look.add(l, Look.title(a, R.string.report_title));
        Look.add(l, Look.text(a, a.getText(R.string.export_text), Look.TEXT, R.color.text_dim));
        Look.add(l, Look.button(a, R.drawable.ui_ic_report, R.string.export, true, a::saveReport));
        Look.add(l, Look.button(a, R.drawable.ui_ic_back, R.string.back, false, () -> a.open(MainActivity.SETTINGS)));
        LinearLayout card = Look.card(l);
        text = Look.text(a, a.getText(R.string.report_reading), Look.SMALL, R.color.text);
        text.setTypeface(Typeface.MONOSPACE);
        Look.add(card, text);
        return Look.scroll(l);
    }

    @Override
    void start() {
        started = true;
        Context app = a.getApplicationContext();
        Base base = Base.of(app);
        String version = a.version();
        base.io(() -> {
            String report = null;
            try {
                report = FaultReport.build(app, version);
            } catch (RuntimeException e) {
                base.report("report", e);
            }
            String done = report;
            base.main(() -> {
                if (started) text.setText(done == null ? a.getText(R.string.report_failed) : done);
            });
        });
    }

    @Override
    void stop() {
        started = false;
    }
}
