/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.Test;

/** Nothing outside of the one question may allow the cameras of an unknown player, and each start asks the rule. */
public class CameraWaysTest {
    private static Set<String> with(String word) throws IOException {
        Set<String> out = new TreeSet<>();
        for (String top : new String[]{"src/main/java", "../radar-core/src/main/java", "../radar-client/src/main/java"}) {
            assertTrue(top, Files.isDirectory(Paths.get(top)));
            try (Stream<Path> all = Files.walk(Paths.get(top))) {
                for (Path p : all.filter(x -> x.toString().endsWith(".java")).collect(Collectors.toList())) {
                    if (new String(Files.readAllBytes(p), StandardCharsets.UTF_8).contains(word)) {
                        out.add(p.getFileName().toString());
                    }
                }
            }
        }
        return out;
    }

    @Test
    public void onlyTheQuestionAllowsCameras() throws IOException {
        assertEquals("[CameraQuestion.java]", with("CameraConsent.give(").toString());
    }

    @Test
    public void theServiceNeverLooksAtAChosenCameraAlone() throws IOException {
        // Set-up, tap and start with the player all go through RadarNeeds.cameras, which asks the guard.
        assertEquals("[RadarService.java]", with("RadarNeeds.cameras(").toString());
        assertTrue(with("CameraGuard.forbidden(").contains("RadarNeeds.java"));
    }
}
