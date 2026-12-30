/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** An unknown player is one with a 360 app, until its owner says something else; and there is one way to a camera only. */
public class CameraRuleTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void onlyTheChoiceOfTheOwnerOpensAnUnknownPlayer() {
        assertEquals(CameraRule.ASK_OWNER, CameraRule.of(false, false, false, () -> false));
        assertEquals(CameraRule.OPEN, CameraRule.of(false, false, true, () -> false));
        for (CameraRule r : CameraRule.values()) assertEquals(r == CameraRule.OPEN, r.open());
    }

    @Test
    public void theChoiceNeverCountsAgainstWhatIsKnown() {
        for (boolean chosen : new boolean[]{false, true}) {
            for (boolean crashed : new boolean[]{false, true}) {
                assertEquals(CameraRule.MAKER_APP, CameraRule.of(true, crashed, chosen, () -> true));
            }
            assertEquals(CameraRule.CRASHED, CameraRule.of(false, true, chosen, () -> false));
        }
        assertEquals(CameraRule.LIKE_360, CameraRule.of(false, false, true, () -> true));
    }

    @Test
    public void looksThroughTheAppsOnlyWhenItMatters() {
        CameraRule.of(false, false, false, () -> {
            throw new AssertionError("asked too early");
        });
    }

    @Test
    public void theChoiceCountsForOneSystemAndOneWarning() throws IOException {
        File f = new File(folder.getRoot(), "chosen");
        assertFalse(CameraConsent.holds(f, "1 system"));
        assertTrue(CameraConsent.write(f, "1 system"));
        assertTrue(CameraConsent.holds(f, "1 system"));
        assertFalse("after an update of the player", CameraConsent.holds(f, "1 system2"));
        assertFalse("after a new warning", CameraConsent.holds(f, "2 system"));
        assertTrue(CameraConsent.write(f, ""));
        assertFalse(CameraConsent.holds(f, "1 system"));
        assertFalse("a broken file", CameraConsent.holds(folder.getRoot(), "1 system"));
    }

    @Test
    public void namesOf360Apps() {
        for (String s : new String[]{"com.baony.avm360", "com.maker.AVM", "com.x.panorama", "com.x.surroundview", "com.x.surround", "com.txavm", "com.x.around_view", "cn.quanjing.car"}) {
            assertTrue(s, LooksLike360.like(s));
        }
        for (String s : new String[]{"com.qihoo360.mobilesafe", "com.x.avmusic", "com.x.avmanager", "com.x.surroundsound", "com.android.camera2", "com.android.settings", "com.hadesvault.radar"}) {
            assertFalse(s, LooksLike360.like(s));
        }
    }

    /** Whoever adds a second way to a camera goes around the rule. This finds it. */
    @Test
    public void onlyTheGuardOpensCameras() throws IOException {
        List<String> opens = new ArrayList<>();
        int files = 0;
        for (String module : new String[]{"radar-core", "radar-host", "radar-client", "radar-app"}) {
            Path top = new File("../" + module + "/src/main").toPath();
            assertTrue(top.toString(), Files.isDirectory(top) || module.equals("radar-app"));
            if (!Files.isDirectory(top)) continue;
            try (Stream<Path> all = Files.walk(top)) {
                for (Path p : all.filter(x -> x.toString().endsWith(".java")).collect(Collectors.toList())) {
                    files++;
                    String text = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                    if (text.contains(".openCamera(")) opens.add(p.getFileName().toString());
                    assertFalse(p + " uses the old way to a camera", text.contains("android.hardware.Camera;")
                            || text.contains("hardware.Camera.open") || text.contains("ACTION_IMAGE_CAPTURE")
                            || text.contains("androidx.camera"));
                }
            }
        }
        assertTrue(files > 50);
        String guard = new String(Files.readAllBytes(new File("src/main/java/com/hadesvault/radar/core/source/CameraGuard.java")
                .toPath()), StandardCharsets.UTF_8);
        int begin = guard.indexOf("SourceState open("), asks = guard.indexOf("if (forbidden(context)) return SourceState.GUARDED;");
        assertTrue("asked first, at each opening", begin > 0 && asks > begin && asks < guard.indexOf(".openCamera("));
        assertEquals("one place only", guard.indexOf(".openCamera("), guard.lastIndexOf(".openCamera("));
        assertEquals("[CameraGuard.java]", opens.toString());
    }
}
