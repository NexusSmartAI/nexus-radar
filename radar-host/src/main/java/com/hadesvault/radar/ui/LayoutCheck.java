/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.RadarNeeds;
import com.hadesvault.radar.core.AutoSetUp;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.recorder.FolderAccess;
import com.hadesvault.radar.core.recorder.VideoAccess;
import com.hadesvault.radar.core.source.LayoutHint;
import com.hadesvault.radar.core.source.LayoutHints;
import com.hadesvault.radar.core.source.PictureLayout;
import com.hadesvault.radar.core.source.PictureSink;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.host.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * One to four views in the recorder's video: first how its picture is divided, then which side each part shows. Radar can
 * propose both, but only what the owner has seen live and confirmed is saved.
 */
final class LayoutCheck implements Inner, PictureSink {
    private static final long LOOK_MS = 100;
    private static final int[] FORMS = {R.string.layout_one, R.string.layout_side_by_side, R.string.layout_stacked,
            R.string.layout_four};

    private final MainActivity a;
    private final Runnable leave;
    /** Null when this Radar has none. */
    private final LayoutHint hint = LayoutHints.make();
    private final SourceConfig whole;
    private final List<PicturePane> panes = new ArrayList<>();
    private FrameLayout holder;
    /** Null while the owner is asked how the picture is divided. */
    private PictureLayout layout;
    private PictureLayout proposed;
    private int part;
    private TextView use;
    private TextView wait;
    private long lookedMs;

    /** @param leave closes this and shows the list */
    LayoutCheck(MainActivity a, Runnable leave) {
        this.a = a;
        this.leave = leave;
        whole = PictureLayout.of(PictureLayout.Form.ONE).sources().get(0);
    }

    @Override
    public void open(FrameLayout holder) {
        this.holder = holder;
        build();
    }

    @Override
    public void close() {
        clear();
        a.radar().endSetUp();
    }

    @Override
    public boolean back() {
        if (layout == null) return false;
        layout = null;
        build();
        return true;
    }

    @Override
    public void answered() {
        build();
    }

    private void clear() {
        a.radar().removeSink(this);
        for (PicturePane p : panes) a.radar().removeSink(p);
        panes.clear();
        use = wait = null;
        holder.removeAllViews();
    }

    private void build() {
        clear();
        LinearLayout side = Look.column(a);
        if (RadarNeeds.files(a)) {
            a.radar().endSetUp();
            files(side);
            holder.addView(Look.scroll(side));
            return;
        }
        LinearLayout all = new LinearLayout(a);
        all.setOrientation(a.landscape() ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout pictures = new LinearLayout(a);
        pictures.setOrientation(LinearLayout.VERTICAL);
        all.addView(pictures, a.landscape() ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 2)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 2));
        if (layout == null) division(pictures, side);
        else sides(pictures, side);
        Look.fill(all, Look.scroll(side));
        holder.addView(all);
        a.radar().beginSetUp(layout == null ? Collections.singletonList(whole) : layout.sources());
        show(a.radar().state());
    }

    /** Android must let Radar read the video first. */
    private void files(LinearLayout to) {
        boolean settings = a.refused(RadarNeeds.FILES);
        Look.add(to, Look.title(a, R.string.access_recorder));
        Look.add(to, Look.text(a, a.getText(settings ? R.string.access_files_refused
                : RadarNeeds.onlySomeFiles(a) ? R.string.access_files_some : R.string.access_files), Look.TEXT, R.color.text));
        Look.add(to, Look.button(a, 0, settings ? R.string.permission_settings : R.string.permission_files_allow, true,
                () -> a.ask(RadarNeeds.fileQuestion())));
        folder(to, a);
        Look.add(to, Look.button(a, R.drawable.ui_ic_back, R.string.back, false, leave));
    }

    /** Android's own page to choose a folder, with what is good to know about it. */
    static void folder(LinearLayout to, MainActivity a) {
        Rows.link(to, R.drawable.ui_ic_settings, R.string.access_folder, a::askFolder).detail(a.getText(
                FolderAccess.chosen(a) ? R.string.access_folder_chosen : R.string.access_folder_text));
        // With a chosen folder nothing else asks for this any more, but it counts for one stick only.
        if (!FolderAccess.chosen(a) || VideoAccess.of(a) == VideoAccess.ALL) return;
        Rows.link(to, R.drawable.ui_ic_settings, R.string.permission_files_allow, () -> a.ask(RadarNeeds.fileQuestion()))
                .detail(a.getText(R.string.access_files_also));
    }

    private void division(LinearLayout pictures, LinearLayout side) {
        PicturePane pane = new PicturePane(a, whole.id, a.getString(R.string.setup_picture));
        Look.fill(pictures, pane);
        panes.add(pane);
        a.radar().addSink(pane);
        if (hint != null) a.radar().addSink(this);
        Look.add(side, Look.title(a, R.string.layout_title));
        Look.add(side, Look.text(a, a.getText(R.string.layout_text), Look.TEXT, R.color.text));
        wait = Look.add(side, Look.text(a, a.getText(R.string.layout_wait), Look.TEXT, R.color.warning));
        PictureLayout.Form own = proposed == null ? null : proposed.form();
        if (proposed != null && own == null) {
            String name = a.getString(R.string.layout_found, proposed.parts.size());
            Look.add(side, named(Look.button(a, 0, R.string.layout_found, true, () -> choose(proposed)), name));
        }
        for (PictureLayout.Form f : PictureLayout.Form.values()) {
            int text = FORMS[f.ordinal()];
            boolean fits = f == own;
            TextView b = Look.button(a, 0, text, fits, () -> choose(fits ? proposed : usual(f)));
            Look.add(side, fits ? named(b, a.getString(R.string.layout_proposed, a.getString(text))) : b);
        }
        folder(side, a);
        Look.add(side, Look.button(a, R.drawable.ui_ic_back, R.string.back, false, leave));
    }

    private static TextView named(TextView v, String text) {
        v.setText(text);
        return v;
    }

    /** What is set up already, when it has this form. */
    private PictureLayout usual(PictureLayout.Form f) {
        PictureLayout now = PictureLayout.of(a.radar().settings().sources());
        return now != null && now.form() == f ? now : PictureLayout.of(f);
    }

    private void choose(PictureLayout l) {
        layout = l;
        part = 0;
        build();
    }

    private void sides(LinearLayout pictures, LinearLayout side) {
        int columns = layout.form() == PictureLayout.Form.STACKED || layout.parts.size() == 1 ? 1 : 2;
        LinearLayout row = null;
        for (int i = 0; i < layout.parts.size(); i++) {
            if (i % columns == 0) {
                row = new LinearLayout(a);
                Look.fill(pictures, row);
            }
            int index = i;
            View v = picture(layout.parts.get(i));
            v.setAlpha(i == part ? 1 : 0.5f);
            v.setOnClickListener(x -> {
                part = index;
                build();
            });
            Look.fill(row, v);
        }
        PictureLayout.Part now = layout.parts.get(part);
        Look.add(side, Look.title(a, R.string.layout_sides_title));
        Look.add(side, Look.text(a, a.getText(R.string.layout_sides_text), Look.TEXT, R.color.text));
        TextView name = Look.text(a, name(now.place), Look.TEXT, R.color.accent);
        Look.add(side, new Rows.Row(a, R.drawable.ui_ic_cameras, a.getText(R.string.layout_side), name, () -> {
            layout = layout.withPlace(part, next(now.place));
            build();
        }));
        if (now.place != null) {
            Switch mirror = Rows.toggle(a, now.mirror);
            Look.add(side, new Rows.Row(a, R.drawable.ui_ic_mirror, a.getText(R.string.setup_mirror), mirror, () -> {
                layout = layout.withMirror(part, !now.mirror);
                build();
            }));
        }
        if (layout.form() != PictureLayout.Form.FOUR) {
            Look.add(side, Look.text(a, a.getText(R.string.layout_wide), Look.SMALL, R.color.text_dim));
        }
        wait = Look.add(side, Look.text(a, a.getText(R.string.layout_sides_wait), Look.TEXT, R.color.warning));
        use = Look.add(side, Look.button(a, 0, R.string.setup_confirm, true, this::save));
        Look.add(side, Look.button(a, R.drawable.ui_ic_back, R.string.back, false, this::back));
    }

    private View picture(PictureLayout.Part p) {
        if (p.place == null) {
            TextView none = Look.text(a, a.getText(R.string.layout_no_camera), Look.TEXT, R.color.text_dim);
            none.setGravity(android.view.Gravity.CENTER);
            return none;
        }
        PicturePane pane = new PicturePane(a, SourceConfig.recorder(p.place).id, name(p.place));
        pane.setContentDescription(name(p.place));
        panes.add(pane);
        a.radar().addSink(pane);
        return pane;
    }

    private String name(Place p) {
        return a.getString(p == null ? R.string.layout_no_camera : Names.of(p));
    }

    /** The four sides one after the other, then no camera. */
    static Place next(Place now) {
        List<Place> all = Arrays.asList(SourceConfig.RECORDER_PLACES);
        int i = all.indexOf(now) + 1;
        return i < all.size() ? all.get(i) : null;
    }

    private void save() {
        AutoSetUp.useLayout(a.radar().settings(), layout);
        a.radar().save();
        // The first layout switches this on, and the start of the player must be able to reach Radar then.
        if (a.radar().settings().startWithCar) MainActivity.host().startsWithCar(a.getApplicationContext(), true);
        leave.run();
    }

    @Override
    public void show(RadarState s) {
        if (use == null && wait == null) return;
        PictureLayout found = hint == null || layout != null ? null : hint.found();
        if (found != null && !same(found, proposed)) {
            proposed = found;
            build(); // Comes back here.
            return;
        }
        boolean live = !panes.isEmpty();
        for (PicturePane p : panes) p.show(s);
        for (SourceConfig c : layout == null ? Collections.singletonList(whole) : layout.sources()) {
            SourceView v = s.source(c.id);
            live &= v != null && v.live();
        }
        if (use != null) Look.visible(use, live);
        Look.visible(wait, !live);
    }

    /** The buttons are not made again under the finger of the owner for the same answer. */
    private static boolean same(PictureLayout a, PictureLayout b) {
        if (b == null || a.parts.size() != b.parts.size()) return false;
        for (int i = 0; i < a.parts.size(); i++) if (!a.parts.get(i).same(b.parts.get(i))) return false;
        return true;
    }

    /** Whole pictures for the proposal. */
    @Override
    public void onPicture(String sourceId, RawFrame frame) {
        long now = SystemClock.elapsedRealtime();
        if (!sourceId.equals(whole.id) || now - lookedMs < LOOK_MS) return;
        lookedMs = now;
        hint.look(frame, now);
    }
}
