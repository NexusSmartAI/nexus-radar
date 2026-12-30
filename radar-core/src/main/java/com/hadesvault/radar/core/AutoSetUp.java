/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.List;

/** What Radar sets up by itself, so that the owner of a player with a recorder has nothing to choose. No Android here. */
public final class AutoSetUp {
    /** What it has done. NEW: nothing was chosen before. REPLACED: chosen cameras were taken out. */
    public enum Done { NOTHING, NEW, REPLACED }

    private AutoSetUp() {
    }

    /** @param makerApp the player has a 360 app of its maker, so its cameras must not be opened */
    static Done apply(RadarSettings s, boolean makerApp) {
        if (!makerApp) return Done.NOTHING;
        List<SourceConfig> old = s.sources();
        if (!s.recorderSetUp) {
            useRecorder(s);
            // It says something else for the recorder, so after an update it is shown once more, if that was not read already.
            if (!s.recorderNoticeRead) s.noticeRead = false;
            return old.isEmpty() ? Done.NEW : Done.REPLACED;
        }
        // Later the owner may take a view out, or add a part of the screen; only cameras can never work here.
        Done done = Done.NOTHING;
        for (SourceConfig c : old) {
            if (!c.isCamera()) continue;
            s.removeSource(c.id);
            done = Done.REPLACED;
        }
        return done;
    }

    /** The four views of the recorder's video instead of everything else; Radar starts with the car, because no camera is opened. */
    public static void useRecorder(RadarSettings s) {
        for (SourceConfig c : s.sources()) s.removeSource(c.id);
        for (Place p : SourceConfig.RECORDER_PLACES) s.put(SourceConfig.recorder(p));
        s.recorderSetUp = true;
        s.startWithCar = true;
    }
}
