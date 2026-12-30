/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.source.SourceConfig;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The order of the pictures on the live page, and which four stand side by side when all are shown. */
final class ViewPlan {
    static final int SIDE_BY_SIDE = 4;

    private ViewPlan() {
    }

    /** Front, rear, left, right, top view, inside. Sources of the same place keep their order. */
    static List<SourceConfig> sorted(List<SourceConfig> sources) {
        List<SourceConfig> out = new ArrayList<>(sources);
        out.sort(Comparator.comparing((SourceConfig c) -> c.place));
        return out;
    }

    static int pages(List<SourceConfig> sources) {
        return Math.max(1, (sources.size() + SIDE_BY_SIDE - 1) / SIDE_BY_SIDE);
    }

    /** @param page starts at 0; too big or too small values are brought into the range */
    static List<SourceConfig> shown(List<SourceConfig> sources, int page) {
        int from = Math.max(0, Math.min(page, pages(sources) - 1)) * SIDE_BY_SIDE;
        return sorted(sources).subList(from, Math.min(sources.size(), from + SIDE_BY_SIDE));
    }

    /** The one beside it, around the end. @param step 1 or -1. @return null without any source */
    static String next(List<SourceConfig> sources, String id, int step) {
        List<SourceConfig> all = sorted(sources);
        if (all.isEmpty()) return null;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(id)) return all.get((i + step + all.size()) % all.size()).id;
        }
        return all.get(0).id;
    }
}
