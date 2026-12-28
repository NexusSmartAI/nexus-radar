/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Which pictures the live screen shows. */
final class ViewPlan {
    /** The names are saved, so do not rename them. */
    enum Mode {
        ONE(1), TWO(2), FOUR(4), TOP(1);

        final int size;

        Mode(int size) {
            this.size = size;
        }

        /** @return FOUR for an unknown name */
        static Mode of(String name) {
            for (Mode m : values()) {
                if (m.name().equals(name)) return m;
            }
            return FOUR;
        }
    }

    private ViewPlan() {
    }

    /** Front, rear, left, right, top view, inside. Sources of the same place keep their order. */
    static List<SourceConfig> sorted(List<SourceConfig> sources) {
        List<SourceConfig> out = new ArrayList<>(sources);
        out.sort(Comparator.comparing((SourceConfig c) -> c.place));
        return out;
    }

    static boolean possible(Mode m, List<SourceConfig> sources) {
        switch (m) {
            case TWO: return sources.size() >= 2;
            case FOUR: return sources.size() >= 3;
            case TOP: return !pool(m, sources).isEmpty();
            default: return true;
        }
    }

    /** The wanted mode, or the biggest one that fits. */
    static Mode usable(Mode wanted, List<SourceConfig> sources) {
        if (possible(wanted, sources)) return wanted;
        return possible(Mode.TWO, sources) ? Mode.TWO : Mode.ONE;
    }

    /** The next possible mode; the same one when there is no other. */
    static Mode next(Mode now, List<SourceConfig> sources) {
        Mode[] all = Mode.values();
        for (int i = 1; i < all.length; i++) {
            Mode m = all[(now.ordinal() + i) % all.length];
            if (possible(m, sources)) return m;
        }
        return now;
    }

    static int pages(Mode m, List<SourceConfig> sources) {
        return Math.max(1, (pool(m, sources).size() + m.size - 1) / m.size);
    }

    /** @param page starts at 0; too big or too small values are brought into the range */
    static List<SourceConfig> shown(Mode m, List<SourceConfig> sources, int page) {
        List<SourceConfig> pool = pool(m, sources);
        int from = Math.max(0, Math.min(page, pages(m, sources) - 1)) * m.size;
        return pool.subList(from, Math.min(pool.size(), from + m.size));
    }

    /** The page that holds this source; 0 when it is not there. */
    static int pageOf(Mode m, List<SourceConfig> sources, String id) {
        List<SourceConfig> pool = pool(m, sources);
        for (int i = 0; i < pool.size(); i++) {
            if (pool.get(i).id.equals(id)) return i / m.size;
        }
        return 0;
    }

    private static List<SourceConfig> pool(Mode m, List<SourceConfig> sources) {
        List<SourceConfig> all = sorted(sources);
        if (m == Mode.TOP) all.removeIf(c -> c.place != Place.TOP);
        return all;
    }
}
