/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.Zone;

/**
 * Something without a name is only worth a mark when it stands low, near and in the way. Flower pots beside the parked car, and
 * everything along the road, would else fill the picture with marks that nobody needs.
 */
public final class InTheWay {
    /** In a picture that was not made straight the lower edge must be so deep. */
    static final float NEAR_ROW = 0.6f;
    /** Share of the strip. A frame around nearly the whole view points at nothing: it is a wall or a yard beside the road. */
    static final float WIDEST = 0.6f;
    /** So sure is no answer: it can only go on with something that is known already. */
    private static final float NEVER = 2;

    private InTheWay() {
    }

    /**
     * Leaves out the other ones.
     *
     * @param view with it the places in post are still those in its strip, else those in the picture of the camera
     */
    public static void keep(PostProcess post, WideView view, Zone zone) {
        for (int i = post.count - 1; i >= 0; i--) {
            if (post.kinds[i] == Kind.OBJECT && !stays(post.found[i], view, zone)) post.remove(i);
        }
    }

    private static boolean stays(Detection d, WideView view, Zone zone) {
        if (view == null) return d.bottom >= NEAR_ROW && zone.holds(d.left, d.right, d.bottom);
        if (!view.inTheWay(d)) return false;
        if (d.right - d.left <= WIDEST) return true;
        // Somebody who comes up to the camera until he fills the view keeps his mark and his name. A wall never had one.
        d.doubt = NEVER;
        return d.kind == Kind.PERSON;
    }
}
