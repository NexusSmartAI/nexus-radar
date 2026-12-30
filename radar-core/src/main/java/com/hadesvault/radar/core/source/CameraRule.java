/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import java.util.function.BooleanSupplier;

/**
 * Whether Radar may open cameras on this player, and if not, why. Every way to a camera goes through this one rule, see
 * {@link CameraGuard}. A player that is not known counts as one with a 360 app of its maker: a second app at the cameras can
 * end the picture of all of them, also while the car drives backwards. No Android here.
 */
public enum CameraRule {
    /** The owner has chosen it after the warning, and nothing speaks against it. */
    OPEN,
    /** A known 360 app of the maker is on the player. Nobody can change that. */
    MAKER_APP,
    /** An app of the player looks like a 360 app by its name. Nobody can change that either. */
    LIKE_360,
    /** All cameras failed just after Radar had opened one here. */
    CRASHED,
    /** Nothing is known about the player, and the owner has not chosen it. */
    ASK_OWNER;

    /** @param like360 asked last, because it looks through all apps */
    static CameraRule of(boolean makerApp, boolean crashed, boolean chosen, BooleanSupplier like360) {
        if (makerApp) return MAKER_APP;
        if (crashed) return CRASHED;
        if (!chosen) return ASK_OWNER;
        return like360.getAsBoolean() ? LIKE_360 : OPEN;
    }

    public boolean open() {
        return this == OPEN;
    }
}
