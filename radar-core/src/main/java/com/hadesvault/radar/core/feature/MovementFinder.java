/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import java.util.Arrays;

/**
 * Finds something that moves in the picture of a standing camera. It compares the picture, made of 80 x 45 cells, with
 * a slowly learned background. It takes out shaking of the camera and changes of the whole light, learns how much each
 * cell flickers (noise, rain, leaves), and ignores spots of light. One object per source; worker thread only.
 */
final class MovementFinder {
    static final int W = Sight.GREY_W / 4;
    static final int H = Sight.GREY_H / 4;
    private static final int N = W * H;
    private static final int[] NEXT = {-1, 1, -W, W};
    private static final int SHAKE = 3;
    private static final long MAX_GAP_MS = 3000;
    /** After so long a changed whole picture is the new background. */
    private static final long NEW_SCENE_MS = 1500;
    private static final float LEARN_CHANGE = 25;
    private static final float BACKGROUND_S = 8;
    private static final float CHANGED_S = 25;
    private static final float NOISE_S = 6;
    private static final float CHANGED_NOISE_S = 15;

    /** Whether something has moved. The fields below belong to it. */
    boolean moving;
    /** Another number for each new thing. */
    int number;
    float area, left, right, top, bottom;

    private final float[] cells = new float[N];
    private final float[] ground = new float[N];
    private final float[] noise = new float[N];
    /** Change of each cell against the background, 0 when it is explained by a small shake. */
    private final float[] change = new float[N];
    /** Background in the light of the present picture. */
    private final float[] expected = new float[N];
    private final boolean[] raw = new boolean[N];
    private final boolean[] changed = new boolean[N];
    private final int[] group = new int[N];
    private final int[] queue = new int[N];
    private long lastMs = Long.MIN_VALUE;
    private long learnMs;
    private int learned;
    private long wholeMs = -1;
    private int shiftX, shiftY;
    private float gain, offset;

    // The largest changed area of this picture.
    private int found;
    private float foundX, foundY, foundLeft, foundRight, foundTop, foundBottom;
    // The followed one.
    private boolean following;
    private long firstMs, seenMs, movedMs;
    private int pictures;
    private float startX, startY, startArea, lastX, lastY, lastArea;
    private float lastSeenX, lastSeenY;
    private boolean went;

    void look(byte[] grey, long now) {
        moving = false;
        pool(grey);
        if (lastMs == Long.MIN_VALUE || now - lastMs > MAX_GAP_MS || now < lastMs) {
            learn(now);
            lastMs = now;
            return;
        }
        float dt = (now - lastMs) / 1000f;
        lastMs = now;
        shake();
        light();
        if (learned < Thresholds.MOVE_LEARN_PICTURES || now - learnMs < Thresholds.MOVE_LEARN_MS) {
            if (driving()) {
                learn(now);
                return;
            }
            learned++;
            update(1f / learned, 1f / learned, 1f / learned, 1f / learned);
            return;
        }
        compare();
        if (whole()) {
            following = false;
            if (wholeMs < 0) wholeMs = now;
            else if (now - wholeMs >= NEW_SCENE_MS) learn(now);
            return;
        }
        wholeMs = -1;
        largest();
        follow(now);
        update(part(dt, BACKGROUND_S), part(dt, NOISE_S), part(dt, CHANGED_S), part(dt, CHANGED_NOISE_S));
    }

    private static float part(float dt, float seconds) {
        return 1 - (float) Math.exp(-dt / seconds);
    }

    private void learn(long now) {
        System.arraycopy(cells, 0, ground, 0, N);
        Arrays.fill(noise, 0);
        Arrays.fill(changed, false);
        learnMs = now;
        learned = 1;
        wholeMs = -1;
        following = false;
    }

    private void pool(byte[] grey) {
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int sum = 0;
                for (int j = 0; j < 4; j++) {
                    int at = (y * 4 + j) * Sight.GREY_W + x * 4;
                    sum += (grey[at] & 0xFF) + (grey[at + 1] & 0xFF) + (grey[at + 2] & 0xFF) + (grey[at + 3] & 0xFF);
                }
                cells[y * W + x] = sum / 16f;
            }
        }
    }

    /** Where the background is now: cell (x, y) of the background is seen at (x + shiftX, y + shiftY). */
    private void shake() {
        float mean = 0;
        for (int i = 0; i < N; i++) mean += cells[i] - ground[i];
        mean /= N;
        float still = shifted(0, 0, mean, Float.MAX_VALUE);
        float best = 0.85f * still;
        shiftX = shiftY = 0;
        for (int dy = -SHAKE; dy <= SHAKE; dy++) {
            for (int dx = -SHAKE; dx <= SHAKE; dx++) {
                float sum = shifted(dx, dy, mean, best);
                if (sum >= best) continue;
                best = sum;
                shiftX = dx;
                shiftY = dy;
            }
        }
    }

    private float shifted(int dx, int dy, float mean, float stop) {
        float sum = 0;
        for (int y = SHAKE; y < H - SHAKE; y += 2) {
            for (int x = SHAKE; x < W - SHAKE; x += 2) {
                // Limited, so that one moving thing does not decide.
                sum += Math.min(30, Math.abs(cells[(y + dy) * W + x + dx] - mean - ground[y * W + x]));
            }
            if (sum >= stop) return sum;
        }
        return sum;
    }

    /** The cell of the picture that shows background cell i, or -1 outside. */
    private int seen(int x, int y) {
        int sx = x + shiftX;
        int sy = y + shiftY;
        return sx < 0 || sy < 0 || sx >= W || sy >= H ? -1 : sy * W + sx;
    }

    /** cells = gain * background + offset, from the cells that fit together. */
    private void light() {
        gain = 1;
        offset = 0;
        float limit = Float.MAX_VALUE;
        for (int round = 0; round < 4; round++) {
            double n = 0, a = 0, b = 0, aa = 0, ab = 0, off = 0;
            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    int at = seen(x, y);
                    if (at < 0) continue;
                    float g = ground[y * W + x];
                    float c = cells[at];
                    float miss = Math.abs(gain * g + offset - c);
                    if (miss > limit) continue;
                    n++;
                    a += g;
                    b += c;
                    aa += g * g;
                    ab += g * c;
                    off += miss;
                }
            }
            if (n < N / 4f) break;
            double spread = aa / n - a / n * (a / n);
            gain = spread < 4 ? 1 : (float) Math.max(0.3, Math.min(3, (ab / n - a / n * (b / n)) / spread));
            offset = (float) (b / n - gain * a / n);
            limit = Math.max(4, 2 * (float) (off / n));
        }
        for (int i = 0; i < N; i++) expected[i] = gain * ground[i] + offset;
    }

    private void compare() {
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                int at = seen(x, y);
                change[i] = at < 0 ? 0 : outside(x, y, cells[at]);
                raw[i] = Math.abs(change[i]) > Math.max(Thresholds.MOVE_MIN_CHANGE,
                        Thresholds.MOVE_NOISE_FACTOR * noise[i] * gain);
            }
        }
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int near = 0;
                if (raw[y * W + x]) {
                    for (int j = Math.max(0, y - 1); j <= Math.min(H - 1, y + 1); j++) {
                        for (int k = Math.max(0, x - 1); k <= Math.min(W - 1, x + 1); k++) {
                            if (raw[j * W + k]) near++;
                        }
                    }
                }
                // Itself and three neighbours: thin streaks of rain and single points go away.
                changed[y * W + x] = near >= 4;
            }
        }
    }

    /** How far the value is outside of what the neighbouring cells show; small shakes stay inside. */
    private float outside(int x, int y, float value) {
        float low = Float.MAX_VALUE;
        float high = -Float.MAX_VALUE;
        for (int j = Math.max(0, y - 1); j <= Math.min(H - 1, y + 1); j++) {
            for (int k = Math.max(0, x - 1); k <= Math.min(W - 1, x + 1); k++) {
                float e = expected[j * W + k];
                if (e < low) low = e;
                if (e > high) high = e;
            }
        }
        return value > high ? value - high : value < low ? value - low : 0;
    }

    /** Large changes nearly everywhere between two pictures while learning. A background like this would be useless. */
    private boolean driving() {
        int parts = 0;
        for (int py = 0; py < 3; py++) {
            for (int px = 0; px < 3; px++) {
                int n = 0;
                for (int y = py * H / 3; y < (py + 1) * H / 3; y++) {
                    for (int x = px * W / 3; x < (px + 1) * W / 3; x++) {
                        int at = seen(x, y);
                        if (at >= 0 && Math.abs(outside(x, y, cells[at])) > LEARN_CHANGE) n++;
                    }
                }
                if (n * 9 > 0.05f * N) parts++;
            }
        }
        return parts >= 5;
    }

    /**
     * Too many cells, or a band over the whole width: the own car moves, the camera was turned, or the light changed in
     * a way that cannot be taken out.
     */
    private boolean whole() {
        if (Math.abs(shiftX) == SHAKE || Math.abs(shiftY) == SHAKE) return true;
        int all = 0;
        int parts = 0;
        boolean band = false;
        for (int py = 0; py < 3; py++) {
            int wide = 0;
            for (int px = 0; px < 3; px++) {
                int n = 0;
                int size = 0;
                for (int y = py * H / 3; y < (py + 1) * H / 3; y++) {
                    for (int x = px * W / 3; x < (px + 1) * W / 3; x++) {
                        if (changed[y * W + x]) n++;
                        size++;
                    }
                }
                all += n;
                if (n >= 0.12f * size) parts++;
                if (n >= 0.18f * size) wide++;
            }
            band |= wide == 3;
        }
        return all > Thresholds.MOVE_MAX_AREA * N || parts >= 7 || band;
    }

    private void largest() {
        Arrays.fill(group, 0);
        found = 0;
        int groups = 0;
        for (int i = 0; i < N; i++) {
            if (!changed[i] || group[i] != 0) continue;
            int count = fill(i, ++groups);
            if (count < Thresholds.MOVE_MIN_AREA * N || count <= found || onlyLight(groups, count)) continue;
            found = count;
            describe(count);
        }
    }

    private int fill(int start, int name) {
        int count = 0;
        int next = 0;
        queue[count++] = start;
        group[start] = name;
        while (next < count) {
            int at = queue[next++];
            int x = at % W;
            int y = at / W;
            for (int j = Math.max(0, y - 1); j <= Math.min(H - 1, y + 1); j++) {
                for (int k = Math.max(0, x - 1); k <= Math.min(W - 1, x + 1); k++) {
                    int o = j * W + k;
                    if (!changed[o] || group[o] != 0) continue;
                    group[o] = name;
                    queue[count++] = o;
                }
            }
        }
        return count;
    }

    /** The area is in queue. The same pattern in another light, or a spot with soft borders. */
    private boolean onlyLight(int name, int count) {
        double a = 0, b = 0, aa = 0, bb = 0, ab = 0, inside = 0, step = 0;
        int borders = 0;
        for (int q = 0; q < count; q++) {
            int i = queue[q];
            int x = i % W;
            int y = i / W;
            float e = expected[i];
            float c = cells[seen(x, y)];
            a += e;
            b += c;
            aa += e * e;
            bb += c * c;
            ab += e * c;
            inside += Math.abs(change[i]);
            if (x < 1 || y < 1 || x >= W - 1 || y >= H - 1) continue;
            if (group[i - 1] == name && group[i + 1] == name && group[i - W] == name && group[i + W] == name) continue;
            float most = 0;
            for (int d : NEXT) {
                most = Math.max(most, Math.abs(change[i] - change[i + d]));
            }
            step += most;
            borders++;
        }
        double va = aa / count - a / count * (a / count);
        double vb = bb / count - b / count * (b / count);
        double both = ab / count - a / count * (b / count);
        if (va >= 36 && vb > 0 && both / Math.sqrt(va * vb) >= Thresholds.MOVE_LIGHT_LIKENESS) return true;
        return borders > 0 && step / borders < Thresholds.MOVE_MIN_EDGE * inside / count;
    }

    private void describe(int count) {
        float x = 0, y = 0;
        int l = W, r = 0, t = H, b = 0;
        for (int q = 0; q < count; q++) {
            int cx = queue[q] % W;
            int cy = queue[q] / W;
            x += cx;
            y += cy;
            l = Math.min(l, cx);
            r = Math.max(r, cx + 1);
            t = Math.min(t, cy);
            b = Math.max(b, cy + 1);
        }
        foundX = x / count;
        foundY = y / count;
        foundLeft = (float) l / W;
        foundRight = (float) r / W;
        foundTop = (float) t / H;
        foundBottom = (float) b / H;
    }

    private void follow(long now) {
        if (found == 0) {
            if (following && now - seenMs > 600) following = false;
        } else if (!following || Math.abs(foundX - lastSeenX) + Math.abs(foundY - lastSeenY) > 15) {
            following = true;
            number++;
            firstMs = movedMs = now;
            pictures = 0;
            went = false;
            startX = lastX = foundX;
            startY = lastY = foundY;
            startArea = lastArea = found;
        }
        if (!following) return;
        if (found > 0) {
            seenMs = now;
            lastSeenX = foundX;
            lastSeenY = foundY;
            pictures++;
            area = (float) found / N;
            left = foundLeft;
            right = foundRight;
            top = foundTop;
            bottom = foundBottom;
            float way = Math.max(Math.abs(foundX - startX), Math.abs(foundY - startY)) / W;
            went |= way >= Thresholds.MOVE_MIN_WAY
                    || found >= 2 * startArea && area >= 3 * Thresholds.MOVE_MIN_AREA && way >= Thresholds.MOVE_MIN_WAY / 2;
            if (Math.abs(foundX - lastX) + Math.abs(foundY - lastY) >= 1.5f || Math.abs(found / lastArea - 1) > 0.25f) {
                movedMs = now;
                lastX = foundX;
                lastY = foundY;
                lastArea = found;
            }
        }
        moving = went && pictures >= 3 && now - firstMs >= Thresholds.MOVE_HOLD_MS
                && now - movedMs <= Thresholds.MOVE_STILL_MS;
    }

    /** Learns the picture. Changed cells are learned slowly, so a thing that stays becomes background. */
    private void update(float level, float flicker, float changedLevel, float changedFlicker) {
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int at = seen(x, y);
                if (at < 0) continue;
                int i = y * W + x;
                float miss = cells[at] - expected[i];
                noise[i] += (Math.abs(miss) / gain - noise[i]) * (changed[i] ? changedFlicker : flicker);
                ground[i] += miss / gain * (changed[i] ? changedLevel : level);
            }
        }
    }
}
