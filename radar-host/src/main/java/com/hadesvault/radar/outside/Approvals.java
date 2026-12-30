/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;

/** The apps that may show the live panel: package name and SHA-256 of the signing certificate. Any thread. */
final class Approvals {
    static final int MAX = 16;
    private static Approvals one;

    private final Map<String, String> apps = new TreeMap<>();
    private final Consumer<Map<String, String>> store;
    private Consumer<String> removed = app -> { };

    /** @param saved from a file, so everything in it is checked */
    Approvals(Map<String, ?> saved, Consumer<Map<String, String>> store) {
        this.store = store;
        for (Map.Entry<String, ?> e : saved.entrySet()) {
            Object v = e.getValue();
            if (apps.size() < MAX && v instanceof String && validPrint((String) v)) apps.put(e.getKey(), (String) v);
        }
    }

    static synchronized Approvals of(Context c) {
        if (one == null) {
            SharedPreferences p = c.getApplicationContext().getSharedPreferences("panel_apps", Context.MODE_PRIVATE);
            one = new Approvals(p.getAll(), all -> {
                SharedPreferences.Editor e = p.edit().clear();
                for (Map.Entry<String, String> x : all.entrySet()) e.putString(x.getKey(), x.getValue());
                e.apply();
            });
        }
        return one;
    }

    synchronized boolean has(String app, String print) {
        return app != null && print != null && print.equals(apps.get(app));
    }

    /** Replaces an older approval of the same package. @return false when there are too many */
    synchronized boolean add(String app, String print) {
        if (!validPrint(print) || !apps.containsKey(app) && apps.size() >= MAX) return false;
        apps.put(app, print);
        store.accept(new TreeMap<>(apps));
        return true;
    }

    void remove(String app) {
        Consumer<String> tell;
        synchronized (this) {
            if (apps.remove(app) == null) return;
            store.accept(new TreeMap<>(apps));
            tell = removed;
        }
        tell.accept(app);
    }

    synchronized List<String> list() {
        return new ArrayList<>(apps.keySet());
    }

    /** Called after an approval was taken back, on the thread that did it. */
    synchronized void onRemoved(Consumer<String> l) {
        removed = l;
    }

    /**
     * The one approved package behind a caller. A user ID can be shared by several packages; Android does not tell which of
     * them calls, so with more than one approved package the answer is no.
     *
     * @param packages all packages of the calling user ID, null when Android knows none
     * @param printOf  fingerprint of an installed package, or null
     */
    String caller(String[] packages, Function<String, String> printOf) {
        String found = null;
        if (packages == null) return null;
        for (String p : packages) {
            if (p == null || !has(p, printOf.apply(p))) continue;
            if (found != null) return null;
            found = p;
        }
        return found;
    }

    /** One SHA-256 for each certificate, sorted, because an app can have several signers and all of them count. */
    static String print(byte[][] certificates) {
        if (certificates == null || certificates.length == 0 || certificates.length > 8) return null;
        String[] all = new String[certificates.length];
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            for (int i = 0; i < all.length; i++) {
                StringBuilder hex = new StringBuilder(64);
                for (byte b : sha.digest(certificates[i])) {
                    hex.append(Character.forDigit(b >> 4 & 15, 16)).append(Character.forDigit(b & 15, 16));
                }
                all[i] = hex.toString();
            }
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // Every Android has it.
        }
        Arrays.sort(all);
        return String.join(",", all);
    }

    private static boolean validPrint(String s) {
        return s != null && s.matches("[0-9a-f]{64}(,[0-9a-f]{64}){0,7}");
    }
}
