/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import java.util.ArrayList;
import java.util.List;

/**
 * The features that this version really has. All others are shown as "not in this version": the tired driver needs its
 * own face model. Low obstacles also are shown so as long as the detector has no classes for them.
 */
public final class Features {
    private Features() {
    }

    /** New objects for one run of the engine. PICTURE_LOST has two of them, one for pictures and one without. */
    public static List<Feature> create() {
        List<Feature> all = new ArrayList<>();
        all.add(new CloseObjects());
        all.add(new CrossTraffic());
        all.add(new ClosingIn());
        all.add(new DoorOpening());
        all.add(new BlindSpot());
        all.add(new LowObstacle(LowObstacle.known()));
        all.add(new MovedNear());
        all.add(new LaneLeaving());
        all.add(new TooClose());
        all.add(new AheadDroveOff());
        all.addAll(PictureLost.both());
        all.add(new Lens());
        return all;
    }
}
