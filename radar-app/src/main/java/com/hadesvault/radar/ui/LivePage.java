/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.R;
import com.hadesvault.radar.Symbols;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.outside.RadarService;

import java.util.ArrayList;
import java.util.List;

/** The main screen: one, two or four pictures or the top view, what Radar says, and the few tools for the drive. */
final class LivePage extends Page {
    private static final String MODE = "view", ASKED_NOTIFICATION = "asked_notification";

    private final List<PicturePane> panes = new ArrayList<>();
    private List<SourceConfig> sources = new ArrayList<>();
    private ViewPlan.Mode mode;
    /** What a tap on a single picture goes back to. */
    private ViewPlan.Mode before;
    private int page;
    private FrameLayout holder;
    private LinearLayout pictures;
    // Null while there is nothing to show.
    private LinearLayout strip;
    private CarSign sign;
    /** What was seen. */
    private ImageView symbol;
    private int shownSymbol;
    private TextView title;
    private TextView detail;
    private TextView help;
    private Tile run;
    private Tile view;
    private Tile next;
    private Tile move;
    private Tile sound;
    private SourceView problem;
    private String alertSource;
    /** The user has tapped "start", and Android asks about the camera now. */
    private boolean startAfterAnswer;

    LivePage(MainActivity a) {
        super(a);
        mode = ViewPlan.Mode.of(a.own().getString(MODE, null));
    }

    @Override
    View create() {
        holder = new FrameLayout(a);
        return holder;
    }

    @Override
    void start() {
        build();
    }

    @Override
    void stop() {
        removePanes();
        a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override
    void onRotated(boolean landscape) {
        build();
    }

    private void build() {
        removePanes();
        holder.removeAllViews();
        strip = null;
        sources = a.radar().settings().confirmed();
        holder.addView(sources.isEmpty() ? empty() : full());
    }

    private View empty() {
        LinearLayout l = Look.column(a);
        l.setGravity(Gravity.CENTER_VERTICAL);
        CarSign car = new CarSign(a);
        int size = Look.dp(a, 112);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        l.addView(car, lp);
        TextView head = Look.add(l, Look.title(a, R.string.main_no_sources));
        TextView text = Look.add(l, Look.text(a, a.getText(R.string.main_no_sources_text), Look.TEXT, R.color.text_dim));
        head.setGravity(Gravity.CENTER);
        text.setGravity(Gravity.CENTER);
        TextView go = Look.button(a, R.drawable.ui_ic_cameras, R.string.main_set_up, true,
                () -> a.open(MainActivity.CAMERAS));
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        goLp.gravity = Gravity.CENTER_HORIZONTAL;
        goLp.topMargin = Look.dp(a, 16);
        l.addView(go, goLp);
        return Look.scroll(l);
    }

    private View full() {
        mode = ViewPlan.usable(mode, sources);
        boolean landscape = a.landscape();
        int match = ViewGroup.LayoutParams.MATCH_PARENT;
        int wrap = ViewGroup.LayoutParams.WRAP_CONTENT;

        LinearLayout main = new LinearLayout(a);
        main.setOrientation(LinearLayout.VERTICAL);
        pictures = new LinearLayout(a);
        Look.fill(main, pictures);
        main.addView(strip(), new LinearLayout.LayoutParams(match, wrap));
        TextView aid = Look.text(a, a.getText(R.string.aid_only), Look.SMALL, R.color.text_dim);
        int gap = Look.dp(a, Look.GAP);
        aid.setPadding(gap, 0, gap, gap / 2);
        main.addView(aid, new LinearLayout.LayoutParams(match, wrap));

        LinearLayout tools = new LinearLayout(a);
        tools.setOrientation(landscape ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        run = new Tile(a, R.drawable.ui_ic_start, R.string.start, R.color.accent, R.color.on_accent, this::startOrStop);
        view = tool(R.drawable.ui_ic_view_four, R.string.view_four, this::nextMode);
        next = tool(R.drawable.ui_ic_next, R.string.view_next, () -> {
            page = (page + 1) % ViewPlan.pages(mode, sources);
            fillPictures();
            show(a.radar().state());
        });
        move = tool(R.drawable.ui_ic_speed, R.string.move_none, this::nextMove);
        sound = tool(R.drawable.ui_ic_sound_on, R.string.sound_on, () -> {
            a.radar().settings().muted = !a.radar().settings().muted;
            a.radar().save();
        });
        for (Tile t : new Tile[]{run, move, sound, view, next}) {
            LinearLayout.LayoutParams lp = landscape ? new LinearLayout.LayoutParams(match, 0, 1)
                    : new LinearLayout.LayoutParams(0, wrap, 1);
            int space = gap / 4;
            lp.setMargins(space, space, space, space);
            tools.addView(t, lp);
        }

        LinearLayout all = new LinearLayout(a);
        all.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        Look.fill(all, main);
        ScrollView side = Look.scroll(tools);
        side.setVerticalScrollBarEnabled(false);
        all.addView(side, landscape ? new LinearLayout.LayoutParams(Look.dp(a, 96), match)
                : new LinearLayout.LayoutParams(match, wrap));
        fillPictures();
        return all;
    }

    private Tile tool(int icon, int label, Runnable tap) {
        return new Tile(a, icon, label, R.color.raised, R.color.text, tap);
    }

    /** What Radar says now, with a sign that shows the side. */
    private View strip() {
        strip = new LinearLayout(a);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        int gap = Look.dp(a, Look.GAP);
        strip.setPadding(gap, gap / 2, gap, gap / 2);
        sign = new CarSign(a);
        int size = Look.dp(a, 60);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.rightMargin = gap;
        strip.addView(sign, lp);
        symbol = new ImageView(a);
        symbol.setBackgroundResource(R.drawable.kind_plate);
        symbol.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // The words are beside it.
        symbol.setVisibility(View.GONE);
        shownSymbol = Symbols.NONE;
        strip.addView(symbol, new LinearLayout.LayoutParams(lp));
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        title = Look.text(a, "", Look.TITLE, R.color.text);
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        detail = Look.text(a, "", Look.SMALL, R.color.text_dim);
        texts.addView(title);
        texts.addView(detail);
        strip.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        help = Look.button(a, 0, R.string.try_again, true, this::help);
        LinearLayout.LayoutParams helpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        helpLp.leftMargin = gap;
        strip.addView(help, helpLp);
        // A tap during an alert shows the camera it comes from.
        strip.setOnClickListener(v -> {
            if (alertSource != null) single(alertSource);
        });
        strip.setClickable(false);
        return strip;
    }

    private void removePanes() {
        for (PicturePane p : panes) a.radar().removeSink(p);
        panes.clear();
    }

    private void fillPictures() {
        removePanes();
        pictures.removeAllViews();
        boolean landscape = a.landscape();
        List<SourceConfig> shown = ViewPlan.shown(mode, sources, page);
        // Two pictures: side by side in landscape, one above the other in portrait. Four: always two rows.
        boolean grid = shown.size() > 2;
        pictures.setOrientation(grid || !landscape ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout row = pictures;
        for (int i = 0; i < shown.size(); i++) {
            if (grid && i % 2 == 0) {
                row = new LinearLayout(a);
                Look.fill(pictures, row);
            }
            SourceConfig c = shown.get(i);
            PicturePane pane = new PicturePane(a, c.id, a.getString(Names.of(c.place)));
            pane.setOnClickListener(v -> single(c.id));
            pane.setContentDescription(a.getString(Names.of(c.place)));
            Look.fill(row, pane);
            panes.add(pane);
            a.radar().addSink(pane);
        }
    }

    /** Shows only this one; a tap on the only picture goes back. */
    private void single(String id) {
        if (sources.size() < 2) return;
        if (mode == ViewPlan.Mode.ONE && before != null && panes.size() == 1 && page == ViewPlan.pageOf(mode, sources, id)) {
            mode = ViewPlan.usable(before, sources);
            page = ViewPlan.pageOf(mode, sources, id);
            before = null;
        } else {
            if (mode != ViewPlan.Mode.ONE) before = mode;
            mode = ViewPlan.Mode.ONE;
            page = ViewPlan.pageOf(mode, sources, id);
        }
        fillPictures();
        show(a.radar().state());
    }

    private void nextMode() {
        String first = ViewPlan.shown(mode, sources, page).get(0).id;
        mode = ViewPlan.next(mode, sources);
        before = null;
        page = ViewPlan.pageOf(mode, sources, first);
        a.own().edit().putString(MODE, mode.name()).apply();
        fillPictures();
        show(a.radar().state());
    }

    private void startOrStop() {
        if (a.radar().running()) {
            RadarService.stop(a);
            return;
        }
        if (needsCamera() && !(hasPart() && a.refused(Manifest.permission.CAMERA))) {
            startAfterAnswer = !a.refused(Manifest.permission.CAMERA);
            a.ask(Manifest.permission.CAMERA);
            return;
        }
        go();
    }

    private void go() {
        if (Build.VERSION.SDK_INT >= 33 && !a.own().getBoolean(ASKED_NOTIFICATION, false)
                && !a.may(Manifest.permission.POST_NOTIFICATIONS)) {
            // Once. Radar works without it, only its notification with "stop" is not shown.
            a.own().edit().putBoolean(ASKED_NOTIFICATION, true).apply();
            startAfterAnswer = true;
            a.ask(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }
        // Android wants its question about the screen answered before each run.
        if (hasPart()) a.askScreen();
        else if (!RadarService.start(a)) a.say(a.getText(R.string.main_not_started));
    }

    @Override
    void onScreen(Intent data) {
        boolean ok = data != null ? RadarService.startWithScreen(a, Activity.RESULT_OK, data)
                // Without the screen the cameras still work.
                : a.radar().running() || a.mayUseCamera() && RadarService.start(a);
        if (!ok) a.say(a.getText(data == null ? R.string.screen_refused : R.string.main_not_started));
    }

    private boolean hasPart() {
        for (SourceConfig c : sources) {
            if (!c.isCamera()) return true;
        }
        return false;
    }

    private boolean needsCamera() {
        if (a.mayUseCamera()) return false;
        for (SourceConfig c : sources) {
            if (c.isCamera()) return true;
        }
        return false;
    }

    @Override
    void onPermission() {
        boolean start = startAfterAnswer && (!needsCamera() || hasPart());
        startAfterAnswer = false;
        if (start) go();
    }

    private void nextMove() {
        Motion.Choice now = a.radar().state().motion.choice;
        a.radar().choose(now == Motion.Choice.NONE ? Motion.Choice.PARKING
                : now == Motion.Choice.PARKING ? Motion.Choice.REVERSING : Motion.Choice.NONE);
    }

    private void help() {
        if (problem == null) return;
        if (problem.banner.asksScreen()) a.askScreen();
        else a.radar().retry(problem.config.id);
    }

    @Override
    void show(RadarState s) {
        if (strip == null) return;
        for (PicturePane p : panes) p.show(s);
        if (s.running) a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        problem = null;
        for (SourceView v : s.sources) {
            if (problem == null && (v.banner.canRetry() || v.banner.asksScreen())) problem = v;
        }
        boolean alert = s.alert.level != AlertLevel.NONE;
        SourceView from = alert ? s.source(s.alert.sourceId) : null;
        alertSource = from == null ? null : from.config.id;
        strip.setClickable(from != null);
        int color = s.alert.level == AlertLevel.DANGER ? R.color.danger
                : s.alert.level == AlertLevel.WARNING ? R.color.warning : R.color.accent;
        sign.colors(color, R.color.text_dim);
        sign.light(from == null ? null : from.config.place);
        Look.set(title, alert ? Names.of(a, s.alert, s)
                : a.getString(s.running ? R.string.main_running : R.string.main_not_running));
        int now = Symbols.of(s.alert);
        if (now != shownSymbol) {
            shownSymbol = now;
            symbol.setImageResource(Symbols.drawable(now));
            Look.visible(symbol, now != Symbols.NONE);
        }
        int textColor = a.getColor(alert ? color : R.color.text);
        if (title.getCurrentTextColor() != textColor) title.setTextColor(textColor);
        Look.set(detail, detail(s));
        Look.visible(help, problem != null);
        if (problem != null) {
            Look.set(help, a.getText(problem.banner.asksScreen() ? R.string.screen_allow : R.string.try_again));
        }

        run.show(s.running ? R.drawable.ui_ic_stop : R.drawable.ui_ic_start, s.running ? R.string.stop : R.string.start);
        showView();
        Motion.Choice m = s.motion.choice;
        Look.visible(move, s.running);
        move.show(m == Motion.Choice.NONE ? R.drawable.ui_ic_speed
                : m == Motion.Choice.PARKING ? R.drawable.ui_ic_parking : R.drawable.ui_ic_reversing,
                m == Motion.Choice.NONE ? R.string.move_none
                        : m == Motion.Choice.PARKING ? R.string.move_parking : R.string.move_reversing);
        boolean muted = a.radar().settings().muted;
        sound.show(muted || s.soundFailed ? R.drawable.ui_ic_sound_off : R.drawable.ui_ic_sound_on,
                muted ? R.string.sound_off : s.soundFailed ? R.string.sound_failed : R.string.sound_on);
    }

    private void showView() {
        switch (mode) {
            case ONE: view.show(R.drawable.ui_ic_view_one, R.string.view_one); break;
            case TWO: view.show(R.drawable.ui_ic_view_two, R.string.view_two); break;
            case FOUR: view.show(R.drawable.ui_ic_view_four, R.string.view_four); break;
            default: view.show(R.drawable.ui_ic_view_top, R.string.view_top);
        }
        Look.visible(view, ViewPlan.next(mode, sources) != mode);
        Look.visible(next, ViewPlan.pages(mode, sources) > 1);
    }

    /** The first problem, or what the detection does, and always the reminder. */
    private String detail(RadarState s) {
        if (!s.running) return a.getString(needsCamera() ? R.string.permission_text : R.string.main_start_hint);
        String reminder = a.getString(R.string.main_running_text);
        SourceView v = problem != null ? problem : s.sources.isEmpty() ? null : s.sources.get(0);
        // An alert is said in the title; here is only what keeps Radar from looking.
        if (v == null || v.banner.live()) return reminder;
        return a.getString(R.string.main_source_state, a.getString(Names.of(v.config.place)),
                a.getString(Names.of(v))) + ". " + reminder;
    }
}
