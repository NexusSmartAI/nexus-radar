/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.Banner;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.outside.RadarService;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;

/** Sets one camera or screen part up in small steps beside its live picture. Saves only when the user confirms it. */
final class CameraEditor {
    private static final Place[] PLACES = {Place.LEFT, Place.FRONT, Place.RIGHT, Place.INSIDE, Place.REAR, Place.TOP};

    private final MainActivity a;
    private final SourceConfig c;
    private final Runnable leave;
    private SetUpSteps.Step step;
    private PicturePane pane;
    private EditView edit;
    private ScrollView scroll;
    private LinearLayout side;
    private TextView status;
    private TextView help;
    private TextView confirm;
    /** Shows the numbers of the present step again. */
    private Runnable numbers = () -> { };
    private boolean askScreen;

    /** @param c a copy that belongs to the editor. @param leave closes the editor and shows the list */
    CameraEditor(MainActivity a, SourceConfig c, Runnable leave) {
        this.a = a;
        this.c = c;
        this.leave = leave;
        // Every visit confirms again; the picture may have changed.
        c.checked = false;
        c.anchor = "";
        step = SetUpSteps.of(c).get(0);
    }

    void open(FrameLayout holder) {
        holder.removeAllViews();
        boolean landscape = a.landscape();
        LinearLayout all = new LinearLayout(a);
        all.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        pane = new PicturePane(a, c.id, a.getString(R.string.setup_picture));
        edit = new EditView(a, () -> numbers.run(), this::changed);
        pane.setEditor(edit);
        Look.fill(all, pane);
        side = Look.column(a);
        scroll = Look.scroll(side);
        int match = ViewGroup.LayoutParams.MATCH_PARENT;
        int width = a.getResources().getDisplayMetrics().widthPixels;
        if (landscape) all.addView(scroll, new LinearLayout.LayoutParams(Math.min(Look.dp(a, 360), width / 2), match));
        else Look.fill(all, scroll);
        holder.addView(all);
        a.radar().addSink(pane);
        showStep();
        a.radar().beginSetUp(SetUpSteps.trial(c, step));
    }

    /** The changes stay in this object. */
    void close() {
        if (pane != null) a.radar().removeSink(pane);
        pane = null;
        a.radar().endSetUp();
    }

    /** @return false when this was the first step */
    boolean back() {
        return go(-1);
    }

    private boolean go(int by) {
        SetUpSteps.Step to = SetUpSteps.move(c, step, by);
        if (to == null) return false;
        step = to;
        showStep();
        changed();
        return true;
    }

    private void showStep() {
        side.removeAllViews();
        scroll.scrollTo(0, 0);
        numbers = () -> { };
        List<SetUpSteps.Step> steps = SetUpSteps.of(c);
        Look.add(side, Look.text(a, a.getString(R.string.setup_step, steps.indexOf(step) + 1, steps.size()),
                Look.SMALL, R.color.text_dim));
        if (a.radar().running()) {
            Look.add(side, Look.text(a, a.getText(R.string.setup_paused), Look.TEXT, R.color.warning));
        }
        Look.add(side, Look.title(a, heading()));
        status = Look.add(side, Look.text(a, a.getText(R.string.state_opening), Look.TEXT, R.color.warning));
        help = Look.add(side, Look.button(a, 0, R.string.try_again, false, () -> {
            if (askScreen) a.askScreen();
            else a.radar().retry(c.id);
        }));
        help.setVisibility(View.GONE);
        confirm = null;
        switch (step) {
            case PART: frame(R.string.setup_part_text); break;
            case ANCHOR: frame(R.string.setup_anchor_text); break;
            case PLACE: places(); break;
            case TURN: turn(); break;
            case AREA: area(); break;
            case LINES: lines(); break;
            default: check();
        }
        if (step != SetUpSteps.Step.CHECK) {
            Look.add(side, Look.button(a, 0, R.string.setup_next, true, () -> go(1)));
        }
        Look.add(side, Look.button(a, R.drawable.ui_ic_back, R.string.back, false, () -> {
            if (!back()) leave.run();
        }));
        if (a.radar().settings().source(c.id) != null) {
            Look.add(side, Look.button(a, R.drawable.ui_ic_remove, R.string.setup_remove, false, () -> {
                a.radar().settings().removeSource(c.id);
                a.radar().save();
                leave.run();
            }));
        }
        edit.edit(c, step);
        show(a.radar().state());
    }

    private int heading() {
        switch (step) {
            case PART: return R.string.setup_part_title;
            case ANCHOR: return R.string.setup_anchor_title;
            case PLACE: return R.string.setup_place_title;
            case TURN: return R.string.setup_turn_title;
            case AREA: return R.string.setup_area_title;
            case LINES: return R.string.setup_lines_title;
            default: return R.string.setup_check_title;
        }
    }

    private void explain(int text) {
        Look.add(side, Look.text(a, a.getText(text), Look.TEXT, R.color.text_dim));
    }

    /** The four edges of the screen part or of its fixed place. */
    private void frame(int text) {
        explain(text);
        Runnable left = edge(R.string.setup_part_left, f -> f.partLeft, SetUpSteps::partLeft);
        Runnable top = edge(R.string.setup_part_top, f -> f.partTop, SetUpSteps::partTop);
        Runnable right = edge(R.string.setup_part_right, f -> f.partRight, SetUpSteps::partRight);
        Runnable bottom = edge(R.string.setup_part_bottom, f -> f.partBottom, SetUpSteps::partBottom);
        numbers = () -> {
            left.run();
            top.run();
            right.run();
            bottom.run();
        };
    }

    private Runnable edge(int name, ToIntFunction<SourceConfig> get, ObjIntConsumer<SourceConfig> set) {
        // In percent for the user, in thousandths inside.
        IntSupplier now = () -> get.applyAsInt(SetUpSteps.framed(c, step)) / 10;
        return Rows.steps(side, name, now, v -> {
            SourceConfig framed = SetUpSteps.framed(c, step);
            set.accept(framed, v * 10);
            SetUpSteps.frame(c, step, framed);
            changed();
        }, 1);
    }

    private void places() {
        explain(R.string.setup_place_text);
        LinearLayout row = null;
        for (int i = 0; i < PLACES.length; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(a);
                Look.add(side, row);
            }
            row.addView(place(PLACES[i]), placeSize(i % 3));
        }
    }

    private LinearLayout.LayoutParams placeSize(int column) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.leftMargin = column == 0 ? 0 : Look.dp(a, 8);
        return lp;
    }

    private View place(Place p) {
        boolean chosen = c.place == p;
        LinearLayout tile = new LinearLayout(a);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        int pad = Look.dp(a, 8);
        tile.setPadding(pad, pad, pad, pad);
        CarSign sign = new CarSign(a);
        sign.colors(chosen ? R.color.on_accent : R.color.accent, chosen ? R.color.on_accent : R.color.text_dim);
        sign.light(p);
        int size = Look.dp(a, 52);
        tile.addView(sign, new LinearLayout.LayoutParams(size, size));
        TextView name = Look.text(a, a.getText(Names.of(p)), Look.SMALL, chosen ? R.color.on_accent : R.color.text);
        name.setGravity(Gravity.CENTER);
        tile.addView(name);
        Look.touch(tile, chosen ? R.color.accent : R.color.raised, () -> {
            c.place = p;
            showStep();
            changed();
        });
        tile.setSelected(chosen);
        return tile;
    }

    private void turn() {
        explain(R.string.setup_turn_text);
        Rows.choice(side, R.drawable.ui_ic_turn, R.string.setup_turn, () -> a.getString(R.string.setup_degrees, c.turn),
                () -> {
                    c.turn = (c.turn + 90) % 360;
                    changed();
                });
        toggle(R.drawable.ui_ic_mirror, R.string.setup_mirror, c.mirror, on -> c.mirror = on);
    }

    private void toggle(int icon, int name, boolean on, Consumer<Boolean> set) {
        Switch end = Rows.toggle(a, on);
        Look.add(side, new Rows.Row(a, icon, a.getText(name), end, () -> {
            end.setChecked(!end.isChecked());
            set.accept(end.isChecked());
            changed();
        }));
    }

    private void area() {
        explain(R.string.setup_area_text);
        Runnable top = Rows.steps(side, R.string.setup_zone_top, () -> c.zoneTop, v -> {
            c.zoneTop = v;
            changed();
        }, 5);
        Runnable width = Rows.steps(side, R.string.setup_zone_width, () -> c.zoneWidth, v -> {
            c.zoneWidth = v;
            changed();
        }, 5);
        Runnable center = Rows.steps(side, R.string.setup_zone_center, () -> c.zoneCenter, v -> {
            c.zoneCenter = v;
            changed();
        }, 5);
        numbers = () -> {
            top.run();
            width.run();
            center.run();
        };
    }

    private void lines() {
        explain(R.string.setup_lines_text);
        toggle(R.drawable.ui_ic_view_one, R.string.setup_straight, c.straight, on -> c.straight = on);
        boolean drawn = c.horizon != SourceConfig.NO_LINE;
        Switch end = Rows.toggle(a, drawn);
        Look.add(side, new Rows.Row(a, R.drawable.ui_ic_state_set_up, a.getText(R.string.setup_lines), end, () -> {
            SetUpSteps.lines(c, c.horizon == SourceConfig.NO_LINE);
            showStep();
            changed();
        }));
        if (!drawn) return;
        Runnable horizon = Rows.steps(side, R.string.setup_horizon, () -> c.horizon, v -> {
            SetUpSteps.horizon(c, v);
            changed();
        }, 1);
        Runnable mark = Rows.steps(side, R.string.setup_mark, () -> c.markRow, v -> {
            SetUpSteps.mark(c, v);
            changed();
        }, 1);
        numbers = () -> {
            horizon.run();
            mark.run();
        };
    }

    private void check() {
        explain(R.string.setup_check);
        confirm = Look.add(side, Look.button(a, 0, R.string.setup_confirm, true, this::save));
    }

    /** Uses the values at once, so that the picture shows them. */
    private void changed() {
        c.clean();
        edit.invalidate();
        a.radar().beginSetUp(SetUpSteps.trial(c, step));
    }

    private void save() {
        if (c.isScreen()) {
            String look = a.radar().anchor(c.id);
            if (look == null) return; // It has changed in this moment; show() takes the button away.
            c.anchor = look;
        }
        c.checked = true;
        if (!a.radar().settings().put(c)) {
            c.checked = false;
            c.anchor = "";
            a.say(a.getText(R.string.setup_full));
            return;
        }
        a.radar().save();
        leave.run();
    }

    /** The answer to the question about the screen picture. @param data null when it was no */
    void onScreen(Intent data) {
        if (data == null) return;
        if (Build.VERSION.SDK_INT < 29) {
            a.radar().screenAllowed(Activity.RESULT_OK, data);
            return;
        }
        // Newer Android gives the screen only to a visible service. Nothing is saved for that: an unfinished part is the
        // whole screen, and no other surface may ever show it.
        boolean ok = a.radar().running() ? RadarService.startWithScreen(a, Activity.RESULT_OK, data)
                : RadarService.startSetUp(a, data);
        if (!ok) a.say(a.getText(R.string.main_not_started));
    }

    void show(RadarState s) {
        if (pane == null) return;
        pane.show(s);
        SourceView v = s.source(c.id);
        boolean live = v != null && v.live();
        // Without a live picture nobody can say that it is the right camera.
        // Without a clear fixed place Radar could later take anything else on the screen for the 360 picture.
        boolean unclear = live && step == SetUpSteps.Step.CHECK && c.isScreen() && a.radar().anchor(c.id) == null;
        if (confirm != null) Look.visible(confirm, live && !unclear);
        Look.visible(status, !live || unclear);
        askScreen = v != null && v.banner.asksScreen();
        Look.visible(help, askScreen || v != null && !live && v.banner.canRetry());
        Look.set(help, a.getText(askScreen ? R.string.screen_allow : R.string.try_again));
        // Without detection in the set-up, a camera that has no picture yet has no text of its own.
        boolean camera = v != null && v.banner.compareTo(Banner.NOT_AVAILABLE) < 0;
        if (unclear) Look.set(status, a.getText(R.string.setup_anchor_unclear));
        else if (!live) Look.set(status, a.getText(camera ? Names.of(v) : R.string.state_opening));
    }
}
