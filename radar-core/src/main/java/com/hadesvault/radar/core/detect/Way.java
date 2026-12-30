/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** One way to run the network on the processor: which kernels, and with how many threads. */
public final class Way {
    /** The kernels that ONNX Runtime uses for everything. */
    static final String PLAIN = "cpu";
    /** Hand-made kernels, among others for 32-bit ARM; faster there as a rule, but not known for this player. */
    static final String XNNPACK = "xnnpack";
    /** Always possible, so everything falls back to it. */
    public static final Way SAFE = new Way(PLAIN, 2);

    public final String kernels;
    public final int threads;

    Way(String kernels, int threads) {
        this.kernels = kernels;
        this.threads = threads;
    }

    /** Used until something better was measured: on the first player it was the fastest one, 200 ms instead of 290 ms with cpu3. */
    static Way first(int cores) {
        return new Way(XNNPACK, Math.max(1, Math.min(2, cores / 2)));
    }

    /** What is worth a try on a player with so many cores: never more threads than half of them. The most likely one comes first. */
    static List<Way> all(int cores) {
        int most = Math.max(1, Math.min(4, cores / 2));
        List<Way> out = new ArrayList<>();
        for (String k : new String[]{XNNPACK, PLAIN}) {
            for (int t = most; t >= Math.min(2, most); t--) {
                out.add(new Way(k, t));
            }
        }
        return out;
    }

    /** The opposite of {@link #toString}. @return null for anything else */
    static Way read(String text) {
        if (text == null) return null;
        for (String k : Arrays.asList(XNNPACK, PLAIN)) {
            if (text.length() != k.length() + 1 || !text.startsWith(k)) continue;
            int t = text.charAt(k.length()) - '0';
            return t >= 1 && t <= 4 ? new Way(k, t) : null;
        }
        return null;
    }

    static List<Way> readAll(String text) {
        if (text == null) return Collections.emptyList();
        List<Way> out = new ArrayList<>();
        for (String s : text.split(",")) {
            Way w = read(s);
            if (w != null) out.add(w);
        }
        return out;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Way && ((Way) o).kernels.equals(kernels) && ((Way) o).threads == threads;
    }

    @Override
    public int hashCode() {
        return kernels.hashCode() + threads;
    }

    @Override
    public String toString() {
        return kernels + threads;
    }
}
