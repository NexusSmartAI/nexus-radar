package com.hadesvault.radar.core.detect;

/** Cleans the raw answers: only known classes, sure enough, sane boxes, and one box for each object. */
public final class PostProcess {
    public static final int MAX = 32;
    /** Two boxes of one group that share this much are the same object. */
    public static final float SAME = 0.55f;
    private static final float MIN_SIDE = 0.01f;

    /** The result of the last call, best score first. */
    public final Detection[] found = new Detection[MAX];
    public final Kind[] kinds = new Kind[MAX];
    public int count;

    /** Sorts references into {@link #found}; the raw objects stay owned by the caller. */
    public void run(Detection[] raw, int rawCount, LabelMap labels, float minScore) {
        count = 0;
        int n = Math.max(0, Math.min(rawCount, raw.length));
        for (int i = 0; i < n; i++) {
            Detection d = raw[i];
            Kind kind = labels.kind(d.label);
            // Written so that NaN fails.
            if (kind == null || !(d.score >= minScore && d.score <= 1.001f)) continue;
            if (!clean(d)) continue;
            insert(d, kind);
        }
        removeDoubles();
    }

    private static boolean clean(Detection d) {
        if (Float.isNaN(d.left + d.top + d.right + d.bottom)) return false;
        d.left = clamp(d.left);
        d.top = clamp(d.top);
        d.right = clamp(d.right);
        d.bottom = clamp(d.bottom);
        return d.right - d.left >= MIN_SIDE && d.bottom - d.top >= MIN_SIDE;
    }

    private void insert(Detection d, Kind kind) {
        int at = count;
        while (at > 0 && found[at - 1].score < d.score) at--;
        if (at >= MAX) return;
        int last = Math.min(count, MAX - 1);
        for (int i = last; i > at; i--) {
            found[i] = found[i - 1];
            kinds[i] = kinds[i - 1];
        }
        found[at] = d;
        kinds[at] = kind;
        count = last + 1;
    }

    private void removeDoubles() {
        int kept = 0;
        for (int i = 0; i < count; i++) {
            Detection d = found[i];
            boolean same = false;
            for (int k = 0; k < kept && !same; k++) {
                Detection o = found[k];
                same = kinds[k].group == kinds[i].group && overlap(d.left, d.top, d.right, d.bottom,
                        o.left, o.top, o.right, o.bottom) > SAME;
            }
            if (!same) {
                found[kept] = d;
                kinds[kept] = kinds[i];
                kept++;
            }
        }
        count = kept;
    }

    /** Shared area divided by the area of both together. */
    public static float overlap(float l1, float t1, float r1, float b1, float l2, float t2, float r2, float b2) {
        float w = Math.min(r1, r2) - Math.max(l1, l2);
        float h = Math.min(b1, b2) - Math.max(t1, t2);
        if (w <= 0 || h <= 0) return 0;
        float shared = w * h;
        return shared / ((r1 - l1) * (b1 - t1) + (r2 - l2) * (b2 - t2) - shared);
    }

    /**
     * For a runtime class: copies the usual four outputs of a TFLite detection model with built-in post-processing.
     *
     * @param boxes four values for each box: top, left, bottom, right
     * @return how many entries of out are valid
     */
    public static int copy(float[] boxes, float[] classes, float[] scores, float claimed, Detection[] out) {
        int n = Math.min(Math.min(boxes.length / 4, classes.length), Math.min(scores.length, out.length));
        n = Math.min(n, (int) claimed); // NaN becomes 0
        if (n < 0) n = 0;
        for (int i = 0; i < n; i++) {
            out[i].set(Math.round(classes[i]), scores[i], boxes[i * 4 + 1], boxes[i * 4], boxes[i * 4 + 3],
                    boxes[i * 4 + 2]);
        }
        return n;
    }

    public static float clamp(float v) {
        return v < 0 ? 0 : Math.min(v, 1);
    }
}
