package com.hadesvault.radar.ui;

import android.content.res.AssetManager;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hadesvault.radar.R;
import com.hadesvault.radar.core.Base;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** The notice and the whole licence, from the files NOTICE and LICENSE that the build puts into the app. */
final class LegalPage extends Page {
    private TextView text;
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
        return Look.scroll(l);
    }

    @Override
    void start() {
        started = true;
        AssetManager files = a.getApplicationContext().getAssets();
        Base base = Base.of(a.getApplicationContext());
        base.io(() -> {
            String read = null;
            try {
                read = read(files, "legal/NOTICE") + "\n\n" + read(files, "legal/LICENSE");
            } catch (IOException e) {
                base.report("legal", e);
            }
            String done = read;
            base.main(() -> {
                if (started) text.setText(done == null ? a.getText(R.string.legal_failed) : done);
            });
        });
    }

    @Override
    void stop() {
        started = false;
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
