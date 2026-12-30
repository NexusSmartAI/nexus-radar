/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.net.Uri;
import android.widget.Toast;

import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.Base;
import com.hadesvault.radar.core.FaultReport;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Writes the fault report to where the user wants it. */
final class ReportFile {
    static final String NAME = "nexus-radar-report.txt";

    private ReportFile() {
    }

    /** @param to null writes to the app's own folder on the shared storage */
    static void write(MainActivity a, Uri to) {
        Context app = a.getApplicationContext();
        Base base = Base.of(app);
        String version = a.version();
        base.io(() -> {
            String place = null;
            try {
                byte[] text = FaultReport.build(app, version).getBytes(StandardCharsets.UTF_8);
                File dir = to == null ? app.getExternalFilesDir(null) : null;
                File file = dir == null ? null : new File(dir, NAME);
                if (to != null || file != null) {
                    try (OutputStream out = to != null ? app.getContentResolver().openOutputStream(to, "wt")
                            : new FileOutputStream(file)) {
                        if (out == null) throw new IOException();
                        out.write(text);
                    }
                    place = file == null ? "" : file.getPath();
                }
            } catch (IOException | RuntimeException e) {
                base.report("export", e);
            }
            String done = place;
            base.main(() -> Toast.makeText(app, done == null ? app.getText(R.string.export_failed)
                    : done.isEmpty() ? app.getText(R.string.export_done)
                    : app.getString(R.string.export_done_at, done), Toast.LENGTH_LONG).show());
        });
    }
}
