/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Private file with the latest faults. Exception messages are left out, because they can hold private data. */
public final class FaultFile {
    public static final int MAX_CHARS = 32 * 1024;
    private static final int MAX_FRAMES = 30;
    private static final int MAX_CAUSES = 4;
    /** Entries in one run, so that a repeating fault does not wear out the storage. */
    private static final int MAX_ENTRIES = 30;
    private static final String MARK = "# ";

    private final File file;
    private int entries;

    public FaultFile(File file) {
        this.file = file;
    }

    /** Writes to the disk. @param t null when the title says all */
    public synchronized void add(String title, Throwable t, boolean crash) {
        if (!crash && entries++ >= MAX_ENTRIES) return;
        String all = shorten(text() + MARK + title + '\n' + describe(t));
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(all.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            // Without storage there is no place to report this either.
        }
    }

    public synchronized String text() {
        if (!file.exists()) return "";
        try (InputStream in = new FileInputStream(file)) {
            return new String(readAll(in, MAX_CHARS * 3), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static byte[] readAll(InputStream in, int max) throws IOException {
        byte[] buffer = new byte[max];
        int n = 0;
        int r;
        while (n < max && (r = in.read(buffer, n, max - n)) > 0) n += r;
        return Arrays.copyOf(buffer, n);
    }

    /** Drops the oldest entries. */
    public static String shorten(String all) {
        if (all.length() <= MAX_CHARS) return all;
        int from = all.length() - MAX_CHARS;
        int entry = all.indexOf('\n' + MARK, from);
        return all.substring(entry < 0 ? from : entry + 1);
    }

    public static String describe(Throwable t) {
        StringBuilder b = new StringBuilder();
        Throwable c = t;
        for (int depth = 0; c != null && depth < MAX_CAUSES; depth++, c = c.getCause()) {
            b.append(depth == 0 ? "" : "because of ").append(c.getClass().getName()).append('\n');
            StackTraceElement[] frames = c.getStackTrace();
            for (int i = 0; i < frames.length && i < MAX_FRAMES; i++) b.append("    ").append(frames[i]).append('\n');
        }
        return b.toString();
    }
}
