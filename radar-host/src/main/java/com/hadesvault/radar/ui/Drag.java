/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.Zone;
import com.hadesvault.radar.core.source.SourceConfig;

/**
 * One finger that moves the area, the lines, the screen part or its fixed place. It works with the way the finger has gone since it came
 * down, so nothing jumps under it. Free of Android; pixels are pixels of the shown picture.
 */
final class Drag {
    enum Grip { AREA_TOP, AREA_LEFT, AREA_RIGHT, AREA_ALL, HORIZON, MARK, PART_START, PART_END, PART_ALL }

    /** How far down in the area the side handles are, 0 upper edge, 1 lower edge. */
    static final float SIDE_DOWN = 0.7f;
    private static final float SIDE_SHARE = Zone.TOP_SHARE + (1 - Zone.TOP_SHARE) * SIDE_DOWN;

    final Grip grip;
    private final SetUpSteps.Step step;
    private final SourceConfig from;
    private final float x;
    private final float y;

    private Drag(Grip grip, SetUpSteps.Step step, SourceConfig from, float x, float y) {
        this.step = step;
        this.grip = grip;
        this.from = from;
        this.x = x;
        this.y = y;
    }

    /** @param x finger in pixels. @return null when nothing is there */
    static Drag start(SetUpSteps.Step step, SourceConfig config, float x, float y, int w, int h, float radius) {
        if (w <= 0 || h <= 0) return null;
        SourceConfig c = SetUpSteps.framed(config, step);
        Grip best = null;
        float bestDistance = radius;
        for (Grip g : Grip.values()) {
            if (!shown(g, step, c)) continue;
            boolean line = g == Grip.HORIZON || g == Grip.MARK;
            float dx = line ? 0 : handleX(g, c) * w - x;
            float dy = handleY(g, c) * h - y;
            float distance = (float) Math.hypot(dx, dy);
            if (distance > bestDistance) continue;
            best = g;
            bestDistance = distance;
        }
        if (best == null) best = inside(step, c, x / w, y / h);
        return best == null ? null : new Drag(best, step, c.copy(), x / w, y / h);
    }

    /** Whether the grip has a handle of its own that is drawn. */
    static boolean shown(Grip g, SetUpSteps.Step step, SourceConfig c) {
        switch (g) {
            case AREA_TOP: case AREA_LEFT: case AREA_RIGHT: return step == SetUpSteps.Step.AREA;
            case HORIZON: return step == SetUpSteps.Step.LINES && c.horizon != SourceConfig.NO_LINE;
            case MARK: return step == SetUpSteps.Step.LINES && c.markRow != SourceConfig.NO_LINE;
            case PART_START: case PART_END: return framing(step);
            default: return false;
        }
    }

    private static boolean framing(SetUpSteps.Step step) {
        return step == SetUpSteps.Step.PART || step == SetUpSteps.Step.ANCHOR;
    }

    /** Share of the width. c comes from SetUpSteps.framed(). A handle beside the picture is brought to its edge. */
    static float handleX(Grip g, SourceConfig c) {
        switch (g) {
            case AREA_TOP: return c.zoneCenter / 100f;
            case AREA_LEFT: return Math.max(0, c.zone().leftAt(handleY(g, c)));
            case AREA_RIGHT: return Math.min(1, c.zone().rightAt(handleY(g, c)));
            case PART_START: return c.partLeft / 1000f;
            case PART_END: return c.partRight / 1000f;
            default: return 0.5f;
        }
    }

    static float handleY(Grip g, SourceConfig c) {
        float top = c.zoneTop / 100f;
        switch (g) {
            case AREA_TOP: return top;
            case AREA_LEFT: case AREA_RIGHT: return top + (1 - top) * SIDE_DOWN;
            case HORIZON: return c.horizon / 100f;
            case MARK: return c.markRow / 100f;
            case PART_START: return c.partTop / 1000f;
            case PART_END: return c.partBottom / 1000f;
            default: return 0.5f;
        }
    }

    private static Grip inside(SetUpSteps.Step step, SourceConfig c, float x, float y) {
        if (step == SetUpSteps.Step.AREA) {
            Zone z = c.zone();
            return y >= z.top && x >= z.leftAt(y) && x <= z.rightAt(y) ? Grip.AREA_ALL : null;
        }
        if (!framing(step)) return null;
        return x * 1000 >= c.partLeft && x * 1000 <= c.partRight && y * 1000 >= c.partTop && y * 1000 <= c.partBottom
                ? Grip.PART_ALL : null;
    }

    /** Writes the new values into c, always inside their limits. */
    void move(SourceConfig config, float toX, float toY, int w, int h) {
        if (w <= 0 || h <= 0) return;
        SourceConfig c = SetUpSteps.framed(config, step);
        float dx = toX / w - x;
        float dy = toY / h - y;
        int percentX = Math.round(dx * 100);
        int percentY = Math.round(dy * 100);
        int partX = Math.round(dx * 1000);
        int partY = Math.round(dy * 1000);
        switch (grip) {
            case AREA_TOP:
                c.zoneTop = from.zoneTop + percentY;
                break;
            case AREA_LEFT:
                c.zoneWidth = from.zoneWidth - Math.round(dx * 200 / SIDE_SHARE);
                break;
            case AREA_RIGHT:
                c.zoneWidth = from.zoneWidth + Math.round(dx * 200 / SIDE_SHARE);
                break;
            case AREA_ALL:
                c.zoneCenter = from.zoneCenter + percentX;
                c.zoneTop = from.zoneTop + percentY;
                break;
            case HORIZON:
                SetUpSteps.horizon(c, from.horizon + percentY);
                break;
            case MARK:
                SetUpSteps.mark(c, from.markRow + percentY);
                break;
            case PART_START:
                SetUpSteps.partLeft(c, from.partLeft + partX);
                SetUpSteps.partTop(c, from.partTop + partY);
                break;
            case PART_END:
                SetUpSteps.partRight(c, from.partRight + partX);
                SetUpSteps.partBottom(c, from.partBottom + partY);
                break;
            default:
                // The whole part moves and keeps its size.
                int width = from.partRight - from.partLeft;
                int height = from.partBottom - from.partTop;
                c.partLeft = SetUpSteps.limit(from.partLeft + partX, 0, 1000 - width);
                c.partTop = SetUpSteps.limit(from.partTop + partY, 0, 1000 - height);
                c.partRight = c.partLeft + width;
                c.partBottom = c.partTop + height;
        }
        SetUpSteps.frame(config, step, c);
        config.clean();
    }
}
