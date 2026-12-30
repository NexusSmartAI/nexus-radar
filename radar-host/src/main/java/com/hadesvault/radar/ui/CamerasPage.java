/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.Manifest;
import android.content.Intent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.Watch;
import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.AutoSetUp;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.source.CameraGuard;
import com.hadesvault.radar.core.source.CameraInfo;
import com.hadesvault.radar.core.source.MakerApp;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Lists the cameras and screen parts. A tap opens the set-up of one of them. */
final class CamerasPage extends Page {
    private FrameLayout holder;
    private LinearLayout list;
    private boolean started;
    /** Null while the list is shown. It stays when the user leaves the app for a moment. */
    private CameraEditor editor;
    /** The same for the check of four cameras. */
    private FourCheck four;
    /** The chosen cameras in the list, and what is written there while Radar does not run. */
    private final Map<String, Rows.Row> rows = new HashMap<>();
    private final Map<String, String> texts = new HashMap<>();
    /** The rarely needed things are shown too. */
    private boolean more;

    CamerasPage(MainActivity a) {
        super(a);
    }

    @Override
    View create() {
        holder = new FrameLayout(a);
        return holder;
    }

    @Override
    void start() {
        started = true;
        if (four != null) four.open(holder);
        else if (editor == null) showList();
        else editor.open(holder);
    }

    @Override
    void stop() {
        started = false;
        if (four != null) four.close();
        if (editor != null) editor.close();
    }

    @Override
    void onRotated(boolean landscape) {
        if (four != null) {
            four.close();
            four.open(holder);
        }
        if (editor == null) return;
        editor.close();
        editor.open(holder);
    }

    @Override
    void onPermission() {
        if (editor == null && four == null) showList();
    }

    @Override
    void onScreen(Intent data) {
        if (editor != null) editor.onScreen(data);
    }

    @Override
    boolean back() {
        if (four != null) {
            leaveEditor();
            return true;
        }
        if (editor == null) return false;
        if (!editor.back()) leaveEditor();
        return true;
    }

    /** More room for the picture, and a wrong tap does not throw the changes away. */
    @Override
    boolean navigation() {
        return editor == null && four == null;
    }

    @Override
    void show(RadarState state) {
        if (editor == null && four == null) {
            states(state);
            return;
        }
        if (state.motion.moving()) {
            leaveEditor();
            a.say(a.getText(R.string.setup_parked));
        } else if (four != null) {
            four.show(state);
        } else {
            editor.show(state);
        }
    }

    /** Here, and only here, the driver reads why a side is not watched. */
    private void states(RadarState state) {
        for (Map.Entry<String, Rows.Row> e : rows.entrySet()) {
            String what = texts.get(e.getKey());
            SourceView v = state.running ? state.source(e.getKey()) : null;
            if (v != null) {
                Watch w = Watch.of(v.live(), v.banner);
                what += '\n' + (w == Watch.YES ? a.getString(R.string.watch_yes) : w == Watch.STARTING ? a.getString(Names.of(v))
                        : a.getString(R.string.watch_not_why, a.getString(Names.of(v))));
            }
            e.getValue().detail(what);
        }
    }

    private void showList() {
        rows.clear();
        texts.clear();
        list = Look.column(a);
        holder.removeAllViews();
        holder.addView(Look.scroll(list));
        Look.add(list, Look.title(a, R.string.nav_cameras));
        if (CameraGuard.forbidden(a)) {
            // No camera is offered, because it would never be opened.
            Look.add(list, Look.text(a, a.getText(MakerApp.find(a) != null ? R.string.setup_recorder_text
                    : R.string.setup_crashed), Look.TEXT, R.color.text_dim));
            fill(null, true);
            return;
        }
        if (!a.mayUseCamera()) {
            permission();
            fill(null, true);
            return;
        }
        TextView reading = Look.add(list, Look.text(a, a.getText(R.string.setup_reading), Look.TEXT, R.color.text_dim));
        LinearLayout asked = list;
        a.radar().cameras(found -> {
            if (!started || list != asked || editor != null || four != null) return;
            list.removeView(reading);
            fill(found, false);
        });
    }

    private void permission() {
        boolean settings = a.refused(Manifest.permission.CAMERA);
        LinearLayout card = Look.card(list);
        Look.add(card, Look.text(a, a.getText(settings ? R.string.permission_refused : R.string.permission_text),
                Look.TEXT, R.color.text));
        Look.add(card, Look.button(a, R.drawable.ui_ic_cameras,
                settings ? R.string.permission_settings : R.string.permission_allow, true,
                () -> a.ask(Manifest.permission.CAMERA)));
    }

    /** @param found null when it could not be read */
    private void fill(List<CameraInfo> found, boolean noPermission) {
        List<SourceConfig> known = ViewPlan.sorted(a.radar().settings().sources());
        for (SourceConfig s : known) {
            CameraInfo info = null;
            if (found != null) {
                for (CameraInfo c : found) {
                    if (s.id.equals(SourceConfig.CAMERA + c.id)) info = c;
                }
            }
            Rows.Row row = row(s, a.getString(Names.of(s.place)));
            String what = s.isCamera() ? info != null ? name(info) : a.getString(R.string.camera_id, s.cameraId())
                    : a.getString(s.isScreen() ? R.string.setup_screen : R.string.setup_recorder);
            if (s.isCamera() && found != null && info == null) what = a.getString(R.string.setup_gone, what);
            rows.put(s.id, row);
            texts.put(s.id, s.checked ? what : a.getString(R.string.setup_unchecked, what));
        }
        states(a.radar().state());
        CameraProposal proposal = known.isEmpty() ? CameraProposal.of(found) : null;
        if (proposal != null) {
            Look.add(list, new Rows.Row(a, R.drawable.ui_ic_view_four, a.getText(R.string.setup_four), null, () -> check(proposal)))
                    .detail(a.getText(R.string.setup_four_text));
        }
        if (found != null && (more || proposal == null)) {
            boolean head = false;
            for (CameraInfo c : found) {
                SourceConfig fresh = SourceConfig.of(c);
                if (a.radar().settings().source(fresh.id) != null) continue;
                if (!head) Rows.head(list, R.string.setup_not_used);
                head = true;
                row(fresh, name(c)).detail(a.getText(R.string.setup_add));
            }
        }
        if (!noPermission && (found == null || found.isEmpty())) {
            Look.add(list, Look.text(a, a.getText(found == null ? R.string.setup_error : R.string.setup_none),
                    Look.TEXT, R.color.text));
        }
        if (!more) {
            Rows.link(list, R.drawable.ui_ic_more, R.string.setup_more, () -> {
                more = true;
                showList();
            });
            reversing(known);
            return;
        }
        if (!all(known)) {
            Rows.link(list, R.drawable.ui_ic_cameras, R.string.setup_recorder_use, () -> {
                AutoSetUp.useRecorder(a.radar().settings());
                a.radar().save();
                showList();
            }).detail(a.getText(R.string.setup_recorder_use_text));
        }
        Rows.head(list, R.string.setup_360_title);
        Look.add(list, Look.text(a, a.getText(R.string.setup_360), Look.TEXT, R.color.text_dim));
        SourceConfig screen = new SourceConfig(SetUpSteps.newScreen(known));
        row(screen, a.getString(R.string.setup_screen_add)).detail(a.getText(R.string.setup_screen_text));
        reversing(known);
    }

    /** All four views of the recorder are in the list. */
    private static boolean all(List<SourceConfig> known) {
        int n = 0;
        for (SourceConfig s : known) if (s.isRecorder()) n++;
        return n == SourceConfig.RECORDER_PLACES.length;
    }

    /** Only when Radar opens cameras, or may do so. */
    private void reversing(List<SourceConfig> known) {
        boolean camera = known.isEmpty() && !CameraGuard.forbidden(a);
        for (SourceConfig s : known) camera |= s.isCamera();
        if (!camera) return;
        Rows.head(list, R.string.setup_reverse_title);
        Look.add(list, Look.text(a, a.getText(R.string.reverse_warning), Look.TEXT, R.color.warning));
    }

    private Rows.Row row(SourceConfig c, String name) {
        String title = name.substring(0, 1).toUpperCase(Locale.ENGLISH) + name.substring(1);
        return Look.add(list, new Rows.Row(a, c.isScreen() ? R.drawable.ui_ic_screen : R.drawable.ui_ic_cameras, title,
                null, () -> edit(c)));
    }

    private String name(CameraInfo c) {
        return a.getString(c.side == CameraInfo.Side.BACK ? R.string.camera_back
                : c.side == CameraInfo.Side.FRONT ? R.string.camera_front : R.string.camera_external, c.id);
    }

    private void edit(SourceConfig c) {
        if (a.radar().state().motion.moving()) {
            a.say(a.getText(R.string.setup_parked));
            return;
        }
        editor = new CameraEditor(a, c.copy(), this::leaveEditor);
        a.updateNavigation();
        editor.open(holder);
    }

    private void check(CameraProposal proposal) {
        if (a.radar().state().motion.moving()) {
            a.say(a.getText(R.string.setup_parked));
            return;
        }
        four = new FourCheck(a, proposal, this::leaveEditor);
        a.updateNavigation();
        four.open(holder);
    }

    private void leaveEditor() {
        FourCheck check = four;
        if (check != null) {
            four = null;
            check.close();
            a.updateNavigation();
            showList();
            return;
        }
        CameraEditor old = editor;
        if (old == null) return;
        editor = null; // First, because closing can call show().
        old.close();
        a.updateNavigation();
        showList();
    }
}
