/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/** A file of lines in the folder radar of the private storage, such as stats.jsonl; never more than 1 MB. One thread. */
final class StatsFile {
    static final int MAX_BYTES = 1024 * 1024;

    private final File file;
    private final int max;
    /** Lines are only taken while this file exists; null: always. */
    private final File allowed;

    StatsFile(File folder, int max) {
        this(folder, "stats.jsonl", max, null);
    }

    /** @param allowed a file that another process makes and deletes, or null */
    StatsFile(File folder, String name, int max, String allowed) {
        file = new File(folder, name);
        this.allowed = allowed == null ? null : new File(folder, allowed);
        this.max = max;
    }

    void add(String line) throws IOException {
        if (allowed != null && !allowed.exists()) return;
        byte[] bytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
        File folder = file.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("folder");
        if (file.length() + bytes.length > max) halve();
        try (FileOutputStream out = new FileOutputStream(file, true)) {
            out.write(bytes);
        }
    }

    /** The older half goes, up to the end of a line. */
    private void halve() throws IOException {
        byte[] rest;
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long from = Math.max(0, in.length() - max / 2);
            in.seek(from);
            rest = new byte[(int) (in.length() - from)];
            in.readFully(rest);
        }
        int begin = 0;
        while (begin < rest.length && rest[begin] != '\n') begin++;
        begin = Math.min(rest.length, begin + 1);
        File fresh = new File(file.getPath() + ".new");
        try (FileOutputStream out = new FileOutputStream(fresh)) {
            out.write(rest, begin, rest.length - begin);
        }
        if (!fresh.renameTo(file) && !(file.delete() && fresh.renameTo(file))) throw new IOException("rename");
    }
}
