/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.app.AlertDialog;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Switch;

import com.hadesvault.radar.RadarNeeds;
import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.RadarSettings;
import com.hadesvault.radar.core.around.Traffic;
import com.hadesvault.radar.outside.ApproveActivity;

/** Colours, display, speed, start with the car, floating window, and the way to "about" and to the fault report. */
final class SettingsPage extends Page {
    private Rows.Choice side;
    private Rows.Row metres;
    private Switch metresOn;
    private Rows.Row speed;
    private Rows.Row floating;
    private Switch floatingOn;
    private Rows.Row withCar;
    private Switch withCarOn;
    /** Android gives no camera to this app, so it will not tell either when the reversing view uses one. */
    private boolean blind;

    SettingsPage(MainActivity a) {
        super(a);
    }

    /** The side of the road is found by the country. Only when that is not possible, or was overruled, somebody must choose. */
    private void showTraffic() {
        boolean own = a.radar().settings().traffic != RadarSettings.TRAFFIC_AUTO;
        Look.visible(side, own || a.radar().traffic() == Traffic.UNKNOWN);
        side.offer(2, own);
        side.show();
    }

    @Override
    View create() {
        RadarSettings o = a.radar().settings();
        LinearLayout l = Look.column(a);
        Look.add(l, Look.title(a, R.string.nav_settings));
        boolean ownApp = MainActivity.host().ownApp();
        if (ownApp) theme(l, o);
        Look.add(l, new Rows.Choice(a, R.string.set_display, R.string.set_display_text,
                new int[]{R.string.display_car, R.string.display_pictures},
                () -> o.display == RadarSettings.DISPLAY_CAR ? 0 : 1, n -> {
                    o.display = n == 0 ? RadarSettings.DISPLAY_CAR : RadarSettings.DISPLAY_PICTURES;
                    a.radar().save();
                }));
        side = Look.add(l, new Rows.Choice(a, R.string.set_traffic, R.string.set_traffic_text,
                new int[]{R.string.traffic_left, R.string.traffic_right, R.string.traffic_by_itself},
                () -> o.traffic == RadarSettings.TRAFFIC_LEFT ? 0 : o.traffic == RadarSettings.TRAFFIC_RIGHT ? 1 : 2, n -> {
                    o.traffic = n == 0 ? RadarSettings.TRAFFIC_LEFT : n == 1 ? RadarSettings.TRAFFIC_RIGHT : RadarSettings.TRAFFIC_AUTO;
                    a.radar().save();
                    showTraffic();
                }));
        // start() reads the side; until then nothing is asked.
        Look.visible(side, false);
        metres = null;
        if (o.mayHaveMetres()) {
            metresOn = Rows.toggle(a, false);
            metres = Look.add(l, new Rows.Row(a, R.drawable.ui_ic_view_car, a.getText(R.string.set_metres), metresOn, () -> {
                if (o.metres == RadarSettings.METRES_YES) setMetres(false);
                else askCar();
            }));
        }
        speed = Rows.link(l, R.drawable.ui_ic_speed, R.string.set_speed, () -> {
            if (a.may(MainActivity.LOCATION[1])) a.openAppSettings();
            else a.ask(MainActivity.LOCATION);
        });
        floatingOn = Rows.toggle(a, o.floating);
        floating = Look.add(l, new Rows.Row(a, R.drawable.ui_ic_screen, a.getText(R.string.set_floating), floatingOn,
                () -> {
                    if (o.floating) setFloating(false);
                    else warnFloating();
                }));
        // The part that hears the start of the player can be switched off in the build.
        if (a.getResources().getBoolean(R.bool.outside_start)) {
            withCarOn = Rows.toggle(a, false);
            withCar = Look.add(l, new Rows.Row(a, R.drawable.ui_ic_start, a.getText(R.string.set_start), withCarOn, () -> {
                if (o.startWithCar && !o.needsReverseTest()) setWithCar(false);
                else askReversing();
            }));
        }
        if (ownApp && a.getResources().getBoolean(R.bool.outside_panel)) {
            Rows.link(l, R.drawable.ui_ic_view_two, R.string.outside_list_title, () -> ApproveActivity.manage(a));
        }
        Rows.link(l, R.drawable.ui_ic_report, R.string.report_title, () -> a.open(MainActivity.REPORT))
                .detail(a.getText(R.string.report_short));
        Rows.Row about = Rows.link(l, R.drawable.ui_ic_about, R.string.about_title, () -> a.open(MainActivity.ABOUT));
        if (ownApp) about.detail(a.getString(R.string.about_version, a.version()));
        return Look.scroll(l);
    }

    /** A launcher chooses the colours in its own settings. */
    private void theme(LinearLayout l, RadarSettings o) {
        int[] themes = {RadarSettings.THEME_NIGHT, RadarSettings.THEME_DAY, RadarSettings.THEME_AUTO};
        Rows.Choice row = Look.add(l, new Rows.Choice(a, R.string.set_theme, 0,
                new int[]{R.string.theme_night, R.string.theme_day, R.string.theme_auto}, () -> {
                    int now = RadarSettings.colours(o.theme, true, Build.VERSION.SDK_INT);
                    return now == themes[0] ? 0 : now == themes[1] ? 1 : 2;
                }, n -> {
                    o.theme = themes[n];
                    a.radar().save();
                    // The colours are chosen when the activity is created.
                    a.getWindow().getDecorView().post(a::recreate);
                }));
        // Older versions of Android have no colours of their own.
        row.offer(2, Build.VERSION.SDK_INT >= 29);
    }

    @Override
    void start() {
        update();
        // Radar itself reads it only while it runs.
        a.radar().readTraffic(this::showTraffic);
        a.radar().cameras(found -> {
            blind = found == null || found.isEmpty();
            update();
        });
    }

    /** In another car the lanes and places would be wrong, and nothing in the drawing would show it. */
    private void askCar() {
        new AlertDialog.Builder(a).setTitle(R.string.set_metres).setMessage(R.string.set_metres_check)
                .setPositiveButton(R.string.set_metres_yes, (d, which) -> setMetres(true))
                .setNegativeButton(R.string.set_metres_no, (d, which) -> setMetres(false)).show();
    }

    private void setMetres(boolean on) {
        a.radar().settings().metres = on ? RadarSettings.METRES_YES : RadarSettings.METRES_NO;
        a.radar().save();
        update();
    }

    /** The window could lie over the factory reversing picture, so nobody may switch it on without knowing that. */
    private void warnFloating() {
        CharSequence text = a.getText(R.string.set_floating_warning);
        if (blind) text = a.getString(R.string.main_two_texts, a.getText(R.string.set_floating_blind), text);
        new AlertDialog.Builder(a).setTitle(R.string.set_floating).setMessage(text)
                .setPositiveButton(R.string.set_floating_on, (d, which) -> setFloating(true))
                .setNegativeButton(R.string.set_floating_off, null).show();
    }

    /** Nobody is at the screen when Radar starts by itself, so the reversing camera must be known to work with it. */
    private void askReversing() {
        if (!a.radar().settings().needsReverseTest()) {
            setWithCar(true);
            return;
        }
        new AlertDialog.Builder(a).setTitle(R.string.set_start).setMessage(R.string.set_start_check)
                .setPositiveButton(R.string.set_start_checked, (d, which) -> {
                    a.radar().settings().reverseChecked = true;
                    setWithCar(true);
                })
                .setNegativeButton(R.string.set_start_not_checked, null).show();
    }

    private void setWithCar(boolean on) {
        a.radar().settings().startWithCar = on;
        a.radar().save();
        MainActivity.host().startsWithCar(a.getApplicationContext(), on);
        update();
    }

    private void setFloating(boolean on) {
        a.radar().settings().floating = on;
        a.radar().save();
        if (on && !Settings.canDrawOverlays(a)) a.openSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
        update();
    }

    @Override
    void onPermission() {
        update();
    }

    private void update() {
        speed.detail(a.getText(a.may(MainActivity.LOCATION[1]) ? R.string.set_speed_on : R.string.set_speed_off));
        RadarSettings o = a.radar().settings();
        if (metres != null) {
            metresOn.setChecked(o.metres == RadarSettings.METRES_YES);
            metres.detail(a.getText(o.metres == RadarSettings.METRES_YES ? R.string.set_metres_on : R.string.set_metres_off));
        }
        if (withCar != null) {
            withCarOn.setChecked(o.startWithCar && !o.needsReverseTest());
            withCar.detail(a.getText(o.startWithCar && o.needsReverseTest() ? R.string.set_start_again
                    : Build.VERSION.SDK_INT >= 30 ? R.string.set_start_tap
                    : RadarNeeds.readsRecorder(a) ? R.string.set_start_recorder : R.string.set_start_text));
        }
        floatingOn.setChecked(o.floating);
        floating.detail(a.getText(o.floating && !Settings.canDrawOverlays(a) ? R.string.set_floating_refused
                : blind ? R.string.set_floating_blind : R.string.set_floating_text));
    }
}
