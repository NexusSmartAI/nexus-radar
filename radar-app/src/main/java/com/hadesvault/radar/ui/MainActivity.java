/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Toast;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.R;
import com.hadesvault.radar.core.Radar;
import com.hadesvault.radar.core.RadarSettings;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.ScreenLink;
import com.hadesvault.radar.outside.RadarService;

import java.util.ArrayList;

/** The only activity of the app screens. It shows one page at a time and ignores everything in the intent that opened it. */
public final class MainActivity extends Activity {
    static final int NOTICE = 0, LIVE = 1, CAMERAS = 2, FEATURES = 3, ALERTS = 4, SETTINGS = 5, ABOUT = 6, REPORT = 7,
            LEGAL = 8;
    static final String[] LOCATION = {Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION};
    private static final int ASK_PERMISSION = 1;
    private static final int ASK_SCREEN = 2;
    private static final int SAVE_REPORT = 3;

    private final Radar.Listener listener = this::show;
    private final AlertLog log = new AlertLog();
    /** Android will not ask for these again; only its settings can change the answer. */
    private final ArrayList<String> refused = new ArrayList<>();
    private Radar radar;
    private Shell shell;
    private Page page;
    private int pageId;
    private boolean visible;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        radar = Radar.get(base);
        int theme = radar.settings().theme;
        if (theme == RadarSettings.THEME_AUTO) return;
        Configuration c = new Configuration();
        c.fontScale = 0; // Not set: keep the size the user has chosen in Android.
        c.uiMode = theme == RadarSettings.THEME_NIGHT ? Configuration.UI_MODE_NIGHT_YES
                : Configuration.UI_MODE_NIGHT_NO;
        applyOverrideConfiguration(c);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        // Without this Android keeps an image of the camera picture for the list of recent apps.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        shell = new Shell(this, landscape(), this::open);
        shell.setBackgroundColor(getColor(R.color.background));
        shell.setOnApplyWindowInsetsListener((v, insets) -> {
            pad(v, insets);
            return insets;
        });
        setContentView(shell);
        ArrayList<String> old = saved == null ? null : saved.getStringArrayList("refused");
        if (old != null) refused.addAll(old);
        pageId = saved == null ? LIVE : saved.getInt("page", LIVE); // onStart() shows it
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page", pageId);
        out.putStringArrayList("refused", refused);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        if (page == null) {
            show(pageId);
        } else {
            page.start();
            show(radar.state());
        }
        radar.listen(listener);
    }

    @Override
    protected void onStop() {
        visible = false;
        radar.unlisten(listener);
        page.stop();
        super.onStop();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        shell.turn(landscape());
        if (page == null || !visible) return;
        page.onRotated(landscape());
        show(radar.state());
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (page != null && page.back()) return;
        if (pageId == LEGAL) open(ABOUT);
        else if (pageId == ABOUT || pageId == REPORT) open(SETTINGS);
        else if (pageId != LIVE && pageId != NOTICE) open(LIVE);
        else super.onBackPressed();
    }

    /** Safe to call from inside a page: the change comes after the current event. */
    void open(int id) {
        shell.post(() -> {
            if (!isDestroyed()) show(id);
        });
    }

    private void show(int id) {
        if (page != null && visible) page.stop();
        pageId = radar.settings().noticeRead ? id : NOTICE;
        page = create(pageId);
        shell.show(page.create(), pageId);
        if (visible) page.start();
        updateNavigation();
        show(radar.state());
    }

    private Page create(int id) {
        switch (id) {
            case NOTICE: return new NoticePage(this);
            case CAMERAS: return new CamerasPage(this);
            case FEATURES: return new FeaturesPage(this);
            case ALERTS: return new AlertsPage(this);
            case SETTINGS: return new SettingsPage(this);
            case ABOUT: return new AboutPage(this);
            case REPORT: return new ReportPage(this);
            case LEGAL: return new LegalPage(this);
            default: return new LivePage(this);
        }
    }

    /** The page calls it when its answer to navigation() has changed. */
    void updateNavigation() {
        shell.navigation(page.navigation());
    }

    private void show(RadarState state) {
        if (!visible || page == null) return;
        if (state.alert.level != AlertLevel.NONE) {
            log.add(state.alert, Names.of(this, state.alert, state), System.currentTimeMillis(),
                    SystemClock.elapsedRealtime());
        }
        page.show(state);
    }

    Radar radar() {
        return radar;
    }

    AlertLog log() {
        return log;
    }

    /** What only these screens remember, like the number of pictures. */
    SharedPreferences own() {
        return getSharedPreferences("radar_ui", MODE_PRIVATE);
    }

    boolean landscape() {
        return getResources().getConfiguration().orientation != Configuration.ORIENTATION_PORTRAIT;
    }

    // --- Permissions

    boolean may(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    boolean mayUseCamera() {
        return may(Manifest.permission.CAMERA);
    }

    boolean refused(String permission) {
        return refused.contains(permission) && !may(permission);
    }

    /** Asks, or opens the Android settings when asking has no effect any more. */
    void ask(String... permissions) {
        if (refused(permissions[permissions.length - 1])) openAppSettings();
        else requestPermissions(permissions, ASK_PERMISSION);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        // Empty results mean that the question was interrupted, not that the answer was no.
        if (code != ASK_PERMISSION || results.length == 0) return;
        for (String p : permissions) {
            refused.remove(p);
            if (!may(p) && !shouldShowRequestPermissionRationale(p)) refused.add(p);
        }
        RadarService.permissionsChanged();
        if (visible && page != null) {
            page.onPermission();
            show(radar.state());
        }
    }

    void openAppSettings() {
        // Android may ask again after a visit there.
        refused.clear();
        openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
    }

    /** @param action a settings screen of Android for one app */
    void openSettings(String action) {
        try {
            startActivity(new Intent(action, Uri.fromParts("package", getPackageName(), null)));
        } catch (ActivityNotFoundException | SecurityException e) {
            say(getText(R.string.no_app_settings));
        }
    }

    /** Android's own question about the screen picture. The page gets the answer. */
    void askScreen() {
        try {
            Intent question = ScreenLink.question(this);
            if (question != null) {
                startActivityForResult(question, ASK_SCREEN);
                return;
            }
        } catch (ActivityNotFoundException | SecurityException e) {
            // Some car players have removed the question.
        }
        say(getText(R.string.screen_not_possible));
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        if (code == ASK_SCREEN && page != null) page.onScreen(result == RESULT_OK ? data : null);
        if (code == SAVE_REPORT && result == RESULT_OK && data != null && data.getData() != null) {
            ReportFile.write(this, data.getData());
        }
    }

    void saveReport() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/plain").putExtra(Intent.EXTRA_TITLE, ReportFile.NAME), SAVE_REPORT);
        } catch (ActivityNotFoundException | SecurityException e) {
            // Many car players have no file picker.
            ReportFile.write(this, null);
        }
    }

    // --- Small things

    String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    void say(CharSequence text) {
        Toast.makeText(getApplicationContext(), text, Toast.LENGTH_LONG).show();
    }

    @SuppressWarnings("deprecation")
    private static void pad(View v, WindowInsets insets) {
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
