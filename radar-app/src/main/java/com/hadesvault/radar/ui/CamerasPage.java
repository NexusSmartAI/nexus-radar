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
import com.hadesvault.radar.R;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.source.CameraInfo;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.List;
import java.util.Locale;

/** Lists the cameras and screen parts. A tap opens the set-up of one of them. */
final class CamerasPage extends Page {
    private FrameLayout holder;
    private LinearLayout list;
    private boolean started;
    /** Null while the list is shown. It stays when the user leaves the app for a moment. */
    private CameraEditor editor;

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
        if (editor == null) showList();
        else editor.open(holder);
    }

    @Override
    void stop() {
        started = false;
        if (editor != null) editor.close();
    }

    @Override
    void onRotated(boolean landscape) {
        if (editor == null) return;
        editor.close();
        editor.open(holder);
    }

    @Override
    void onPermission() {
        if (editor == null) showList();
    }

    @Override
    void onScreen(Intent data) {
        if (editor != null) editor.onScreen(data);
    }

    @Override
    boolean back() {
        if (editor == null) return false;
        if (!editor.back()) leaveEditor();
        return true;
    }

    /** More room for the picture, and a wrong tap does not throw the changes away. */
    @Override
    boolean navigation() {
        return editor == null;
    }

    @Override
    void show(RadarState state) {
        if (editor == null) return;
        if (state.motion.moving()) {
            leaveEditor();
            a.say(a.getText(R.string.setup_parked));
        } else {
            editor.show(state);
        }
    }

    private void showList() {
        list = Look.column(a);
        holder.removeAllViews();
        holder.addView(Look.scroll(list));
        Look.add(list, Look.title(a, R.string.nav_cameras));
        if (!a.mayUseCamera()) {
            permission();
            fill(null, true);
            return;
        }
        TextView reading = Look.add(list, Look.text(a, a.getText(R.string.setup_reading), Look.TEXT, R.color.text_dim));
        LinearLayout asked = list;
        a.radar().cameras(found -> {
            if (!started || list != asked || editor != null) return;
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
                    : a.getString(R.string.setup_screen);
            if (s.isCamera() && found != null && info == null) what = a.getString(R.string.setup_gone, what);
            row.detail(s.checked ? what : a.getString(R.string.setup_unchecked, what));
        }
        if (found != null) {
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
        Rows.head(list, R.string.setup_360_title);
        Look.add(list, Look.text(a, a.getText(R.string.setup_360), Look.TEXT, R.color.text_dim));
        SourceConfig screen = new SourceConfig(SetUpSteps.newScreen(known));
        row(screen, a.getString(R.string.setup_screen_add)).detail(a.getText(R.string.setup_screen_text));
        Rows.head(list, R.string.setup_reverse_title);
        Look.add(list, Look.text(a, a.getText(R.string.reverse_warning), Look.TEXT, R.color.warning));
    }

    private Rows.Row row(SourceConfig c, String name) {
        String title = name.substring(0, 1).toUpperCase(Locale.ENGLISH) + name.substring(1);
        return Look.add(list, new Rows.Row(a, c.isCamera() ? R.drawable.ui_ic_cameras : R.drawable.ui_ic_screen, title,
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

    private void leaveEditor() {
        CameraEditor old = editor;
        if (old == null) return;
        editor = null; // First, because closing can call show().
        old.close();
        a.updateNavigation();
        showList();
    }
}
