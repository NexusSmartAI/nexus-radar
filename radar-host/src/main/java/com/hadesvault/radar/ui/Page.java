/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Intent;
import android.view.View;

import com.hadesvault.radar.core.RadarState;

/** One screen of the app. Between start() and stop() it is visible. */
abstract class Page {
    protected final MainActivity a;

    Page(MainActivity a) {
        this.a = a;
    }

    abstract View create();

    /** Becomes visible, also when the user comes back from another app: permissions may have changed. */
    void start() {
    }

    /** Must also work when start() did not finish. */
    void stop() {
    }

    /** New state of the engine, several times a second; only between start() and stop(). */
    void show(RadarState state) {
    }

    /** The answer to a question about a permission, while the page is visible. */
    void onPermission() {
    }

    /** The owner has chosen another folder of the recorder, or none any more. Android can say it while the page is not visible yet. */
    void onFolder() {
    }

    /** Android has taken its question about a permission back. */
    void onInterrupted() {
    }

    /** The answer to MainActivity.askScreen(). @param data null when it was no */
    void onScreen(Intent data) {
    }

    void onRotated(boolean landscape) {
    }

    /** @return true when the page went one step back by itself */
    boolean back() {
        return false;
    }

    /** Whether the main navigation is shown beside this page now. */
    boolean navigation() {
        return true;
    }
}
