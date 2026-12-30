/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import com.hadesvault.radar.core.source.Place;

import java.io.File;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the names of videos tell, in the many forms that recorders use: 20260128_101840_F.ts, 2026-01-28_10-18-40.mp4,
 * 2026_0128_101840_001A.TS, REC_0012.ts. Nothing here is needed to find a video that grows; it only helps to choose.
 */
final class AnyName {
    static final long UNKNOWN = -1;
    /** Year to second, with at most one sign between two numbers. */
    private static final Pattern TIME = Pattern.compile("(?<!\\d)(20\\d\\d)[-_.]?([01]\\d)[-_.]?([0-3]\\d)[-_. tT]?"
            + "([0-2]\\d)[-_.:hH]?([0-5]\\d)[-_.:mM]?([0-5]\\d)(?!\\d)");
    /** The names of the first player, like N0000024_20260128_101840_3min.ts. */
    private static final Pattern USUAL = Pattern.compile("[A-Za-z]{0,8}\\d*_?\\d{8}_\\d{6}(?:_[A-Za-z0-9]+)*\\.ts",
            Pattern.CASE_INSENSITIVE);
    /** A number behind such a word is a camera and not a counter. */
    private static final Pattern CAMERA = Pattern.compile("(?:^|[^a-z])(?:cam|camera|ch|channel|view|v|c)[-_]?$");

    private AnyName() {
    }

    static boolean usual(String name) {
        return USUAL.matcher(name).matches();
    }

    private static Matcher time(String name) {
        Matcher m = TIME.matcher(name);
        while (m.find()) {
            int month = number(m, 2);
            int day = number(m, 3);
            if (month >= 1 && month <= 12 && day >= 1 && day <= 31 && number(m, 4) <= 23) return m;
        }
        return null;
    }

    private static int number(Matcher m, int group) {
        return Integer.parseInt(m.group(group));
    }

    /** Day and time as 14 digits, or "". */
    static String order(String name) {
        Matcher m = time(name);
        if (m == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 1; i <= 6; i++) b.append(m.group(i));
        return b.toString();
    }

    /** When the video began, on the clock of the player in ms, or UNKNOWN. */
    static long startMs(String name) {
        Matcher m = time(name);
        if (m == null) return UNKNOWN;
        Calendar c = new GregorianCalendar(number(m, 1), number(m, 2) - 1, number(m, 3), number(m, 4), number(m, 5),
                number(m, 6));
        return c.getTimeInMillis();
    }

    /** Which one is newer as far as the names tell: by day and time when both have them, else by the numbers in them. */
    static int compare(String a, String b) {
        String x = order(a);
        String y = order(b);
        if (!x.isEmpty() && !y.isEmpty()) return x.compareTo(y);
        return natural(a, b);
    }

    /** As text, but numbers count by their value: 9 comes before 10. */
    static int natural(String a, String b) {
        int i = 0;
        int k = 0;
        while (i < a.length() && k < b.length()) {
            char p = a.charAt(i);
            char q = b.charAt(k);
            if (!digit(p) || !digit(q)) {
                if (p != q) return p - q;
                i++;
                k++;
                continue;
            }
            int m = i;
            int n = k;
            while (m < a.length() && digit(a.charAt(m))) m++;
            while (n < b.length() && digit(b.charAt(n))) n++;
            while (i < m - 1 && a.charAt(i) == '0') i++;
            while (k < n - 1 && b.charAt(k) == '0') k++;
            if (m - i != n - k) return m - i - (n - k);
            for (; i < m; i++, k++) if (a.charAt(i) != b.charAt(k)) return a.charAt(i) - b.charAt(k);
        }
        return a.length() - i - (b.length() - k);
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }

    /**
     * The same text for all videos that one camera writes one after the other, and another text for the next camera: the last two
     * folders and the name without its time and counters. The name of the stick is left out, so another one is as good.
     */
    static String series(File f) {
        StringBuilder b = new StringBuilder();
        File folder = f.getParentFile();
        if (folder != null) {
            File above = folder.getParentFile();
            if (above != null) b.append(folder(above)).append('/');
            b.append(folder(folder)).append('/');
        }
        return b.append(shape(f.getName())).toString();
    }

    private static String folder(File f) {
        return top(f) ? "" : shape(f.getName());
    }

    /** The top folder of a stick, a card or the storage inside, or above it. Its name changes with each stick. */
    private static boolean top(File f) {
        File above = f.getParentFile();
        if (above == null) return true;
        switch (above.getPath().replace(File.separatorChar, '/')) {
            case "/":
            case "/storage":
            case "/storage/emulated":
            case "/mnt":
            case "/mnt/media_rw":
            case "/mnt/usb_storage":
                return true;
            default:
                return false;
        }
    }

    /**
     * The side of the car that a series names, or null when it names none or more than one. Only a proposal: a single "r" can
     * mean rear or right, so it says nothing.
     */
    static Place place(String series) {
        Place found = null;
        for (String word : series.split("[^a-z]+")) {
            Place p = side(word);
            if (p == null) continue;
            if (found != null && found != p) return null;
            found = p;
        }
        return found;
    }

    private static Place side(String word) {
        switch (word) {
            case "front":
            case "f":
                return Place.FRONT;
            case "rear":
            case "back":
            case "b":
                return Place.REAR;
            case "left":
            case "l":
                return Place.LEFT;
            case "right":
                return Place.RIGHT;
            default:
                return null;
        }
    }

    private static String shape(String name) {
        Matcher m = time(name);
        boolean dated = m != null;
        String s = dated ? name.substring(0, m.start()) + "@" + name.substring(m.end()) : name;
        s = s.toLowerCase(Locale.ROOT);
        String ending = VideoKind.ending(s);
        if (ending != null) s = s.substring(0, s.lastIndexOf("." + ending));
        StringBuilder b = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            if (!digit(s.charAt(i))) {
                b.append(s.charAt(i++));
                continue;
            }
            int from = i;
            while (i < s.length() && digit(s.charAt(i))) i++;
            // 2026..._1 and 2026..._2 are two cameras; without a time in the name it is a counter.
            boolean last = dated && i == s.length() && i - from == 1 && s.indexOf('@') < from;
            boolean camera = i - from <= 2 && CAMERA.matcher(s.substring(0, from)).find();
            if (last || camera) b.append(s, from, i);
            else b.append('#');
        }
        return b.toString();
    }
}
