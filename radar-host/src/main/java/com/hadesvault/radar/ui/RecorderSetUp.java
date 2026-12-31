/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.RadarNeeds;
import com.hadesvault.radar.core.AutoSetUp;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.layout.Layout;
import com.hadesvault.radar.core.layout.LayoutChoice;
import com.hadesvault.radar.core.layout.LayoutSession;
import com.hadesvault.radar.core.recorder.FolderAccess;
import com.hadesvault.radar.core.recorder.LayoutLook;
import com.hadesvault.radar.core.recorder.RecorderLink;
import com.hadesvault.radar.core.recorder.SetUpWords;
import com.hadesvault.radar.core.recorder.VideoAccess;
import com.hadesvault.radar.core.source.CameraGuard;
import com.hadesvault.radar.core.source.CameraRule;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.host.R;

import java.util.Collections;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;

/**
 * The set-up of a recorder that Radar does not know: its live picture on one side, one question at a time on the other. How
 * is the picture divided, which side of the car does each view show, is everything right. Radar only proposes. While this is
 * open Radar itself reads nothing, see {@link LayoutLook}; it opens no camera and writes nothing to the stick.
 */
final class RecorderSetUp implements Inner {
    private static final long TICK_MS = 250;
    /** Columns and rows of the divisions that need no moving of borders. */
    private static final int[][] GRIDS = {{1, 1}, {2, 1}, {1, 2}, {2, 2}, {3, 1}, {1, 3}, {4, 1}, {1, 4}};
    private static final int[] GRID_NAMES = {R.string.rec_one, R.string.rec_two_beside, R.string.rec_two_above, R.string.rec_four,
            R.string.rec_three_beside, R.string.rec_three_above, R.string.rec_four_beside, R.string.rec_four_above};

    /** WAIT: no picture yet. */
    private enum Question { FILES, WAIT, ALIKE, DIVISION, BORDERS, SIDES, CHECK }

    private final MainActivity a;
    private final Runnable leave;
    private final RecorderSteps steps = new RecorderSteps();
    /** Which videos the next look is for. */
    private String wanted = RecorderLink.ANY;
    /** The division of the video before. Most recorders use the same one for all. */
    private Layout before;
    private Borders borders;
    /** The owner wants to say the side of the marked view once more. */
    private boolean again;

    // Only while it is open.
    private FrameLayout holder;
    private LayoutLook look;
    /** Read by the thread of the recorder too, like the next one. */
    private volatile WholePane pane;
    /** Counts the looks, so that a late picture of the one before is not taken for one of this video. */
    private volatile int round;
    private LinearLayout side;
    private ScrollView scroll;
    private Question question;
    private LayoutSession.State found;
    /** Videos that this question has counted. */
    private int counted;
    /** Is there only when all is ready, and what stands there meanwhile. */
    private TextView use;
    private TextView wait;
    /** Shows the numbers of the frame again. */
    private Runnable numbers = () -> { };

    /** @param leave closes this and shows the list */
    RecorderSetUp(MainActivity a, Runnable leave) {
        this.a = a;
        this.leave = leave;
    }

    @Override
    public void open(FrameLayout holder) {
        this.holder = holder;
        holder.removeAllViews();
        LinearLayout all = new LinearLayout(a);
        boolean landscape = a.landscape();
        all.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        pane = new WholePane(a);
        int match = ViewGroup.LayoutParams.MATCH_PARENT;
        all.addView(pane, landscape ? new LinearLayout.LayoutParams(0, match, 2) : new LinearLayout.LayoutParams(match, 0, 1));
        side = Look.column(a);
        scroll = Look.scroll(side);
        Look.fill(all, scroll);
        holder.addView(all);
        begin();
    }

    /** Looks for the video, or asks for what is missing. */
    private void begin() {
        if (RadarNeeds.files(a)) {
            a.radar().endSetUp();
            ask(Question.FILES);
            return;
        }
        // Without any source Radar has closed its own readers, and goes on by itself after endSetUp().
        a.radar().beginSetUp(Collections.emptyList());
        pane.forget();
        int mine = ++round;
        look = new LayoutLook(a, wanted, () -> false, new LayoutLook.Listener() {
            @Override
            public void onChange() {
                tick();
            }

            @Override
            public void onPicture(RawFrame whole) {
                WholePane to = pane;
                if (to != null && round == mine) to.take(whole);
            }
        });
        ask(Question.WAIT);
        look.open();
        holder.postDelayed(ticker, TICK_MS);
    }

    private void end() {
        holder.removeCallbacks(ticker);
        if (look != null) look.close();
        look = null;
        steps.pause();
    }

    @Override
    public void close() {
        end();
        WholePane old = pane;
        pane = null;
        if (old != null) old.borders(null, null);
        a.radar().endSetUp();
    }

    /** Android has answered: files or another folder can be read now. */
    @Override
    public void answered() {
        boolean open = pane != null;
        if (open) end();
        // What was said belongs to the videos of the folder before.
        steps.clear();
        wanted = RecorderLink.ANY;
        before = null;
        borders = null;
        again = false;
        if (open) begin(); // Else open() does it.
    }

    @Override
    public boolean back() {
        switch (question) {
            case BORDERS:
                borders = null;
                break;
            case SIDES:
                if (again) again = false;
                else steps.divided(null);
                break;
            case CHECK:
                steps.divided(null);
                break;
            default:
                return false;
        }
        ask();
        return true;
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            tick();
            if (look != null) holder.postDelayed(this, TICK_MS);
        }
    };

    @Override
    public void show(RadarState state) {
    }

    /** What has changed by itself: the picture, the search, other videos. */
    private void tick() {
        if (look == null || pane == null) return;
        steps.alike(look.alike());
        if (steps.isAlike()) {
            if (question != Question.ALIKE) ask(Question.ALIKE);
        } else if (pane.live()) {
            String video = look.series();
            boolean other = !video.isEmpty() && !video.equals(steps.video());
            steps.video(video, SystemClock.elapsedRealtime());
            steps.videos(look.cameras());
            if (other && steps.choice() == null && before != null) steps.divided(look.divided(before));
            if (other) borders = null;
            Question now = question();
            if (other || now != question || now != Question.BORDERS && counted != steps.count()
                    || now == Question.DIVISION && found != look.session().state()) ask(now);
        }
        pane.show(a.getText(steps.isAlike() ? SetUpWords.alike()
                : SetUpWords.look(look.state(), look.refused(), look.session().state())));
        ready();
    }

    private void ready() {
        if (use == null) return;
        boolean ready = pane.live() && (steps.allSeen() || steps.next() != null);
        Look.visible(use, ready);
        Look.visible(wait, !ready);
        Look.set(wait, a.getText(pane.live() ? R.string.rec_moment : R.string.rec_live_first));
    }

    /** What must be asked next. */
    private Question question() {
        if (look == null) return Question.FILES;
        if (steps.isAlike()) return Question.ALIKE;
        if (steps.video().isEmpty() || !wanted.equals(RecorderLink.ANY) && !wanted.equals(steps.video())) return Question.WAIT;
        if (borders != null) return Question.BORDERS;
        if (steps.choice() == null) return Question.DIVISION;
        return again || !steps.complete() ? Question.SIDES : Question.CHECK;
    }

    private void ask() {
        ask(question());
    }

    private void ask(Question now) {
        if (now != question) scroll.scrollTo(0, 0);
        question = now;
        use = wait = null;
        counted = steps.count();
        numbers = () -> { };
        side.removeAllViews();
        Look.visible(pane, now != Question.FILES);
        found = look == null ? null : look.session().state();
        if (now != Question.BORDERS) pane.borders(null, null);
        pane.steps(steps, now == Question.DIVISION ? look.proposal() : null, now == Question.SIDES || now == Question.CHECK
                ? this::tapped : null);
        switch (now) {
            case FILES: files(); break;
            case ALIKE: alike(); break;
            case DIVISION: division(); break;
            case BORDERS: borders(); break;
            case SIDES: sides(); break;
            case CHECK: check(); break;
            default: waiting();
        }
        Look.add(side, Look.button(a, R.drawable.ui_ic_back, R.string.back, false, () -> {
            if (!back()) leave.run();
        }));
        ready();
    }

    private void tapped(LayoutChoice.View v) {
        steps.mark(v);
        ask();
    }

    private TextView text(CharSequence s, int color) {
        return Look.add(side, Look.text(a, s, Look.TEXT, color));
    }

    // --- The questions

    /** Android must let Radar read the video first. */
    private void files() {
        boolean settings = a.refused(RadarNeeds.FILES);
        Look.add(side, Look.title(a, R.string.access_recorder));
        text(a.getText(settings ? R.string.access_files_refused
                : RadarNeeds.onlySomeFiles(a) ? R.string.access_files_some : R.string.access_files), R.color.text);
        Look.add(side, Look.button(a, 0, settings ? R.string.permission_settings : R.string.permission_files_allow, true,
                () -> a.ask(RadarNeeds.fileQuestion())));
        folder(side, a);
    }

    /** Android's own page to choose a folder, with what is good to know about it. */
    static void folder(LinearLayout to, MainActivity a) {
        String chosen = FolderAccess.name(a);
        Rows.link(to, R.drawable.ui_ic_settings, R.string.access_folder, a::askFolder).detail(chosen == null
                ? a.getText(R.string.access_folder_text) : a.getString(R.string.access_folder_chosen, chosen));
        if (chosen == null) return;
        // The wrong folder hides the right one on the same stick.
        Rows.link(to, R.drawable.ui_ic_remove, R.string.access_folder_off, a::dropFolder).detail(a.getText(R.string.access_folder_off_text));
        // With a chosen folder nothing else asks for this any more, but it counts for one stick only.
        if (VideoAccess.of(a) == VideoAccess.ALL) return;
        Rows.link(to, R.drawable.ui_ic_settings, R.string.permission_files_allow, () -> a.ask(RadarNeeds.fileQuestion()))
                .detail(a.getText(R.string.access_files_also));
    }

    private void waiting() {
        Look.add(side, Look.title(a, R.string.rec_title));
        text(a.getText(R.string.rec_parked), R.color.text);
        if (!wanted.equals(RecorderLink.ANY)) leaveOut(wanted);
        folder(side, a);
    }

    private void alike() {
        Look.add(side, Look.title(a, R.string.rec_title));
        text(a.getText(SetUpWords.alike()), R.color.warning);
        folder(side, a);
    }

    /** With several videos the owner must know which one he sees. */
    private void head(int title) {
        if (steps.count() > 1) {
            Look.add(side, Look.text(a, a.getString(R.string.rec_video, steps.number(), steps.count()), Look.SMALL, R.color.text_dim));
        }
        Look.add(side, Look.title(a, title));
    }

    /** Nothing goes out of the list of the owner without a word. */
    private void replaces() {
        if (AutoSetUp.takesOut(a.radar().settings())) text(a.getText(R.string.rec_replaces), R.color.warning);
    }

    private void leaveOut(String video) {
        Look.add(side, Look.button(a, 0, R.string.rec_leave_out, false, () -> goOn(steps.leaveOut(video))));
    }

    private void division() {
        head(R.string.rec_division_title);
        boolean usual = look.usual() && CameraGuard.rule(a) == CameraRule.MAKER_APP;
        if (usual) {
            text(a.getText(R.string.rec_usual_text), R.color.text);
            replaces();
            Look.add(side, Look.button(a, 0, R.string.rec_usual, true, this::useUsual));
        }
        LayoutChoice proposal = look.proposal();
        text(a.getText(usual ? R.string.rec_usual_else : found == LayoutSession.State.LOOKING ? R.string.rec_division_text
                : proposal == null ? SetUpWords.look(look.state(), null, found)
                : found == LayoutSession.State.FOUND ? R.string.rec_division_found : R.string.rec_division_guess), R.color.text);
        LinearLayout row = null;
        int grid = -1;
        for (int i = 0; i < GRIDS.length; i++) {
            Layout l = Layout.grid(GRIDS[i][0], GRIDS[i][1]);
            boolean proposed = proposal != null && proposal.layout.views.equals(l.views) && proposal.layout.empty.isEmpty();
            if (proposed) grid = i;
            if (i % 4 == 0) Look.add(side, row = new LinearLayout(a));
            row.addView(tile(new DivisionSign(a, l, proposed ? R.color.on_accent : R.color.text), GRID_NAMES[i], proposed,
                    () -> divide(proposed ? look.proposal() : look.divided(l))), tileSize(i % 4, 60));
        }
        if (proposal != null && grid < 0) {
            Look.add(side, Look.button(a, 0, R.string.rec_as_found, true, () -> divide(look.proposal())));
        }
        Rows.link(side, R.drawable.ui_ic_view_two, R.string.rec_other, () -> {
            borders = new Borders(look.proposal());
            ask();
        }).detail(a.getText(R.string.rec_other_text));
        if (steps.count() > 1) leaveOut(steps.video());
        // Another video can grow too, for example that of a phone app.
        if (!usual) folder(side, a);
    }

    private void divide(LayoutChoice c) {
        if (c == null) return; // The video has changed in this moment.
        before = c.layout;
        borders = null;
        again = false;
        steps.divided(c);
        ask();
    }

    /** The first player: its lenses are measured, and views that go through this page have lost that. */
    private void useUsual() {
        AutoSetUp.useRecorder(a.radar().settings());
        saved();
    }

    private View tile(View sign, int name, boolean main, Runnable tap) {
        LinearLayout tile = new LinearLayout(a);
        tile.setGravity(Gravity.CENTER);
        int pad = Look.dp(a, 6);
        tile.setPadding(pad, pad, pad, pad);
        int match = ViewGroup.LayoutParams.MATCH_PARENT;
        tile.addView(sign, new LinearLayout.LayoutParams(match, match));
        tile.setContentDescription(a.getText(name));
        Look.touch(tile, main ? R.color.accent : R.color.raised, tap);
        return tile;
    }

    private LinearLayout.LayoutParams tileSize(int column, int height) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Look.dp(a, Math.max(height, Look.TOUCH)), 1);
        lp.leftMargin = column == 0 ? 0 : Look.dp(a, 8);
        return lp;
    }

    private void sides() {
        LayoutChoice.View now = steps.marked();
        List<LayoutChoice.View> all = steps.choice().views;
        head(R.string.rec_side_title);
        text(all.size() == 1 ? a.getText(R.string.rec_side_one)
                : a.getString(R.string.rec_side_text, all.indexOf(now) + 1, all.size()), R.color.text);
        if (now.guess() != null) text(a.getString(R.string.rec_side_hint, a.getString(Names.of(now.guess()))), R.color.text_dim);
        LinearLayout row = null;
        for (int i = 0; i < LayoutChoice.SIDES.length; i++) {
            Place p = LayoutChoice.SIDES[i];
            if (i % 2 == 0) Look.add(side, row = new LinearLayout(a));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.leftMargin = i % 2 == 0 ? 0 : Look.dp(a, 8);
            row.addView(CarSign.tile(a, p, steps.said(now) && now.place() == p, () -> say(p)), lp);
        }
        Look.add(side, Look.button(a, 0, R.string.rec_not_used, false, () -> say(null)));
        if (steps.count() > 1) leaveOut(steps.video());
    }

    private void say(Place p) {
        again = false;
        steps.say(p);
        ask();
    }

    private void check() {
        LayoutChoice.View now = steps.marked();
        head(R.string.setup_check_title);
        text(a.getText(R.string.rec_check_text), R.color.text);
        List<Place> missing = steps.notWatched();
        if (!missing.isEmpty()) {
            text(a.getString(SetUpWords.notWatched(), Names.places(a, missing)), R.color.warning);
        }
        replaces();
        wait = text("", R.color.warning);
        use = Look.add(side, Look.button(a, 0, steps.next() == null ? R.string.setup_confirm : R.string.rec_next, true,
                () -> goOn(steps.finish())));
        TextView name = Look.text(a, now.place() == null ? a.getText(R.string.rec_not_used) : a.getText(Names.of(now.place())),
                Look.TEXT, R.color.accent);
        Look.add(side, new Rows.Row(a, R.drawable.ui_ic_cameras, a.getText(R.string.rec_side), name, () -> {
            again = true;
            ask();
        }));
        if (now.place() == null) return;
        Switch mirror = Rows.toggle(a, now.mirror());
        Look.add(side, new Rows.Row(a, R.drawable.ui_ic_mirror, a.getText(R.string.setup_mirror), mirror, () -> {
            steps.mirror(!now.mirror());
            ask();
        }));
        Rows.link(side, R.drawable.ui_ic_view_one, R.string.rec_lens, () -> {
            steps.nextLens();
            ask();
        }).detail(a.getText(SetUpWords.lens(now.lens().kind)));
    }

    /** @param next the video to ask about, or null when all are done */
    private void goOn(String next) {
        again = false;
        if (next != null) {
            wanted = next;
            end();
            begin();
            return;
        }
        List<SourceConfig> all = steps.confirmed();
        if (all.isEmpty()) {
            // All videos were left out.
            leave.run();
            return;
        }
        AutoSetUp.useViews(a.radar().settings(), all);
        saved();
    }

    private void saved() {
        a.radar().save();
        // The first views switch this on, and the start of the player must be able to reach Radar then.
        if (a.radar().settings().startWithCar) MainActivity.host().startsWithCar(a.getApplicationContext(), true);
        leave.run();
        // The one tap on the notice meant all of it: there Radar asks for the rest and starts.
        if (a.beginning()) a.open(MainActivity.LIVE);
    }

    // --- Views of unequal sizes

    private void borders() {
        head(R.string.rec_borders_title);
        text(a.getText(R.string.rec_borders_text), R.color.text);
        LinearLayout row = new LinearLayout(a);
        Look.add(side, row);
        for (int i = 0; i < borders.count(); i++) {
            int index = i;
            TextView b = Look.button(a, 0, R.string.rec_frame, i == borders.marked(), () -> {
                borders.mark(index);
                ask();
            });
            b.setText(a.getString(R.string.rec_frame, i + 1));
            row.addView(b, tileSize(i, Look.TOUCH));
        }
        if (borders.mayAdd()) {
            TextView b = Look.button(a, 0, R.string.rec_frame_add, false, () -> {
                borders.add();
                ask();
            });
            b.setContentDescription(a.getText(R.string.rec_frame_add_text));
            row.addView(b, tileSize(1, Look.TOUCH));
        }
        TextView over = text(a.getText(R.string.rec_borders_over), R.color.warning);
        TextView done = Look.add(side, Look.button(a, 0, R.string.rec_borders_done, true,
                () -> divide(borders.overlap() ? null : look.divided(borders.layout()))));
        Runnable left = edge(R.string.setup_part_left, f -> f.partLeft, SetUpSteps::partLeft);
        Runnable top = edge(R.string.setup_part_top, f -> f.partTop, SetUpSteps::partTop);
        Runnable right = edge(R.string.setup_part_right, f -> f.partRight, SetUpSteps::partRight);
        Runnable bottom = edge(R.string.setup_part_bottom, f -> f.partBottom, SetUpSteps::partBottom);
        numbers = () -> {
            left.run();
            top.run();
            right.run();
            bottom.run();
            boolean overlap = borders.overlap();
            Look.visible(over, overlap);
            Look.visible(done, !overlap);
            pane.moved();
        };
        if (borders.mayRemove()) {
            Look.add(side, Look.button(a, R.drawable.ui_ic_remove, R.string.rec_frame_remove, false, () -> {
                borders.remove();
                ask();
            }));
        }
        EditView edit = new EditView(a, () -> numbers.run(), () -> {
            borders.snap();
            numbers.run();
        });
        edit.edit(borders.now(), SetUpSteps.Step.PART);
        pane.borders(borders, edit);
        numbers.run();
    }

    private Runnable edge(int name, ToIntFunction<SourceConfig> get, ObjIntConsumer<SourceConfig> set) {
        // In percent for the user, in thousandths inside.
        IntSupplier now = () -> get.applyAsInt(borders.now()) / 10;
        return Rows.steps(side, name, now, v -> {
            set.accept(borders.now(), v * 10);
            numbers.run();
        }, 1);
    }
}
