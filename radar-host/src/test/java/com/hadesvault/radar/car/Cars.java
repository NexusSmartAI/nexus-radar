/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.Symbols;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import java.util.Arrays;

/** Made-up states for the tests of this package. */
final class Cars {
    private Cars() {
    }

    static CarState.Camera live(Place p, Scene s) {
        return live(p, s, AlertLevel.NONE, false);
    }

    static CarState.Camera live(Place p, Scene s, AlertLevel level, boolean moved) {
        return new CarState.Camera("cam:" + p, p, true, "", s, level, moved);
    }

    static CarState.Camera dark(Place p) {
        return new CarState.Camera("cam:" + p, p, false, "Taken away", new Scene(), AlertLevel.NONE, false);
    }

    static CarState state(CarState.Camera... all) {
        return new CarState(Arrays.asList(all), CarState.Say.NOTHING);
    }

    static CarState.Say alert(AlertLevel level, String text, String brief, int symbol, String note) {
        return new CarState.Say(level, text, brief, symbol, note, note, "", "");
    }

    static CarState.Say message(String text, String hint) {
        return new CarState.Say(AlertLevel.NONE, "", "", Symbols.NONE, "", "", text, hint);
    }

    /** One more object. */
    static Scene add(Scene s, int id, Kind kind, float left, float top, float right, float bottom) {
        int n = s.count++;
        s.ids[n] = id;
        s.kinds[n] = kind;
        s.levels[n] = AlertLevel.NONE;
        s.boxes[n * 4] = left;
        s.boxes[n * 4 + 1] = top;
        s.boxes[n * 4 + 2] = right;
        s.boxes[n * 4 + 3] = bottom;
        return s;
    }
}
