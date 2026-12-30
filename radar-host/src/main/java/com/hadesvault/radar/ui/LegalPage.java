/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.res.AssetManager;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.Base;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** The notice and all licences, from the files that the build puts into the app. Shown in parts, because they are long. */
final class LegalPage extends Page {
    private static final String[] FILES = {"NOTICE", "LICENSE", "onnxruntime.txt", "onnxruntime_third_party.txt"};
    private static final int PART = 12_000;

    private TextView text;
    private TextView next;
    private View page;
    private String all;
    /** Where the shown part ends. */
    private int end;
    private boolean started;

    LegalPage(MainActivity a) {
        super(a);
    }

    @Override
    View create() {
        LinearLayout l = Look.column(a);
        Look.add(l, Look.title(a, R.string.legal_title));
        Look.add(l, Look.button(a, R.drawable.ui_ic_back, R.string.back, false, () -> a.open(MainActivity.ABOUT)));
        text = Look.add(Look.card(l), Look.text(a, "", Look.SMALL, R.color.text));
        next = Look.add(l, Look.button(a, R.drawable.ui_ic_report, R.string.legal_next, false, this::next));
        Look.visible(next, false);
        return page = Look.scroll(l);
    }

    @Override
    void start() {
        started = true;
        AssetManager files = a.getApplicationContext().getAssets();
        Base base = Base.of(a.getApplicationContext());
        base.io(() -> {
            String read = null;
            try {
                StringBuilder b = new StringBuilder();
                for (String f : FILES) b.append(read(files, "legal/" + f)).append("\n\n");
                read = b.toString();
            } catch (IOException e) {
                base.report("legal", e);
            }
            String done = read;
            base.main(() -> {
                if (!started) return;
                all = done;
                end = 0;
                if (done == null) text.setText(R.string.legal_failed);
                else next();
            });
        });
    }

    /** The next part, up to the end of a line; after the last one the first again. */
    private void next() {
        int from = end >= all.length() ? 0 : end;
        int line = all.indexOf('\n', from + PART);
        end = line < 0 ? all.length() : line + 1;
        text.setText(all.substring(from, end));
        Look.visible(next, true);
        page.scrollTo(0, 0);
    }

    @Override
    void stop() {
        started = false;
        all = null;
    }

    private static String read(AssetManager files, String name) throws IOException {
        try (InputStream in = files.open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[4096];
            for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
            return out.toString("UTF-8");
        }
    }
}
