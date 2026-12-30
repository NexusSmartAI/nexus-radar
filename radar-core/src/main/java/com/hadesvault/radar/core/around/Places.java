/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

/** What a drawing asks: where everything is at one moment. Any thread. */
public interface Places {
    /** @return how many of the list are filled, at most {@link Around#MAX} */
    int read(long now, AroundThing[] out);

    /** A number for all that can be seen of it, 0 without anything: while it stays the same, a drawing would be the same again. */
    long look(long now);

    /** On which side one drives here. Without it nobody is said to come towards us. */
    Traffic traffic();

    /** The own car stands. While it drives, who comes towards us is wrong more often than right, so nobody may be told so. */
    default boolean stands(long now) {
        return true;
    }
}
