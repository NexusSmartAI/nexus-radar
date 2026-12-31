/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.RadarNeeds;
import com.hadesvault.radar.host.R;
import com.hadesvault.radar.Watched;
import com.hadesvault.radar.core.Outage;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.Reversing;
import com.hadesvault.radar.core.source.CameraGuard;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.outside.RadarService;

import java.util.ArrayList;
import java.util.List;

/**
 * The main screen: one large live picture with a box and a name for each found thing, beside it all views as small pictures to
 * choose from; or all pictures side by side; or the car from above. Then what Radar says, and the few tools for the drive.
 */
final class LivePage extends Page {
    private static final String SHOWN = "shown", BY_ITSELF = "by_itself", ASKED_NOTIFICATION = "asked_notification";

    /** The names are saved, so do not rename them. */
    enum Shown { LARGE, ALL, CAR }

    private final List<LivePane> panes = new ArrayList<>();
    /** The large one; null in the other two ways. */
    private LivePane large;
    private List<SourceConfig> sources = new ArrayList<>();
    /** The car from above; null while pictures are shown. */
    private CarView car;
    private Shown shown;
    /** What a tap on the large picture goes back to; null: it changes the size. */
    private Shown before;
    private final ViewChooser chooser;
    /** Only the large picture and what Radar says. */
    private boolean full;
    private int page;
    private FrameLayout holder;
    private LinearLayout pictures;
    /** Lies over the pictures while Radar has none. */
    private TextView lost;
    private View side;
    // Null while there is nothing to show.
    private LinearLayout strip;
    private CarSign sign;
    /** What was seen. */
    private TextView title;
    private TextView detail;
    private TextView help;
    private Tile run;
    private Tile display;
    private Tile view;
    private Tile next;
    private Tile byItself;
    private Tile parking;
    private Tile reversing;
    private Tile sound;
    private Tile more;
    /** The tools that are seldom needed are in sight. */
    private boolean opened;
    private SourceView problem;
    private String alertSource;
    /** Another app with a Radar of its own, or null. While it is installed this one does not start. */
    private String other;
    private boolean ran;
    /** The user has tapped "start", and Android asks about the camera now. */
    private boolean startAfterAnswer;

    LivePage(MainActivity a) {
        super(a);
        String saved = a.own().getString(SHOWN, null);
        shown = Shown.LARGE;
        for (Shown s : Shown.values()) if (s.name().equals(saved)) shown = s;
        chooser = new ViewChooser(a.own().getBoolean(BY_ITSELF, true));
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
        if (full) full(false);
        // With the pictures' memory. start() builds everything again.
        strip = null;
        holder.removeAllViews();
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
        sources = ViewPlan.sorted(a.radar().settings().confirmed());
        other = MainActivity.host().otherRadar(a);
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
        if (other != null) {
            TextView two = Look.add(l, Look.text(a, a.getText(R.string.other_radar), Look.TEXT, R.color.warning));
            two.setGravity(Gravity.CENTER);
        }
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
        boolean landscape = a.landscape();
        int match = ViewGroup.LayoutParams.MATCH_PARENT;
        int wrap = ViewGroup.LayoutParams.WRAP_CONTENT;

        LinearLayout main = new LinearLayout(a);
        main.setOrientation(LinearLayout.VERTICAL);
        pictures = new LinearLayout(a);
        FrameLayout seen = new FrameLayout(a);
        seen.addView(pictures, new FrameLayout.LayoutParams(match, match));
        lost = lost();
        seen.addView(lost, new FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER));
        Look.fill(main, seen);
        int gap = Look.dp(a, Look.GAP);
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(match, wrap);
        stripLp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
        main.addView(strip(), stripLp);

        LinearLayout tools = new LinearLayout(a);
        tools.setOrientation(landscape ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        run = new Tile(a, R.drawable.ui_ic_start, R.string.start, R.color.accent, R.color.on_accent, this::startOrStop);
        display = tool(R.drawable.ui_ic_view_car, R.string.view_show_car, () -> choose(shown == Shown.CAR ? Shown.LARGE : Shown.CAR));
        view = tool(R.drawable.ui_ic_view_four, R.string.view_show_all, () -> choose(shown == Shown.ALL ? Shown.LARGE : Shown.ALL));
        byItself = tool(R.drawable.ui_ic_by_itself, R.string.view_auto, () -> {
            chooser.byItself(!chooser.byItself());
            a.own().edit().putBoolean(BY_ITSELF, chooser.byItself()).apply();
            show(a.radar().state());
        });
        next = tool(R.drawable.ui_ic_next, R.string.view_next, () -> {
            page = (page + 1) % ViewPlan.pages(sources);
            fillPictures();
            show(a.radar().state());
        });
        parking = tool(R.drawable.ui_ic_parking, R.string.move_parking, () -> move(Motion.Choice.PARKING));
        reversing = tool(R.drawable.ui_ic_reversing, R.string.move_reversing, () -> move(Motion.Choice.REVERSING));
        sound = tool(R.drawable.ui_ic_sound_on, R.string.sound, () -> {
            a.radar().settings().muted = !a.radar().settings().muted;
            a.radar().save();
        });
        more = tool(R.drawable.ui_ic_more, R.string.more, () -> {
            opened = !opened;
            show(a.radar().state());
        });
        for (Tile t : new Tile[]{sound, display, view, more, byItself, next, parking, reversing, run}) {
            LinearLayout.LayoutParams lp = landscape ? new LinearLayout.LayoutParams(match, 0, 1)
                    : new LinearLayout.LayoutParams(0, wrap, 1);
            int space = gap / 4;
            lp.setMargins(space, space, space, space);
            // Apart from the others, so that nobody stops Radar by a tap that was meant for the sound.
            if (t == run && landscape) lp.topMargin = 2 * gap;
            else if (t == run) lp.leftMargin = 2 * gap;
            tools.addView(t, lp);
        }

        LinearLayout all = new LinearLayout(a);
        all.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        Look.fill(all, main);
        ScrollView side = Look.scroll(tools);
        this.side = side;
        side.setVerticalScrollBarEnabled(false);
        all.addView(side, landscape ? new LinearLayout.LayoutParams(Look.dp(a, 96), match)
                : new LinearLayout.LayoutParams(match, wrap));
        fillPictures();
        Look.visible(this.side, !full);
        return all;
    }

    /** The one sign for "no pictures at all", the same as in the view from above. */
    private TextView lost() {
        TextView t = Look.text(a, "", Look.TITLE, R.color.text);
        t.setGravity(Gravity.CENTER);
        int pad = Look.dp(a, 20);
        t.setPadding(pad, pad, pad, pad);
        Drawable sign = a.getDrawable(R.drawable.ui_ic_no_pictures);
        int size = Look.dp(a, 72);
        sign.setBounds(0, 0, size, size);
        t.setCompoundDrawables(null, sign, null, null);
        t.setCompoundDrawablePadding(Look.dp(a, 8));
        GradientDrawable area = Look.area(a, R.color.surface);
        area.setStroke(Look.dp(a, 3), Look.color(R.color.warning));
        t.setBackground(area);
        t.setVisibility(View.GONE);
        return t;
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
        strip.setBackground(Look.area(a, R.color.surface));
        sign = new CarSign(a);
        int size = Look.dp(a, 60);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.rightMargin = gap;
        strip.addView(sign, lp);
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
        // A tap shows the camera that the alert comes from; without an alert, what each camera does.
        strip.setOnClickListener(v -> {
            if (alertSource != null) large(alertSource);
            else a.open(MainActivity.CAMERAS);
        });
        return strip;
    }

    private void removePanes() {
        for (LivePane p : panes) {
            p.close();
            a.radar().removeSink(p);
        }
        panes.clear();
        a.radar().watched(null);
        large = null;
        car = null;
    }

    private void fillPictures() {
        removePanes();
        pictures.removeAllViews();
        if (shown != Shown.LARGE) full(false);
        if (shown == Shown.CAR) {
            // Without a sink no picture is made ready for the screen.
            car = new CarView(a);
            pictures.setOrientation(LinearLayout.VERTICAL);
            Look.fill(pictures, car);
        } else if (shown == Shown.ALL) {
            fillAll();
        } else {
            fillLarge();
        }
    }

    /** Side by side: two in landscape, else two rows. */
    private void fillAll() {
        List<SourceConfig> now = ViewPlan.shown(sources, page);
        boolean grid = now.size() > 2;
        pictures.setOrientation(grid || !a.landscape() ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout row = pictures;
        for (int i = 0; i < now.size(); i++) {
            if (grid && i % 2 == 0) {
                row = new LinearLayout(a);
                Look.fill(pictures, row);
            }
            String id = now.get(i).id;
            LivePane pane = pane(now.get(i), true);
            pane.setOnClickListener(v -> large(id));
            Look.fill(row, pane);
            space(pane);
        }
    }

    private void fillLarge() {
        boolean landscape = a.landscape();
        pictures.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        long now = SystemClock.elapsedRealtime();
        String id = chooser.shown(now, wanted(a.radar().state()), sources);
        for (SourceConfig c : sources) if (c.id.equals(id)) large = pane(c, true);
        large.setOnClickListener(v -> tapped());
        large.onSwipe(step -> chosen(ViewPlan.next(sources, large.watched(), step)));
        Look.fill(pictures, large);
        if (full) return;
        space(large);
        if (sources.size() < 2) return;
        LinearLayout small = new LinearLayout(a);
        small.setOrientation(landscape ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        for (SourceConfig c : sources) {
            LivePane p = pane(c, false);
            p.setOnClickListener(v -> chosen(c.id));
            Look.fill(small, p);
            space(p);
        }
        int size = Look.dp(a, landscape ? 168 : 96);
        int match = ViewGroup.LayoutParams.MATCH_PARENT;
        pictures.addView(small, landscape ? new LinearLayout.LayoutParams(size, match) : new LinearLayout.LayoutParams(match, size));
    }

    private LivePane pane(SourceConfig c, boolean large) {
        LivePane p = new LivePane(a, large);
        p.watch(c);
        panes.add(p);
        a.radar().addSink(p);
        return p;
    }

    private void space(LivePane v) {
        v.round();
        int gap = Look.dp(a, 3);
        ((LinearLayout.LayoutParams) v.getLayoutParams()).setMargins(gap, gap, gap, gap);
    }

    /** What the car asks for. The choice of the driver on this page counts where the player cannot tell it. */
    private static Place wanted(RadarState s) {
        return s.motion.choice == Motion.Choice.REVERSING ? Place.REAR : MainActivity.host().wantedView();
    }

    private void follow(RadarState s) {
        String id = chooser.shown(SystemClock.elapsedRealtime(), wanted(s), sources);
        for (SourceConfig c : sources) if (c.id.equals(id)) large.watch(c);
        a.radar().watched(large.watched());
        for (LivePane p : panes) if (p != large) p.choose(p.watched().equals(id));
    }

    /** The driver has chosen a view. */
    private void chosen(String id) {
        chooser.tap(id, SystemClock.elapsedRealtime());
        show(a.radar().state());
    }

    /** Shows this one large; a tap on it goes back. */
    private void large(String id) {
        // Not saved: next time the page begins with what the driver has chosen.
        if (shown != Shown.LARGE) before = shown;
        shown = Shown.LARGE;
        chooser.tap(id, SystemClock.elapsedRealtime());
        fillPictures();
        show(a.radar().state());
    }

    /** On the large picture. */
    private void tapped() {
        if (before != null) {
            shown = before;
            before = null;
        } else {
            full(!full);
        }
        fillPictures();
        show(a.radar().state());
    }

    private void full(boolean on) {
        if (full == on) return;
        full = on;
        Look.visible(side, !on);
        a.updateNavigation();
    }

    @Override
    boolean navigation() {
        return !full;
    }

    @Override
    boolean back() {
        if (!full) return false;
        full(false);
        fillPictures();
        show(a.radar().state());
        return true;
    }

    private void choose(Shown next) {
        shown = next;
        before = null;
        page = 0;
        a.own().edit().putString(SHOWN, next.name()).apply();
        fillPictures();
        show(a.radar().state());
    }

    private void startOrStop() {
        if (a.radar().running()) {
            RadarService.stop(a);
            return;
        }
        if (other != null) {
            a.openOther(other); // The sentence above says why.
            return;
        }
        if (needsFiles() && !a.refused(RadarNeeds.FILES)) {
            startAfterAnswer = true;
            a.ask(RadarNeeds.missing(a)); // Together with the speed; the files are the last one, which counts.
            return;
        }
        if (waitsForChoice()) {
            a.say(a.getText(CamerasPage.why(CameraGuard.rule(a))));
            a.open(MainActivity.CAMERAS);
            return;
        }
        if (needsCamera() && !(hasOther() && a.refused(Manifest.permission.CAMERA))) {
            startAfterAnswer = !a.refused(Manifest.permission.CAMERA);
            a.ask(Manifest.permission.CAMERA);
            return;
        }
        go();
    }

    /** The owner has just read the notice: everything that is missing in one question, then the start. */
    void begin() {
        if (startAfterAnswer) return; // Android's questions are open.
        if (a.radar().running() || other != null) {
            a.begun();
            return;
        }
        if (sources.isEmpty()) return; // It goes on when something is set up.
        String[] missing = RadarNeeds.missing(a);
        // The first start with a camera is a tap of its own, after the owner has read about the reversing test.
        boolean start = !hasCamera();
        if (missing.length == 0) {
            a.begun();
            if (start) startOrStop();
            return;
        }
        startAfterAnswer = start;
        if (!start) a.begun();
        a.ask(missing);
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
            if (c.isScreen()) return true;
        }
        return false;
    }

    /** Something can be watched without any camera. */
    private boolean hasOther() {
        return hasPart() || RadarNeeds.recorder(a.radar().settings());
    }

    private boolean needsFiles() {
        return RadarNeeds.recorder(a.radar().settings()) && RadarNeeds.files(a);
    }

    private boolean needsCamera() {
        return !a.mayUseCamera() && hasCamera() && !CameraGuard.forbidden(a);
    }

    private boolean hasCamera() {
        for (SourceConfig c : sources) {
            if (c.isCamera()) return true;
        }
        return false;
    }

    /** Only cameras are set up, and the owner was not asked yet whether Radar may open them on this player. */
    private boolean waitsForChoice() {
        return hasCamera() && !hasOther() && CameraGuard.forbidden(a);
    }

    /** After the notice it is asked again when the page comes back. */
    @Override
    void onInterrupted() {
        startAfterAnswer = false;
    }

    @Override
    void onPermission() {
        boolean start = (startAfterAnswer || a.beginning()) && (!needsCamera() || hasOther());
        startAfterAnswer = false;
        a.begun();
        if (start) go();
    }

    /** For places where the speed or the gear is not known, like a garage. A second tap switches it off again. */
    private void move(Motion.Choice choice) {
        a.radar().choose(a.radar().state().motion.choice == choice ? Motion.Choice.NONE : choice);
    }

    private void help() {
        if (problem == null) {
            if (other != null && !a.radar().running()) a.openOther(other);
            else a.open(MainActivity.CAMERAS);
            return;
        }
        if (problem.banner.asksScreen()) a.askScreen();
        else if (problem.config.isRecorder() && needsFiles()) a.ask(RadarNeeds.fileQuestion());
        else a.radar().retry(problem.config.id);
    }

    @Override
    void show(RadarState s) {
        if (strip == null) return;
        // Radar ends by itself when that app is installed while it runs.
        if (ran && !s.running) other = MainActivity.host().otherRadar(a);
        ran = s.running;
        if (large != null) follow(s);
        for (LivePane p : panes) p.show(s);
        if (car != null) car.show(s);
        if (s.running) a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        problem = null;
        for (SourceView v : s.sources) {
            if (problem == null && (v.banner.canRetry() || v.banner.asksScreen())) problem = v;
        }
        boolean alert = s.alert.level != AlertLevel.NONE;
        SourceView from = alert ? s.source(s.alert.sourceId) : null;
        alertSource = from == null ? null : from.config.id;
        int color = s.alert.level == AlertLevel.DANGER ? R.color.danger
                : s.alert.level == AlertLevel.WARNING ? R.color.warning : R.color.accent;
        sign.colors(color, R.color.text_dim);
        sign.light(from == null ? null : from.config.place);
        Watched watched = Watched.of(s);
        Look.set(title, alert ? Names.of(a, s.alert, s)
                : s.running ? Names.title(a, watched) : a.getString(R.string.main_not_running));
        boolean none = s.running && watched.lost() && !(alert && s.outage == Outage.State.NOT_WATCHED);
        if (none) {
            String what = Names.help(a, s);
            Look.set(lost, what.isEmpty() ? Names.title(a, watched) : Names.title(a, watched) + '\n' + what);
        }
        Look.visible(lost, none && shown != Shown.CAR);
        int textColor = Look.color(alert ? color : R.color.text);
        if (title.getCurrentTextColor() != textColor) title.setTextColor(textColor);
        Look.set(detail, detail(s));
        boolean blocked = other != null && !s.running;
        // During an alert nothing else asks for a tap.
        boolean faulty = s.running && !alert && watched.title() != Watched.Title.RUNNING && watched.title() != Watched.Title.STARTING;
        Look.visible(help, problem != null || blocked || faulty);
        if (problem != null) {
            Look.set(help, a.getText(problem.banner.asksScreen() ? R.string.screen_allow
                    : problem.config.isRecorder() && needsFiles() ? R.string.permission_files_allow : R.string.try_again));
        } else if (blocked) {
            Look.set(help, a.getText(R.string.other_radar_open));
        } else {
            Look.set(help, a.getText(R.string.show_why));
        }

        run.show(s.running ? R.drawable.ui_ic_stop : R.drawable.ui_ic_start, s.running ? R.string.stop : R.string.start);
        run.look(s.running ? R.color.raised : R.color.accent, s.running ? R.color.text : R.color.on_accent);
        showTools(s);
        boolean muted = a.radar().settings().muted;
        sound.show(muted || s.soundFailed ? R.drawable.ui_ic_sound_off : R.drawable.ui_ic_sound_on,
                s.soundFailed && !muted ? R.string.sound_failed : R.string.sound);
        sound.on(!muted);
    }

    private void showTools(RadarState s) {
        // These two show what a tap brings.
        boolean above = shown == Shown.CAR;
        boolean all = shown == Shown.ALL;
        display.show(above ? R.drawable.ui_ic_view_one : R.drawable.ui_ic_view_car,
                above ? R.string.view_show_pictures : R.string.view_show_car);
        view.show(all ? R.drawable.ui_ic_view_one : R.drawable.ui_ic_view_four,
                all ? R.string.view_show_one : R.string.view_show_all);
        byItself.on(chooser.byItself());
        Look.visible(view, sources.size() > 1);
        Motion.Choice m = s.motion.choice;
        boolean itself = shown == Shown.LARGE && sources.size() > 1;
        boolean pages = all && ViewPlan.pages(sources) > 1;
        // Not where the player tells it.
        boolean back = s.running && MainActivity.host().reversing() == Reversing.UNKNOWN;
        more.show(opened ? R.drawable.ui_ic_less : R.drawable.ui_ic_more, opened ? R.string.less : R.string.more);
        Look.visible(more, itself || pages || s.running);
        Look.visible(byItself, itself && opened);
        Look.visible(next, pages && opened);
        // What is switched on stays in sight, so that nobody forgets it.
        Look.visible(parking, s.running && (opened || m == Motion.Choice.PARKING));
        parking.on(m == Motion.Choice.PARKING);
        Look.visible(reversing, back && opened || s.running && m == Motion.Choice.REVERSING);
        reversing.on(m == Motion.Choice.REVERSING);
    }

    /** While Radar runs always the same sentence. Else what the driver can do. */
    private String detail(RadarState s) {
        if (!s.running && other != null) return a.getString(R.string.other_radar);
        if (!s.running) return a.getString(needsCamera() ? R.string.permission_text
                : needsFiles() ? RadarNeeds.onlySomeFiles(a) ? R.string.access_files_some : R.string.permission_files
                : R.string.main_start_hint);
        return a.getString(R.string.aid_only);
    }
}
