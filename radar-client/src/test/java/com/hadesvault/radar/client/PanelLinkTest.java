/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class PanelLinkTest {
    private final List<String> done = new ArrayList<>();
    private boolean installed = true;
    private boolean covered = true;
    private long wait;

    private final PanelLink link = new PanelLink(new PanelLink.Actions() {
        @Override
        public boolean bind() {
            done.add("bind");
            return installed;
        }

        @Override
        public void unbind() {
            done.add("unbind");
        }

        @Override
        public void open(int width, int height) {
            done.add("open " + width + "x" + height);
        }

        @Override
        public void resize(int width, int height) {
            done.add("resize " + width + "x" + height);
        }

        @Override
        public void close() {
            done.add("close");
        }

        @Override
        public void cover(boolean on) {
            covered = on;
            done.add(on ? "cover" : "uncover");
            // Android takes the surface away with the view.
            if (on) link.onSurfaceGone();
        }

        @Override
        public void state(int state) {
            done.add("state " + state);
        }

        @Override
        public void alert(int level, String text) {
            done.add("alert " + level + text);
        }

        @Override
        public void detection(int detection) {
            done.add("detection " + detection);
        }

        @Override
        public void later(long ms) {
            wait = ms;
        }
    });

    private void expect(String... wanted) {
        assertEquals(Arrays.asList(wanted), done);
        done.clear();
    }

    private void live() {
        link.start(0);
        link.onConnected(0);
        link.onSurface(400, 300, 0);
        link.onState(RadarContract.STATE_LIVE, 0);
        done.clear();
    }

    @Test
    public void opensWhenConnectedAndVisible() {
        link.start(0);
        link.start(0);
        expect("bind", "state 100");
        link.onConnected(0);
        expect("uncover");
        link.onSurface(400, 300, 0);
        link.onSurface(400, 300, 0);
        expect("open 400x300");
        link.onState(RadarContract.STATE_LIVE, 0);
        link.onState(RadarContract.STATE_LIVE, 0);
        expect("state 2");
        link.onSurface(500, 300, 0);
        expect("resize 500x300");
    }

    @Test
    public void closesWithTheSurfaceAndWaitsForTheAnswer() {
        live();
        link.onSurfaceGone();
        expect("close");
        link.onSurface(400, 300, 0);
        expect();
        link.onClosed(0);
        expect("open 400x300");
    }

    @Test
    public void stopEndsEverything() {
        live();
        link.onAlert(RadarContract.LEVEL_DANGER, "x");
        done.clear();
        link.stop();
        link.stop();
        expect("alert 0", "close", "cover", "unbind");
        link.onClosed(1);
        link.onConnected(1);
        link.onTime(1);
        link.onState(RadarContract.STATE_LIVE, 1);
        link.onAlert(RadarContract.LEVEL_DANGER, "late");
        expect();
        link.start(2);
        expect("bind", "state 100");
    }

    @Test
    public void tellsAboutTheDetectionOnlyWhileOpen() {
        live();
        link.onDetection(RadarContract.DETECTION_NOT_AVAILABLE);
        expect("detection 0");
        link.stop();
        done.clear();
        link.onDetection(RadarContract.DETECTION_RUNNING);
        expect();
    }

    @Test
    public void lostRadarHidesPictureAndAlert() {
        live();
        link.onAlert(RadarContract.LEVEL_WARNING, "x");
        expect("alert 2x");
        link.onDisconnected();
        expect("cover", "alert 0", "state 100");
        link.onConnected(5);
        link.onSurface(400, 300, 5);
        expect("uncover", "open 400x300");
    }

    @Test
    public void hangingRadarHidesPicture() {
        live();
        link.onAlert(RadarContract.LEVEL_WARNING, "x");
        done.clear();
        link.onTime(PanelLink.SILENCE_MS);
        expect();
        link.onTime(PanelLink.SILENCE_MS + 1);
        expect("state 3", "cover", "alert 0", "close");
        assertTrue(covered);
        link.onTime(20_000);
        expect();
        link.onClosed(21_000);
        link.onSurface(400, 300, 21_000);
        expect("uncover", "open 400x300");
    }

    @Test
    public void stoppedRadarMayBeSilent() {
        live();
        link.onState(RadarContract.STATE_STOPPED, 10);
        expect("state 1");
        link.onTime(60_000);
        assertFalse(covered);
        link.onState(RadarContract.STATE_LIVE, 60_100);
        expect("state 2");
    }

    @Test
    public void asksAgainOnlyAfterApproval() {
        live();
        link.onState(RadarContract.STATE_NOT_APPROVED, 1);
        expect("cover", "state 0");
        link.onTime(100_000);
        expect();
        link.approved(100_000);
        link.onSurface(400, 300, 100_000);
        expect("uncover", "open 400x300");
    }

    @Test
    public void refusedPanelIsTriedAgainMoreAndMoreSlowly() {
        live();
        long now = 0;
        long before = 0;
        for (int i = 0; i < 10; i++) {
            link.onState(RadarContract.STATE_CLOSED, now);
            assertTrue(covered);
            assertTrue(wait >= before && wait <= 30_000);
            before = wait;
            link.onTime(now + wait - 1);
            assertTrue(covered);
            now += before;
            link.onTime(now);
            link.onSurface(400, 300, now);
            assertTrue(link.opened());
        }
        assertEquals(30_000, before);
    }

    @Test
    public void missingRadarIsTriedAgain() {
        installed = false;
        link.start(0);
        expect("bind", "state 101");
        assertEquals(1000, wait);
        installed = true;
        link.onTime(1000);
        expect("bind", "state 100");
    }

    @Test
    public void deadConnectionIsMadeAgain() {
        live();
        link.onDead(10);
        expect("cover", "state 100", "unbind");
        link.onTime(1010);
        expect("bind");
    }

    @Test
    public void surfaceIsNotBiggerThanUseful() {
        assertEquals(1, RadarPanel.scale(800, 480), 0);
        double s = RadarPanel.scale(1920, 1080);
        assertTrue(1920 * s * 1080 * s <= 800 * 480 + 1);
    }

    /** A card on the screen must not lift Radar above an app that needs the camera for the reversing view. */
    @Test
    public void theLauncherDoesNotMakeRadarMoreImportant() {
        for (int sdk = 26; sdk <= 35; sdk++) {
            int flags = RadarPanel.bindFlags(sdk);
            assertTrue((flags & Context.BIND_AUTO_CREATE) != 0);
            assertEquals(sdk < 29, (flags & Context.BIND_WAIVE_PRIORITY) != 0);
            assertEquals(sdk >= 29, (flags & Context.BIND_NOT_PERCEPTIBLE) != 0);
        }
    }
}
