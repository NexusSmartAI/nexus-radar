/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.source.CameraInfo;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The usual order of the four cameras of a car, as a proposal that the owner checks on the pictures. Free of Android. */
final class CameraProposal {
    private static final Place[] USUAL = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};

    /** Always four, in the order of USUAL. */
    final List<SourceConfig> four;

    private CameraProposal(List<SourceConfig> four) {
        this.four = four;
    }

    /** @return null unless exactly four cameras of the player are alike: only then the order is more than a guess */
    static CameraProposal of(List<CameraInfo> found) {
        if (found == null) return null;
        for (CameraInfo model : found) {
            List<SourceConfig> alike = new ArrayList<>();
            for (CameraInfo c : found) {
                if (c.sensorTurn == model.sensorTurn && Arrays.equals(c.frameSizes, model.frameSizes)
                        && Arrays.equals(c.previewSizes, model.previewSizes)) alike.add(SourceConfig.of(c));
            }
            if (alike.size() != USUAL.length) continue;
            CameraProposal p = new CameraProposal(alike);
            p.name();
            return p;
        }
        return null;
    }

    /** The two pictures change their places. */
    void swap(int a, int b) {
        SourceConfig first = four.get(a);
        four.set(a, four.get(b));
        four.set(b, first);
        name();
    }

    private void name() {
        for (int i = 0; i < USUAL.length; i++) four.get(i).place = USUAL[i];
    }
}
