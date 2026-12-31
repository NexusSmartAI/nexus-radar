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
import com.hadesvault.radar.RadarHost;
import com.hadesvault.radar.RadarNeeds;
import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.Radar;
import com.hadesvault.radar.core.RadarSettings;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.recorder.FolderAccess;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.ScreenLink;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.outside.RadarService;

import java.util.ArrayList;

/**
 * The only activity of the Radar screens, the same in the separate app and in a launcher with a built-in Radar. It shows one
 * page at a time. The separate app ignores everything in the intent that opened it; a launcher, whose activity is not
 * exported, says its colours and the wanted page there, see {@link RadarPages}.
 */
public final class MainActivity extends Activity {
    static final int NOTICE = 0, LIVE = 1, CAMERAS = 2, FEATURES = 3, ALERTS = 4, SETTINGS = 5, ABOUT = 6, REPORT = 7,
            LEGAL = 8;
    static final String[] LOCATION = {Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION};
    private static final int ASK_PERMISSION = 1;
    private static final int ASK_SCREEN = 2;
    private static final int SAVE_REPORT = 3;
    private static final int ASK_FOLDER = 4;
    /** Saved while the one tap on the notice is not carried out yet: ask Android and start. It survives the end of the process. */
    private static final String BEGIN = "begin";

    private final Radar.Listener listener = this::show;
    private final AlertLog log = new AlertLog();
    /** Android will not ask for these again; only its settings can change the answer. */
    private final ArrayList<String> refused = new ArrayList<>();
    private Radar radar;
    private Shell shell;
    private Page page;
    private int pageId;
    /** Where to go on after the notice of the first start. */
    private int afterNotice = LIVE;
    private boolean visible;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        radar = Radar.get(base);
        int theme = RadarSettings.colours(radar.settings().theme, host().ownApp(), Build.VERSION.SDK_INT);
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
        RadarService.tellHost(this);
        shell = new Shell(this, landscape(), this::open, host().ownApp() ? null : this::onBackPressed);
        shell.setBackgroundColor(getColor(R.color.background));
        shell.setOnApplyWindowInsetsListener((v, insets) -> {
            pad(v, insets);
            return insets;
        });
        setContentView(shell);
        ArrayList<String> old = saved == null ? null : saved.getStringArrayList("refused");
        if (old != null) refused.addAll(old);
        pageId = saved == null ? LIVE : saved.getInt("page", LIVE); // onStart() shows it
        if (saved != null) afterNotice = saved.getInt("after_notice", LIVE);
        if (saved != null || host().ownApp()) return;
        pageId = wanted(getIntent(), LIVE);
        afterNotice = pageId;
        colours(getIntent());
    }

    /** Only in a launcher: the pages are open already, maybe in the background. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (host().ownApp()) return;
        colours(intent);
        // An open set-up of a camera is not thrown away.
        if (page != null && !page.navigation() && pageId != NOTICE) return;
        int id = wanted(intent, pageId);
        if (id == pageId) return;
        if (pageId == NOTICE) afterNotice = id;
        else open(id);
    }

    private static int wanted(Intent intent, int otherwise) {
        int id = intent.getIntExtra(RadarPages.PAGE, otherwise);
        return id == LIVE || id == CAMERAS ? id : otherwise;
    }

    /** The colours of the launcher. They are kept here for pages that are opened from the notification. */
    private void colours(Intent intent) {
        if (!intent.hasExtra(RadarPages.NIGHT)) return;
        int theme = intent.getBooleanExtra(RadarPages.NIGHT, true) ? RadarSettings.THEME_NIGHT : RadarSettings.THEME_DAY;
        if (theme != radar.settings().theme) {
            radar.settings().theme = theme;
            radar.save();
        }
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        // The colours are chosen when the activity is created.
        if (dark != (theme == RadarSettings.THEME_NIGHT)) shell.post(this::recreate);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page", pageId);
        out.putInt("after_notice", afterNotice);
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
        begin();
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

    /** The user has read the notice of the first start. */
    void noticeRead() {
        boolean recorder = RadarNeeds.readsRecorder(this);
        radar.settings().readNotice(recorder);
        radar.save();
        own().edit().putBoolean(BEGIN, true).apply();
        // Where the cameras must be chosen, that page comes next.
        open(recorder ? LIVE : radar.settings().confirmed().isEmpty() ? CAMERAS : afterNotice);
    }

    /** Goes on after the notice: Android's questions, all in one go, then Radar starts if it has something to look at. */
    private void begin() {
        if (!visible || pageId == NOTICE || !beginning()) return;
        if (page instanceof LivePage) ((LivePage) page).begin();
        // On the page of the cameras nothing is chosen yet, so there is nothing to ask for. It goes on when the owner comes back.
        else if (!(page instanceof CamerasPage)) begun();
    }

    boolean beginning() {
        return own().getBoolean(BEGIN, false);
    }

    /** Android has answered, or there was nothing to ask. */
    void begun() {
        own().edit().remove(BEGIN).apply();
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
        begin();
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

    /** The app that Radar is built into. */
    static RadarHost host() {
        return RadarHost.get();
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
        if (code != ASK_PERMISSION) return;
        if (results.length == 0) {
            if (page != null) page.onInterrupted();
            return;
        }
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
        openSettings(action, getPackageName());
    }

    /** The page of Android about the other app with a Radar, where it can be uninstalled. */
    void openOther(String app) {
        openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app);
    }

    private void openSettings(String action, String app) {
        try {
            startActivity(new Intent(action, Uri.fromParts("package", app, null)));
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
        if (code == ASK_FOLDER && result == RESULT_OK && data != null) useFolder(data.getData());
        if (code == SAVE_REPORT && result == RESULT_OK && data != null && data.getData() != null) {
            ReportFile.write(this, data.getData());
        }
    }

    /** Android's own page to choose the folder of the recorder; only for reading. */
    void askFolder() {
        try {
            startActivityForResult(FolderAccess.question(), ASK_FOLDER);
        } catch (ActivityNotFoundException | SecurityException e) {
            say(getText(R.string.access_folder_none));
        }
    }

    private void useFolder(Uri folder) {
        if (!FolderAccess.keep(this, folder)) {
            say(getText(R.string.access_folder_wrong));
            return;
        }
        folderChanged();
    }

    /** The recorder's folder that was chosen is forgotten, and Radar looks for the video by itself again. */
    void dropFolder() {
        FolderAccess.drop(this);
        folderChanged();
    }

    private void folderChanged() {
        // The storage is looked at anew.
        radar.retry(SourceConfig.recorder(Place.FRONT).id);
        if (page == null) return;
        // Up to Android 11 the answer comes before the page is visible again.
        if (visible) page.onPermission();
        else page.onFolder();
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
        return host().version(this);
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
