/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.UnaryOperator;

/**
 * The one reader of the system properties in a process. Some makers of players write signals of the car there, and any app may
 * read them. Several parts ask for the same few names; an answer is used again for {@link #KEEP_MS}, so a name is read at most
 * five times a second, however many ask, and never while nobody asks. No process is started for it. Any thread.
 */
public final class PlayerProps {
    static final long KEEP_MS = 200;
    private static final PlayerProps ONE = new PlayerProps(PlayerProps::read, () -> System.nanoTime() / 1_000_000);

    private static final class Answer {
        final String value;
        final long at;

        Answer(String value, long at) {
            this.value = value;
            this.at = at;
        }
    }

    private final UnaryOperator<String> reader;
    private final LongSupplier clock;
    private final ConcurrentHashMap<String, Answer> answers = new ConcurrentHashMap<>();

    PlayerProps(UnaryOperator<String> reader, LongSupplier clock) {
        this.reader = reader;
        this.clock = clock;
    }

    /** @return the trimmed value; "" when there is none or it cannot be read */
    public static String get(String name) {
        return ONE.ask(name);
    }

    String ask(String name) {
        long now = clock.getAsLong();
        Answer a = answers.get(name);
        if (a != null && now - a.at < KEEP_MS) return a.value;
        String v = reader.apply(name);
        String clean = v == null ? "" : v.trim();
        answers.put(name, new Answer(clean, now));
        return clean;
    }

    private static String read(String name) {
        if (Lookup.GET == null) return "";
        try {
            return (String) Lookup.GET.invoke(null, name);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "";
        }
    }

    /** Android offers this class only to itself, but it can be read. Looked up once, on first use. */
    private static final class Lookup {
        static final Method GET = find();

        private static Method find() {
            try {
                return Class.forName("android.os.SystemProperties").getMethod("get", String.class);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                return null;
            }
        }
    }
}
