/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ApprovalsTest {
    private static final String A = print("a");
    private static final String B = print("b");
    private final Map<String, String> file = new HashMap<>();
    private final Approvals approvals = new Approvals(Collections.<String, Object>emptyMap(), all -> {
        file.clear();
        file.putAll(all);
    });

    private static String print(String certificate) {
        return Approvals.print(new byte[][]{certificate.getBytes(StandardCharsets.UTF_8)});
    }

    @Test
    public void nameAndCertificateMustFit() {
        assertFalse(approvals.has("launcher", A));
        assertTrue(approvals.add("launcher", A));
        assertTrue(approvals.has("launcher", A));
        assertFalse(approvals.has("launcher", B));
        assertFalse(approvals.has("other", A));
        assertFalse(approvals.has("launcher", null));
        assertFalse(approvals.has(null, A));
    }

    @Test
    public void newKeyReplacesTheOldOne() {
        approvals.add("launcher", A);
        approvals.add("launcher", B);
        assertFalse(approvals.has("launcher", A));
        assertEquals(Collections.singletonMap("launcher", B), file);
    }

    @Test
    public void removingTellsAndIsStored() {
        List<String> told = new ArrayList<>();
        approvals.onRemoved(told::add);
        approvals.add("launcher", A);
        approvals.remove("launcher");
        approvals.remove("launcher");
        assertEquals(Collections.singletonList("launcher"), told);
        assertFalse(approvals.has("launcher", A));
        assertTrue(file.isEmpty());
    }

    @Test
    public void numberIsLimited() {
        for (int i = 0; i < Approvals.MAX; i++) assertTrue(approvals.add("app" + i, A));
        assertFalse(approvals.add("one.more", A));
        assertTrue(approvals.add("app3", B));
    }

    @Test
    public void damagedFileGivesNoApproval() {
        Map<String, Object> bad = new HashMap<>();
        bad.put("number", 5);
        bad.put("empty", "");
        bad.put("short", "abc");
        bad.put("upper", A.toUpperCase());
        bad.put("good", A);
        Approvals read = new Approvals(bad, all -> { });
        assertEquals(Collections.singletonList("good"), read.list());
        assertFalse(read.has("empty", ""));
        assertFalse(approvals.add("x", ""));
        assertFalse(approvals.add("x", null));
    }

    @Test
    public void callerIsTheOneApprovedPackage() {
        approvals.add("launcher", A);
        assertEquals("launcher", approvals.caller(new String[]{"launcher"}, p -> A));
        assertNull(approvals.caller(new String[]{"launcher"}, p -> B));
        assertNull(approvals.caller(new String[]{"launcher"}, p -> null));
        assertNull(approvals.caller(new String[]{"other"}, p -> A));
        assertNull(approvals.caller(null, p -> A));
        assertNull(approvals.caller(new String[]{null}, p -> A));
    }

    @Test
    public void sharedUserIdWithTwoApprovedPackagesIsRefused() {
        approvals.add("one", A);
        assertEquals("one", approvals.caller(new String[]{"one", "two"}, p -> A));
        approvals.add("two", A);
        assertNull(approvals.caller(new String[]{"one", "two"}, p -> A));
    }

    @Test
    public void fingerprint() {
        byte[] x = {1};
        byte[] y = {2};
        assertEquals("4bf5122f344554c53bde2ebb8cd2b7e3d1600ad631c385a5d7cce23c7785459a", Approvals.print(new byte[][]{x}));
        assertEquals(Approvals.print(new byte[][]{x, y}), Approvals.print(new byte[][]{y, x}));
        assertNotEquals(Approvals.print(new byte[][]{x}), Approvals.print(new byte[][]{x, y}));
        assertNull(Approvals.print(new byte[0][]));
        assertNull(Approvals.print(null));
        approvals.add("two.signers", Approvals.print(new byte[][]{x, y}));
        assertFalse(approvals.has("two.signers", Approvals.print(new byte[][]{x})));
    }
}
