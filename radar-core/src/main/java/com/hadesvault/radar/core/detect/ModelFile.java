/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * The slot for the detection model in the assets: detector/model.properties names the other files and their SHA-256.
 * The format is described in models/README.md. Says whether detection is possible at all. Slow calls: background only.
 */
public final class ModelFile {
    public static final String DIR = "detector/";
    public static final String INDEX = "model.properties";
    public static final long MAX_FILE = 64L * 1024 * 1024;
    static final int MAX_TEXT = 64 * 1024;
    private static final int MAX_FILES = 4;

    public enum Status { READY, NO_RUNTIME, NO_MODEL, BAD_MODEL }

    /** Opens one asset. */
    public interface Assets {
        InputStream open(String path) throws IOException;
    }

    public final Status status;
    /** Not null when READY. */
    public final LabelMap labels;
    /** Paths of the model files in the order of the index. */
    public final List<String> files;
    /** See {@link Detector#keepsShape()}. */
    public final boolean keepsShape;
    /** Checksum of the first file: another one is another model. */
    public final String mark;

    private ModelFile(Status status, LabelMap labels, List<String> files, boolean keepsShape, String mark) {
        this.status = status;
        this.labels = labels;
        this.files = Collections.unmodifiableList(files);
        this.keepsShape = keepsShape;
        this.mark = mark;
    }

    /** Checks every byte of all files. @param runtime name of the runtime in this build, or null without one */
    public static ModelFile inspect(Assets assets, String runtime) {
        if (runtime == null) return bad(Status.NO_RUNTIME);
        Properties p = new Properties();
        try (InputStream in = assets.open(DIR + INDEX)) {
            byte[] text = small(in);
            if (text == null) return bad(Status.BAD_MODEL);
            p.load(new StringReader(new String(text, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            return bad(Status.NO_MODEL);
        } catch (IllegalArgumentException e) {
            return bad(Status.BAD_MODEL);
        }
        if (!"1".equals(p.getProperty("format")) || !runtime.equals(p.getProperty("runtime"))) {
            return bad(Status.BAD_MODEL);
        }
        String fit = p.getProperty("fit");
        if (!"letterbox".equals(fit) && !"stretch".equals(fit)) return bad(Status.BAD_MODEL);
        List<String> files = new ArrayList<>();
        try {
            LabelMap labels = labels(assets, p);
            for (int i = 1; i <= MAX_FILES && p.getProperty("file." + i) != null; i++) {
                String path = path(p.getProperty("file." + i));
                if (path == null) return bad(Status.BAD_MODEL);
                try (InputStream in = assets.open(path)) {
                    if (!matches(in, p.getProperty("sha256." + i))) return bad(Status.BAD_MODEL);
                }
                files.add(path);
            }
            if (labels == null || files.isEmpty()) return bad(Status.BAD_MODEL);
            return new ModelFile(Status.READY, labels, files, "letterbox".equals(fit), p.getProperty("sha256.1"));
        } catch (IOException e) {
            return bad(Status.BAD_MODEL);
        }
    }

    private static LabelMap labels(Assets assets, Properties p) throws IOException {
        String path = path(p.getProperty("labels"));
        if (path == null) return null;
        try (InputStream in = assets.open(path)) {
            byte[] text = small(in);
            if (text == null || !hex(digest().digest(text)).equals(p.getProperty("labels.sha256"))) return null;
            return LabelMap.parse(new String(text, StandardCharsets.UTF_8));
        }
    }

    private static ModelFile bad(Status s) {
        return new ModelFile(s, null, Collections.<String>emptyList(), false, "");
    }

    /** A plain file name only, so that the index cannot point to another place. */
    private static String path(String name) {
        return name != null && name.matches("[a-z0-9_-]{1,40}(\\.[a-z0-9]{1,10})?") ? DIR + name : null;
    }

    private static byte[] small(InputStream in) throws IOException {
        byte[] buffer = new byte[MAX_TEXT + 1];
        int n = 0;
        int r;
        while (n < buffer.length && (r = in.read(buffer, n, buffer.length - n)) > 0) n += r;
        return n > MAX_TEXT ? null : Arrays.copyOf(buffer, n);
    }

    private static boolean matches(InputStream in, String sha256) throws IOException {
        MessageDigest d = digest();
        byte[] buffer = new byte[32 * 1024];
        long size = 0;
        int r;
        while ((r = in.read(buffer)) > 0) {
            size += r;
            if (size > MAX_FILE) return false;
            d.update(buffer, 0, r);
        }
        return size > 0 && hex(d.digest()).equals(sha256);
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // Every Android has it.
        }
    }

    static String hex(byte[] bytes) {
        StringBuilder b = new StringBuilder(bytes.length * 2);
        for (byte x : bytes) b.append(String.format(Locale.ROOT, "%02x", x));
        return b.toString();
    }
}
