/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.hadesvault.radar.core.source.CameraInfo;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class CameraProposalTest {
    private static CameraInfo camera(String id, int width) {
        return new CameraInfo(id, CameraInfo.Side.BACK, 0, false, new int[]{width, 480}, new int[]{width, 480});
    }

    @Test
    public void onlyFourLikeCamerasAreProposed() {
        List<CameraInfo> found = new ArrayList<>();
        assertNull(CameraProposal.of(null));
        found.add(camera("0", 1280));
        for (int i = 1; i <= 3; i++) found.add(camera("" + i, 640));
        assertNull(CameraProposal.of(found));
        found.add(camera("4", 640));
        CameraProposal p = CameraProposal.of(found);
        assertNotNull(p);
        assertEquals("cam:1", p.four.get(0).id);
        assertEquals(Place.FRONT, p.four.get(0).place);
        p.swap(0, 3);
        assertEquals("cam:4", p.four.get(0).id);
        assertEquals(Place.FRONT, p.four.get(0).place);
        assertEquals(Place.RIGHT, p.four.get(3).place);
        found.add(camera("5", 640));
        assertNull("five are more than a guess can order", CameraProposal.of(found));
    }
}
