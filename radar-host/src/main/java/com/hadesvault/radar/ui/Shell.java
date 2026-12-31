/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.hadesvault.radar.host.R;

import java.util.function.IntConsumer;

/** The page and the main navigation: at the left side in landscape, below the page in portrait. */
final class Shell extends LinearLayout {
    private static final int[][] ITEMS = {
            {MainActivity.LIVE, R.drawable.ui_ic_live, R.string.nav_live},
            {MainActivity.CAMERAS, R.drawable.ui_ic_cameras, R.string.nav_cameras},
            {MainActivity.FEATURES, R.drawable.ui_ic_features, R.string.nav_features},
            {MainActivity.ALERTS, R.drawable.ui_ic_alerts, R.string.nav_alerts},
            {MainActivity.SETTINGS, R.drawable.ui_ic_settings, R.string.nav_settings},
    };

    private final FrameLayout content;
    private final ScrollView navigation;
    private final LinearLayout items;
    private final Tile[] tiles = new Tile[ITEMS.length];

    /** @param back shown as a first item; null when the app does not need one */
    Shell(Context c, boolean landscape, IntConsumer open, Runnable back) {
        super(c);
        content = new FrameLayout(c);
        items = new LinearLayout(c);
        int in = Look.dp(c, 4);
        items.setPadding(in, in, in, in);
        if (back != null) {
            items.addView(new Tile(c, R.drawable.ui_ic_back, R.string.back, 0, R.color.text_dim, back));
        }
        for (int i = 0; i < ITEMS.length; i++) {
            int id = ITEMS[i][0];
            tiles[i] = new Tile(c, ITEMS[i][1], ITEMS[i][2], 0, R.color.text_dim, () -> open.accept(id));
            items.addView(tiles[i]);
        }
        navigation = new ScrollView(c);
        navigation.setFillViewport(true);
        navigation.setVerticalScrollBarEnabled(false);
        navigation.setBackground(Look.area(c, R.color.surface));
        // The last item must not stick out of the round corners while it is touched.
        navigation.setClipToOutline(true);
        navigation.addView(items);
        turn(landscape);
    }

    void turn(boolean landscape) {
        Context c = getContext();
        int match = ViewGroup.LayoutParams.MATCH_PARENT;
        int wrap = ViewGroup.LayoutParams.WRAP_CONTENT;
        removeAllViews();
        setOrientation(landscape ? HORIZONTAL : VERTICAL);
        items.setOrientation(landscape ? VERTICAL : HORIZONTAL);
        for (int i = 0; i < items.getChildCount(); i++) {
            items.getChildAt(i).setLayoutParams(landscape ? new LayoutParams(match, 0, 1) : new LayoutParams(0, wrap, 1));
        }
        content.setLayoutParams(landscape ? new LayoutParams(0, match, 1) : new LayoutParams(match, 0, 1));
        // A tile on the ground, as the rail of the home screen.
        LayoutParams lp = landscape ? new LayoutParams(Look.dp(c, 84), match) : new LayoutParams(match, wrap);
        int gap = Look.dp(c, 8);
        lp.setMargins(gap, landscape ? gap : 0, landscape ? 0 : gap, gap);
        navigation.setLayoutParams(lp);
        addView(landscape ? navigation : content);
        addView(landscape ? content : navigation);
    }

    void show(View page, int id) {
        content.removeAllViews();
        content.addView(page);
        // Pages behind "Settings" belong to it.
        int item = id >= MainActivity.ABOUT ? MainActivity.SETTINGS : id;
        for (int i = 0; i < ITEMS.length; i++) tiles[i].choose(ITEMS[i][0] == item);
    }

    void navigation(boolean on) {
        Look.visible(navigation, on);
    }
}
