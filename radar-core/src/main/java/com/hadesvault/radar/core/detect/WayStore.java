/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * What was measured about the ways on this player, kept from start to start. It belongs to one version of the app and one
 * model; after a change of either everything is measured again. A damaged or missing file only costs a new measurement.
 */
public final class WayStore {
    private static final long MAX_FILE = 4096;

    private final File file;
    private final String key;
    private Way best;
    private int bestMs;
    private final List<Way> bad = new ArrayList<>();
    /** Were working once when the app was ended. That can also be the end of the power, so only the second time counts. */
    private final List<Way> suspects = new ArrayList<>();

    /** Reads the disk. @param key version of the app and checksum of the model */
    public WayStore(File file, String key) {
        this.file = file;
        this.key = key;
        if (!file.isFile() || file.length() > MAX_FILE) return;
        Properties p = new Properties();
        try (InputStream in = new FileInputStream(file)) {
            p.load(in);
        } catch (IOException | IllegalArgumentException e) {
            return;
        }
        if (!key.equals(p.getProperty("key"))) return;
        bad.addAll(Way.readAll(p.getProperty("bad")));
        suspects.addAll(Way.readAll(p.getProperty("suspects")));
        best = Way.read(p.getProperty("best"));
        try {
            bestMs = Integer.parseInt(p.getProperty("ms", "0"));
        } catch (NumberFormatException e) {
            best = null;
        }
        if (bad.contains(best)) best = null;
    }

    /** Null: not measured yet. */
    synchronized Way best() {
        return best;
    }

    /** Usual time of the best one when it was measured, 0 when not known. */
    synchronized int bestMs() {
        return bestMs;
    }

    synchronized boolean isBad(Way w) {
        return bad.contains(w);
    }

    synchronized void best(Way w, int ms) {
        best = w;
        bestMs = ms;
        write();
    }

    /** This way failed or ended the app; it is never tried again with this version. The safe one cannot be bad. */
    synchronized void bad(Way w) {
        if (w.equals(Way.SAFE) || bad.contains(w)) return;
        bad.add(w);
        if (w.equals(best)) best = null;
        write();
    }

    /** It has worked for a while. */
    synchronized void good(Way w) {
        if (suspects.remove(w)) write();
    }

    /**
     * Before the detector is opened. When the app was ended while a way was working, and that for the second time, the way
     * is not used again, and the detection goes on with the safe one. The first time is no proof: the power goes off with
     * the engine, and Android ends an app whose USB stick is pulled out.
     *
     * @return true when the safe way itself was cut off twice: then the detection must stay off until the user tries again
     */
    public synchronized boolean detectionEndedTheApp(ModelGuard guard) {
        if (!guard.wasCutOff()) return false;
        Way in = Way.read(guard.cutOffIn());
        if (in == null) in = Way.SAFE;
        if (suspects.contains(in)) {
            if (in.equals(Way.SAFE)) return true; // The mark stays, so also at the next start.
            suspects.remove(in);
            bad(in);
        } else {
            suspects.add(in);
            write();
        }
        // When the file cannot be removed, the next start would blame another way.
        return !guard.end();
    }

    private static String text(List<Way> ways) {
        StringBuilder b = new StringBuilder();
        for (Way w : ways) b.append(b.length() == 0 ? "" : ",").append(w);
        return b.toString();
    }

    private void write() {
        Properties p = new Properties();
        p.setProperty("key", key);
        if (best != null) p.setProperty("best", best.toString());
        p.setProperty("ms", String.valueOf(bestMs));
        p.setProperty("bad", text(bad));
        p.setProperty("suspects", text(suspects));
        File next = new File(file.getPath() + ".new");
        try {
            try (OutputStream out = new FileOutputStream(next)) {
                p.store(out, null);
            }
            Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            next.delete(); // It is measured again at the next start.
        }
    }
}
