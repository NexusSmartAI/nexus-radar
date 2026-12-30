/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.layout.LayoutChoice;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the owner has said about the videos of a recorder so far, and what is still to be asked. A recorder can write one video
 * with several views, or one for each camera. No side counts before the owner has said it, and each side is there only once.
 * Free of Android. Main thread.
 */
final class RecorderSteps {
    /** So long after the first picture other videos would have been seen growing too. */
    static final long ALL_SEEN_MS = 8000;

    /** All videos that were seen growing, in the order in which they were found. */
    private final List<String> videos = new ArrayList<>();
    private final Map<String, LayoutChoice> done = new LinkedHashMap<>();
    private final Set<String> leftOut = new HashSet<>();
    /** Views about which the owner has said something, also that he does not use them. */
    private final Set<LayoutChoice.View> said = new HashSet<>();
    private String video = "";
    /** Null while the owner has not said how the picture is divided. */
    private LayoutChoice choice;
    private LayoutChoice.View marked;
    private long firstMs = -1;
    private boolean allSeen;
    private boolean alike;

    /** A picture came from this video, or it is the one to be asked about next. */
    void video(String series, long now) {
        if (series.isEmpty()) return;
        if (firstMs < 0) firstMs = now;
        allSeen |= now - firstMs >= ALL_SEEN_MS;
        if (!videos.contains(series)) videos.add(series);
        if (series.equals(video)) return;
        // What was not finished belongs to a picture that the owner does not see any more.
        video = series;
        divided(done.remove(series));
        if (choice != null) said.addAll(choice.views);
    }

    /** The owner has chosen another folder, so all of it begins again. */
    void clear() {
        videos.clear();
        done.clear();
        leftOut.clear();
        video = "";
        divided(null);
        allSeen = alike = false;
        pause();
    }

    /** Nobody looks for a while, so other videos would not be seen either. */
    void pause() {
        firstMs = -1;
    }

    /** All videos that grow now. */
    void videos(List<String> growing) {
        for (String s : growing) if (!videos.contains(s)) videos.add(s);
    }

    /** Names that do not tell the cameras apart stay a problem, also when one of them has a pause. */
    void alike(boolean now) {
        alike |= now;
    }

    boolean isAlike() {
        return alike;
    }

    String video() {
        return video;
    }

    /** With one video there is nothing to count. */
    int count() {
        return videos.size() - leftOut.size();
    }

    /** Which one it is now, from 1. */
    int number() {
        int n = 1;
        for (String s : videos) {
            if (s.equals(video)) break;
            if (!leftOut.contains(s)) n++;
        }
        return n;
    }

    /** @param c null: ask again */
    void divided(LayoutChoice c) {
        choice = c;
        said.clear();
        marked = c == null ? null : c.views.get(0);
    }

    LayoutChoice choice() {
        return choice;
    }

    LayoutChoice.View marked() {
        return marked;
    }

    void mark(LayoutChoice.View v) {
        marked = v;
    }

    boolean said(LayoutChoice.View v) {
        return said.contains(v);
    }

    /** The marked view shows this side, or null: it is not used. Then the next question comes. */
    void say(Place p) {
        LayoutChoice.View other = null;
        if (p != null) for (LayoutChoice.View v : choice.views) if (v != marked && v.place() == p) other = v;
        choice.place(marked, p);
        said.add(marked);
        // It has got the side that this view had before. When there was none, nobody knows what it shows.
        if (other != null && other.place() == null) said.remove(other);
        if (p != null) elsewhere(p);
        for (LayoutChoice.View v : choice.views) {
            if (said.contains(v)) continue;
            marked = v;
            return;
        }
    }

    /** Another video had this side; it is asked about again. */
    private void elsewhere(Place p) {
        String again = null;
        for (Map.Entry<String, LayoutChoice> e : done.entrySet()) {
            for (LayoutChoice.View v : e.getValue().views) if (v.place() == p) again = e.getKey();
        }
        if (again != null) done.remove(again);
    }

    /** This side was said for a view of another video. */
    boolean usedElsewhere(Place p) {
        for (LayoutChoice c : done.values()) for (LayoutChoice.View v : c.views) if (v.place() == p) return true;
        return false;
    }

    /** Something was said about each view, and at least one of them is used. */
    boolean complete() {
        return choice != null && said.containsAll(choice.views) && choice.usable();
    }

    void mirror(boolean on) {
        choice.mirror(marked, on);
    }

    void nextLens() {
        choice.lens(marked, SetUpSteps.nextLens(marked.lens()));
    }

    /** Whether all videos of the recorder are known. Before that nothing is saved, or a camera could be forgotten. */
    boolean allSeen() {
        return allSeen;
    }

    /** The present video is finished. @return the next one to ask about, or null */
    String finish() {
        if (complete()) done.put(video, choice);
        return next();
    }

    /** The owner does not want this video, for example a small copy of another one. @return the next one, or null */
    String leaveOut(String series) {
        leftOut.add(series);
        if (series.equals(video)) divided(null);
        return next();
    }

    /** One that is still to be asked about, besides the present one; or null. */
    String next() {
        for (String s : videos) if (!s.equals(video) && !done.containsKey(s) && !leftOut.contains(s)) return s;
        return null;
    }

    /** All that was said, for the settings. Nothing when nobody could tell later which video is which. */
    List<SourceConfig> confirmed() {
        List<SourceConfig> out = new ArrayList<>();
        if (!alike) for (LayoutChoice c : done.values()) out.addAll(c.confirmed());
        return out;
    }

    /** The sides that no view of any video shows, as far as it was said. */
    List<Place> notWatched() {
        List<Place> out = choice == null ? new ArrayList<>(Arrays.asList(LayoutChoice.SIDES)) : choice.notWatched();
        out.removeIf(this::usedElsewhere);
        return out;
    }

    /** @param x and y in thousandths of the whole picture. @return the view that lies there, or null */
    LayoutChoice.View at(int x, int y) {
        if (choice == null) return null;
        for (LayoutChoice.View v : choice.views) {
            int[] p = v.part.thousandths();
            if (x >= p[0] && x < p[2] && y >= p[1] && y < p[3]) return v;
        }
        return null;
    }
}
