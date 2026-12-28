/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

/** What is known about the movement of the car. Unknown stays unknown; nothing is guessed. */
public final class Motion {
    /** Chosen by the driver with a button. It helps where GPS has no signal, for example in a garage. */
    public enum Choice { NONE, PARKING, REVERSING }

    public static final Motion UNKNOWN = new Motion(Float.NaN, Choice.NONE);

    /** NaN when unknown. */
    public final float kmh;
    public final Choice choice;

    public Motion(float kmh, Choice choice) {
        this.kmh = kmh >= 0 ? kmh : Float.NaN;
        this.choice = choice;
    }

    public boolean known() {
        return !Float.isNaN(kmh);
    }

    /** Certainly not standing. */
    public boolean moving() {
        return known() && kmh > Thresholds.STANDING_MAX;
    }

    public Motion withChoice(Choice c) {
        return new Motion(kmh, c);
    }

    /** The driver's choice ends by itself when the car is clearly faster than parking or reversing. */
    public Motion withSpeed(float v) {
        boolean over = choice == Choice.PARKING && v > Thresholds.SLOW_MAX
                || choice == Choice.REVERSING && v > Thresholds.REVERSE_MAX;
        return new Motion(v, over ? Choice.NONE : choice);
    }
}
