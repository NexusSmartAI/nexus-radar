/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.io.File;
import java.util.Calendar;

public class AnyNameTest {
    private static String series(String path) {
        return AnyName.series(new File(path));
    }

    @Test
    public void readsTheTimeInManyForms() {
        for (String name : new String[]{"N0000024_20260128_101840_3min.ts", "20260128_101840.ts", "2026-01-28_10-18-40.mp4",
                "2026_0128_101840_001A.TS", "REC20260128101840.avi", "VID_20260128-101840-F.ts", "2026-01-28 10.18.40.ts",
                "2026-01-28T10-18-40.ts"}) {
            assertEquals(name, "20260128101840", AnyName.order(name));
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(AnyName.startMs(name));
            assertEquals(28, c.get(Calendar.DAY_OF_MONTH));
            assertEquals(18, c.get(Calendar.MINUTE));
        }
    }

    @Test
    public void aNumberThatIsNoTimeIsNotOne() {
        for (String name : new String[]{"x.ts", "REC_0012.ts", "20261350_101840.ts", "20260128_251840.ts",
                "99920260128101840111.ts"}) {
            assertEquals(name, "", AnyName.order(name));
            assertEquals(AnyName.UNKNOWN, AnyName.startMs(name));
        }
    }

    @Test
    public void knowsTheNamesOfTheFirstPlayer() {
        assertTrue(AnyName.usual("N0000024_20260128_101840_3min.ts"));
        assertTrue(AnyName.usual("n0000001_20200101_000000_5min.TS"));
        assertTrue(AnyName.usual("20260128_101840.ts"));
        assertFalse(AnyName.usual("N0000024_20260128_101840_3min.mp4"));
        assertFalse(AnyName.usual("holiday.ts"));
    }

    @Test
    public void laterNamesAreNewer() {
        assertTrue(AnyName.compare("N9_20260101_000000.ts", "N1_20260101_000300.ts") < 0);
        assertTrue(AnyName.compare("REC_9.ts", "REC_10.ts") < 0);
        assertTrue(AnyName.compare("REC_0010.ts", "REC_9.ts") > 0);
        assertEquals(0, AnyName.compare("a7.ts", "a7.ts"));
    }

    @Test
    public void videosOfOneCameraBelongTogether() {
        assertEquals(series("/s/DCIM/Camera/N0000024_20260128_101840_3min.ts"),
                series("/s/DCIM/Camera/N0000025_20260128_102140_3min.ts"));
        assertEquals(series("/s/Video/REC_12.ts"), series("/s/Video/REC_13.ts"));
        assertEquals("a folder for each day", series("/s/DVR/20260128/101840_1.ts"), series("/s/DVR/20260129/071840_2.ts"));
        assertEquals("not finished yet", series("/s/Video/REC_12.ts.tmp"), series("/s/Video/REC_12.ts"));
        assertEquals("another stick", series("/storage/1/DVR/REC_12.ts"), series("/storage/2/DVR/REC_12.ts"));
    }

    /** Radar was set up with one stick, and the owner puts another one in. */
    @Test
    public void theNameOfTheStickSaysNothing() {
        for (String below : new String[]{"REC_12.ts", "DVR/REC_12.ts", "DVR/front/REC_12.ts", "DCIM/Camera/20260128_101840.ts"}) {
            String first = series("/storage/1A2B-3C4D/" + below);
            for (String top : new String[]{"/storage/USB-DISK", "/storage/emulated/0", "/storage/emulated/10", "/mnt/usb1",
                    "/mnt/media_rw/9F00-11AA", "/mnt/usb_storage/DISK_A", "/sdcard"}) {
                assertEquals(top, first, series(top + "/" + below));
            }
        }
        assertEquals("//rec_#", series("/storage/1A2B-3C4D/REC_12.ts"));
        assertEquals("/dvr/rec_#", series("/storage/1A2B-3C4D/DVR/REC_12.ts"));
        assertEquals("dcim/camera/@", series("/storage/1A2B-3C4D/DCIM/Camera/20260128_101840.ts"));
        assertNotEquals(series("/storage/1/A/REC_12.ts"), series("/storage/1/B/REC_12.ts"));
        assertNotEquals("never the first player's", VideoSearch.USUAL, series("/storage/1/20260128_101840.ts"));
    }

    @Test
    public void camerasAreKeptApart() {
        String[][] pairs = {{"20260128_101840_F.ts", "20260128_101840_B.ts"}, {"20260128_101840_1.ts", "20260128_101840_2.ts"},
                {"cam1_20260128_101840.ts", "cam2_20260128_101840.ts"}, {"CH01-0012.ts", "CH02-0012.ts"},
                {"front/20260128_101840.ts", "rear/20260128_101840.ts"}, {"2026_0128_101840_001A.TS", "2026_0128_101840_001B.TS"}};
        for (String[] p : pairs) assertNotEquals(p[0], series("/s/DVR/" + p[0]), series("/s/DVR/" + p[1]));
    }

    @Test
    public void aNameCanSayWhichSideItIs() {
        Object[][] all = {{"20260128_101840_F.ts", Place.FRONT}, {"20260128_101840_B.ts", Place.REAR}, {"rear_0012.ts", Place.REAR},
                {"left/20260128_101840.ts", Place.LEFT}, {"RIGHT/20260128_101840.ts", Place.RIGHT},
                {"20260128_101840_R.ts", null}, {"20260128_101840.ts", null}, {"front/20260128_101840_B.ts", null},
                {"CH01-0012.ts", null}};
        for (Object[] one : all) assertEquals((String) one[0], one[1], AnyName.place(series("/s/DVR/" + one[0])));
    }

    @Test
    public void onlyVideosHaveSuchNames() {
        for (String name : new String[]{"a.ts", "A.TS", "b.mp4", "b.mp4.tmp", "c.m2ts", "d.AVI"}) assertTrue(name, VideoKind.named(name));
        for (String name : new String[]{"ts", ".ts", ".a.ts", "a.jpg", "a.tmp", "a.txt", ""}) assertFalse(name, VideoKind.named(name));
    }
}
