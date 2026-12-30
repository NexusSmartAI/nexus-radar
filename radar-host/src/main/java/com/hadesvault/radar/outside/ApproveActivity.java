/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.hadesvault.radar.host.R;

/**
 * Asks whether the calling app may show the live panel. The name comes from Android, never from the intent. When Radar's
 * own screen opens it with {@link #manage}, it lists the allowed apps, and each one can be removed.
 */
public final class ApproveActivity extends Activity {
    /** Against taps that were meant for what was on the screen before. */
    private static final long WAIT_MS = 800;

    private String app;
    private String print;
    private LinearLayout content;
    /** Whether another window lay somewhere over this screen, but not over the button, at the last touch. */
    private boolean partlyCovered;

    /** Opens the list of allowed apps. Other apps cannot do this. */
    public static void manage(Activity from) {
        // Android tells the caller only when a result is wanted.
        from.startActivityForResult(new Intent(from, ApproveActivity.class), 0x7a);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setResult(RESULT_CANCELED);
        app = getCallingPackage();
        if (app == null) {
            finish();
            return;
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.background));
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        content.setPadding(pad, pad, pad, pad);
        scroll.addView(content);
        scroll.setOnApplyWindowInsetsListener((v, i) -> {
            pad(v, i);
            return i;
        });
        if (app.equals(getPackageName())) {
            setContentView(scroll);
            list();
            return;
        }
        print = Signers.print(getPackageManager(), app);
        if (print == null || Approvals.of(this).has(app, print)) {
            if (print != null) setResult(RESULT_OK);
            finish();
            return;
        }
        setContentView(scroll);
        ask();
    }

    private void ask() {
        text(getString(R.string.outside_ask_title, name(app)), 24, R.color.text);
        text(app, 18, R.color.text_dim);
        text(getString(R.string.outside_ask_text), 18, R.color.text);
        text(getString(R.string.aid_only), 18, R.color.text_dim);
        // The button says it all, for the case that something covers the question and is not noticed.
        late(button(getString(R.string.outside_allow, name(app)), true, () -> {
            if (partlyCovered) askAgain();
            else allow();
        }));
        button(getString(R.string.outside_not_now), false, this::finish);
    }

    /**
     * Some players always have a small window of their own on the screen, so the answer cannot be refused because of it.
     * But it may have hidden the question. So the short question comes once more, at another place of the screen.
     */
    private void askAgain() {
        content.removeAllViews();
        button(getString(R.string.outside_not_now), false, this::finish);
        text(getString(R.string.outside_partly_covered, name(app)), 24, R.color.text);
        text(app, 18, R.color.text_dim);
        late(button(getString(R.string.outside_allow, name(app)), true, this::allow));
    }

    private static void late(TextView yes) {
        yes.setEnabled(false);
        yes.setAlpha(0.4f);
        yes.postDelayed(() -> {
            yes.setEnabled(true);
            yes.setAlpha(1);
        }, WAIT_MS);
    }

    private void allow() {
        // The app could have been replaced while the question was open.
        boolean same = print.equals(Signers.print(getPackageManager(), app));
        if (same && Approvals.of(this).add(app, print)) {
            setResult(RESULT_OK);
            finish();
        } else {
            text(getString(R.string.outside_not_allowed), 18, R.color.danger);
        }
    }

    private void list() {
        content.removeAllViews();
        text(getString(R.string.outside_list_title), 24, R.color.text);
        Approvals all = Approvals.of(this);
        if (all.list().isEmpty()) text(getString(R.string.outside_list_empty), 18, R.color.text_dim);
        for (String one : all.list()) {
            text(name(one) + "\n" + one, 18, R.color.text);
            button(getString(R.string.outside_remove), false, () -> {
                all.remove(one);
                list();
            });
        }
        button(getString(R.string.outside_done), true, this::finish);
    }

    private String name(String of) {
        String label = "";
        try {
            PackageManager m = getPackageManager();
            label = PanelLimits.label(m.getApplicationLabel(m.getApplicationInfo(of, 0)));
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            // Removed, or not visible to Radar: the package name is shown.
        }
        return label.isEmpty() ? of : label;
    }

    private void text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(getColor(color));
        add(t);
    }

    private TextView button(String label, boolean strong, Runnable tap) {
        TextView t = new TextView(this) {
            @Override
            public boolean onFilterTouchEventForSecurity(MotionEvent e) {
                // The second flag is public only from Android 10 on. Older versions may set it as well; where they do
                // not, a window beside the button is not noticed.
                boolean down = e.getAction() == MotionEvent.ACTION_DOWN;
                if (down) partlyCovered = (e.getFlags() & MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED) != 0;
                // Another window lies over the place of the tap itself.
                if ((e.getFlags() & MotionEvent.FLAG_WINDOW_IS_OBSCURED) == 0) return true;
                if (down) {
                    android.widget.Toast.makeText(getContext(), R.string.outside_covered,
                            android.widget.Toast.LENGTH_LONG).show();
                }
                return false;
            }
        };
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        t.setTextColor(getColor(strong ? R.color.on_accent : R.color.text));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(64));
        GradientDrawable back = new GradientDrawable();
        back.setColor(getColor(strong ? R.color.accent : R.color.raised));
        back.setCornerRadius(dp(14));
        t.setBackground(back);
        t.setFocusable(true);
        t.setOnClickListener(v -> tap.run());
        add(t);
        return t;
    }

    private void add(TextView t) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(12);
        content.addView(t, p);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @SuppressWarnings("deprecation")
    private static void pad(android.view.View v, WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets i = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
        } else {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
        }
    }
}
