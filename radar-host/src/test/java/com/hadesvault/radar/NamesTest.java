/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import static org.junit.Assert.assertEquals;

import com.hadesvault.radar.core.Banner;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class NamesTest {
    @Test
    public void theFirstBlindCameraIsNamedAlsoWhenItIsNotTheFirstOne() {
        assertEquals(1, Names.blind(Arrays.asList(Banner.WARNING, Banner.TOO_SLOW, Banner.STOPPED)));
        assertEquals(-1, Names.blind(Arrays.asList(Banner.WATCHING, Banner.DANGER)));
        assertEquals(-1, Names.blind(Collections.emptyList()));
    }

    @Test
    public void aLineBeginsWithABigLetter() {
        assertEquals("Rear: Too slow", Names.begin("rear: Too slow"));
        assertEquals("", Names.begin(""));
    }
}
