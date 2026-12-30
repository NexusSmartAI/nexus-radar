/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class MakerAppTest {
    @Test
    public void whatThePlayerSaysCountsFirstThenTheKnownApps() {
        assertEquals("com.example.view", MakerApp.choose(" com.example.view ", app -> true));
        assertEquals("com.baony.avm360", MakerApp.choose("", "com.baony.avm360"::equals));
        assertEquals("com.baony.avm360", MakerApp.choose(null, app -> true));
        assertNull(MakerApp.choose(" ", app -> false));
        assertNull(MakerApp.choose(null, app -> false));
    }
}
