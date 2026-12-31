/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.source.Place;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.FileInputStream;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Locale;

/**
 * For radar_train measure: what the app makes of the raw answers of a model for single strips, with its own classes. Written again
 * here are only the order of the steps and the three limits, from Engine.answer. The boxes stay in the strip.
 *
 * <p>Measure labels.txt answers out. The file of answers, again and again, all numbers little-endian: the view (0 front, 1 rear,
 * 2 left, 3 right), the number of true boxes, four floats for each of them, then all lines of the model as floats.
 * Out, one line for each strip: "T" and for each true box 1 when an Object at this place would be shown, else 0; then for each thing
 * "|", kind, score, the score that a new thing of its kind needs, four sides.
 */
public final class Measure {
    private static final Place[] PLACES = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};
    /** Engine: the normal setting 0.5 less STRAIGHT_BONUS; KNOWN_BONUS; LEAST_SCORE. */
    private static final float START = 0.4f, KNOWN = 0.15f, LEAST = 0.25f;

    private Measure() {
    }

    public static void main(String[] a) throws Exception {
        LabelMap labels = LabelMap.parse(new String(Files.readAllBytes(Paths.get(a[0])), "UTF-8"));
        if (labels == null) throw new IllegalArgumentException("labels.txt cannot be used");
        YoloxOutput output = new YoloxOutput(WideView.W, WideView.H, labels);
        WideView[] views = new WideView[PLACES.length];
        for (int i = 0; i < views.length; i++) views[i] = WideView.of(PLACES[i]);
        PostProcess post = new PostProcess();
        Detection[] raw = Detection.array(PostProcess.MAX_RAW);
        int lineLength = 5 + labels.size();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(a[1]), 1 << 20));
             PrintStream out = new PrintStream(a[2], "UTF-8")) {
            while (true) {
                int view;
                try {
                    view = Integer.reverseBytes(in.readInt());
                } catch (EOFException e) {
                    return;
                }
                WideView w = views[view];
                StringBuilder b = new StringBuilder("T");
                FloatBuffer truth = floats(in, 4 * Integer.reverseBytes(in.readInt()));
                for (Detection d = new Detection(); truth.hasRemaining(); ) {
                    d.set(0, 1, truth.get(), truth.get(), truth.get(), truth.get());
                    b.append(' ').append(w.inTheWay(d) && d.right - d.left <= InTheWay.WIDEST ? 1 : 0);
                }
                int n = output.read(floats(in, output.lines * lineLength), WideView.W, WideView.H, raw);
                post.run(raw, n, labels, Math.max(LEAST, START - KNOWN), w, (float) WideView.W / WideView.H);
                if (post.has(Kind.OBJECT)) InTheWay.keep(post, w, null);
                for (int i = 0; i < post.count; i++) {
                    Detection d = post.found[i];
                    if (w.ownCar(d, post.kinds[i])) continue;
                    b.append(String.format(Locale.ROOT, " | %s %.4f %.4f %.5f %.5f %.5f %.5f", post.kinds[i].name(), d.score, START + d.doubt,
                            d.left, d.top, d.right, d.bottom));
                }
                out.println(b);
            }
        }
    }

    private static FloatBuffer floats(DataInputStream in, int count) throws Exception {
        byte[] b = new byte[count * 4];
        in.readFully(b);
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
    }
}
