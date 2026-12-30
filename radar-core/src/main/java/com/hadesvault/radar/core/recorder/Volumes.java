/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import android.content.Context;
import android.content.pm.PackageManager;
import android.Manifest;
import android.os.Build;
import android.os.Environment;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The USB sticks and memory cards that are in, and the storage of the player itself. Players name sticks in many ways, so it
 * looks at two places for them. Any thread.
 */
final class Volumes implements RecorderLoop.Sticks {
    private static final String STORAGE = "/storage";

    private final Context context;

    Volumes(Context context) {
        this.context = context;
    }

    @Override
    public boolean allowed() {
        // From Android 13 on there is no such permission any more, and videos of other apps stay closed.
        return Build.VERSION.SDK_INT >= 33 || context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public List<File> roots() {
        Map<String, File> out = new LinkedHashMap<>();
        File[] all = new File(STORAGE).listFiles();
        if (all != null) for (File f : all) add(out, f);
        try (BufferedReader in = new BufferedReader(new FileReader("/proc/mounts"))) {
            String line;
            while ((line = in.readLine()) != null) {
                String[] part = line.split(" ", 3);
                if (part.length > 1 && part[1].startsWith(STORAGE + "/")) add(out, new File(part[1]));
            }
        } catch (IOException e) {
            // The other way is left.
        }
        return new ArrayList<>(out.values());
    }

    @Override
    public File inside() {
        File f = Environment.getExternalStorageDirectory();
        return f != null && Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState()) ? f : null;
    }

    private static void add(Map<String, File> to, File f) {
        String name = f.getName();
        if (!STORAGE.equals(f.getParent()) || name.equals("emulated") || name.equals("self") || name.equals("enc_emulated")
                || to.containsKey(name)) return;
        String state;
        try {
            state = Environment.getExternalStorageState(f);
        } catch (RuntimeException e) {
            state = Environment.MEDIA_UNKNOWN;
        }
        // Not every player tells it for a stick, so unknown is no reason to leave it out.
        boolean there = Environment.MEDIA_MOUNTED.equals(state) || Environment.MEDIA_MOUNTED_READ_ONLY.equals(state)
                || Environment.MEDIA_UNKNOWN.equals(state);
        // The empty folder of a stick that was pulled out can stay behind.
        if (!there || !f.isDirectory()) return;
        String[] inside = f.list();
        if (inside != null && inside.length == 0) return;
        to.put(name, f);
    }
}
