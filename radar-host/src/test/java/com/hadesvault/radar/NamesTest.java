/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class NamesTest {
    @Test
    public void aLineBeginsWithABigLetter() {
        assertEquals("Rear: not watched", Names.begin("rear: not watched"));
        assertEquals("", Names.begin(""));
    }
}
