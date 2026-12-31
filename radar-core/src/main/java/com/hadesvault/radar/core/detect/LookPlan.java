/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.Nap;
import com.hadesvault.radar.core.car.Attention;
import com.hadesvault.radar.core.car.Situation;
import com.hadesvault.radar.core.source.Place;

import java.util.ArrayList;
import java.util.List;

/**
 * Which view the detector looks at next, and when. The {@link Situation} gives each side of the car its share of all looks. The
 * view goes next for which the time since its last look, times its share, is the longest. So the order holds also on a slow
 * player where every view would like to be looked at sooner, and no view is ever left out, except by {@link #regular(int)}. On a
 * road and while reversing one view is the main one: at the most two looks in a row, or one, go to others.
 *
 * <p>For a while a share can be raised: something close, approaching or moving is in the view, it stands large on the live page,
 * it is a side and the turn signal is on, or something that another camera has seen should be there by now. In a standing car a
 * view in which nothing has changed since its last look is left out for a short time. Between the looks the detector rests as long
 * as it must so that the whole of Radar stays below its share of the processor. Any thread.
 */
public final class LookPlan {
    /** A view that offered nothing for so long is not waited for. Pictures of the recorder can come in bursts. */
    static final long SILENT_MS = 1500;
    /** Nor one that offered nothing for so long while others did. */
    static final long APART_MS = 600;
    /** More looks in a second would bring nothing. */
    static final long LEAST_CYCLE_MS = 100;
    /** Share of all cores that the whole of Radar may use: two of eight. */
    public static final float SHARE = 0.25f;
    private static final long MOST_REST_MS = 1500;
    /** Runs may become so much longer than usual; from then on half of the rest is given to the other apps. */
    private static final float BUSY = 1.25f;
    /** So long something close or a movement makes a view more important. */
    private static final long NEWS_MS = 1500;
    /** A view in which nothing changes is looked at again after this time at the latest. */
    public static final long STILL_MS = 2500;
    /** Then the view counts so much more. */
    private static final float RAISED = 1.43f;
    /** And so much more when something should be there by now, but not again right after a look. */
    private static final float EXPECTED = 2.5f;
    static final long EXPECTED_MS = 600;
    /** It does not count while another view has waited for so long: in a dense queue something is expected all the time. */
    static final long EXPECTED_WAIT_MS = 2500;
    /** In a standing car a view with something new comes before one whose time is only up. */
    private static final float UNCHANGED = 0.7f;
    /** The side while reversing stays for so long before the other one can take its place, and without any for so much longer. */
    static final long SIDE_MS = 2000, NO_SIDE_MS = 3000;
    /** A longer wait does not count for more, so of several new views the most important one comes first. */
    private static final long LONGEST_WAIT_MS = 60_000;
    /**
     * An answer for a view with a quarter of the looks is of use for so long: a walking person has gone several metres in the
     * meantime. A view that gets fewer looks by plan may wait longer, as if a look at any view took half a second.
     */
    public static final long USEFUL_MS = 2000;
    private static final long SLOWEST_LOOK_MS = 500;
    /** But a thing must stay on the display until the next answer, and the engine keeps none for ever. */
    private static final long USEFUL_MOST_MS = 4000;
    private static final long LATE_MOST_MS = 4800;
    /** A view whose picture could not be read is left out for so long, or no other one would ever come next. */
    static final long FAILED_MS = 1000;
    private static final long NEVER = Long.MIN_VALUE / 2;
    private static final int PLACES = Place.values().length;
    /** For {@link #regular(int)}: no view is left out. */
    public static final int ALL = PLACES;

    private static final class View {
        final String id;
        Place place = Place.FRONT;
        long offeredMs = NEVER;
        long lookedMs = NEVER;
        /** Its last turn: a look, or a picture that could not be read. */
        long turnMs = NEVER;
        /** When the picture of its last look had come. */
        long seenMs = NEVER;
        long movedMs = NEVER;
        long failedMs = NEVER;
        /** When something close or approaching was there. */
        long closeMs = NEVER;
        boolean expected;
        /** Nothing has changed since the picture of the last look. */
        boolean still;
        /** The same was true at the last look: a new thing needs two looks before it can be more than drawn. */
        boolean wasStill;
        /** It was left out since its last look, or before it, because nothing has changed. */
        boolean leftOut, wasLeftOut;
        /** Of all looks, 0 to 1. */
        float share;

        View(String id) {
            this.id = id;
        }
    }

    private final int cores;
    private final List<View> views = new ArrayList<>();
    private Situation situation = Situation.ALL_ROUND;
    /** Certainly standing. */
    private boolean standing;
    private boolean movesOff;
    private boolean signal;
    private String watched;
    /** The newest offer of any view. */
    private long newestMs = NEVER;
    /** The side from which something comes nearer while reversing, null when not known, and when that was said the last time. */
    private Place side;
    private long sideMs = NEVER;
    /** So many looks in a row were not at the main view. */
    private int others;
    /** Chosen, but not looked at yet. It stays until its look, so that no picture is prepared in vain. */
    private View next;
    // For each place in its present order, see order().
    private final Place[] order = new Place[PLACES];
    private final float[] shares = new float[PLACES];
    private int places;
    /** So many of them are looked at; the others are not watched. */
    private int regular = PLACES;

    private long nextMs = NEVER;
    private float averageMs;
    /** The shortest average for a long time: what a run takes when the player has time. */
    private float usualMs;
    private long endedMs = NEVER;
    /** Work above the allowed share that was not rested out yet, in ms of one core. */
    private float debt;
    private long beganMs = NEVER;
    /** From one look to the next, on average. */
    private float cycleMs;

    public LookPlan(int cores) {
        this.cores = Math.max(1, cores);
    }

    /**
     * @param standing the car certainly stands
     * @param movesOff it has just begun to move after a stop in heavy traffic
     */
    public synchronized void situation(Situation now, boolean standing, boolean movesOff) {
        this.standing = standing;
        if (now == situation && movesOff == this.movesOff) return;
        boolean first = now != situation && now == Situation.REVERSING || movesOff && !this.movesOff;
        situation = now;
        this.movesOff = movesOff;
        next = null;
        if (!first) return;
        // What matters most now does not wait until the others had their turn.
        Place p = now == Situation.REVERSING ? Place.REAR : Place.FRONT;
        for (int i = 0; i < views.size(); i++) if (views.get(i).place == p) views.get(i).turnMs = NEVER;
        others = now.others();
    }

    /** @param views on a slow player not all, see PlayerSpeed; {@link #ALL} else. The first ones in the order of the moment are meant */
    public synchronized void regular(int views) {
        if (Math.max(1, views) == regular) return;
        regular = Math.max(1, views);
        next = null;
    }

    /** This view gets no looks now, only because the player is too slow for all of them. */
    public synchronized boolean seldom(String id) {
        View v = regular < places ? find(id) : null;
        if (v == null) return false;
        for (int k = regular; k < places; k++) if (order[k] == v.place) return true;
        return false;
    }

    /** What the driver is about to do. The signal says only that it is on, so both sides move up. */
    public synchronized void attention(Attention now) {
        if (signal != now.signal()) next = null;
        signal = now.signal();
    }

    /** @param id the view that stands large on the live page, or null */
    public synchronized void watched(String id) {
        watched = id;
    }

    /** Something that another camera has seen should be in this view by now, see Around. */
    public synchronized void expected(String id, boolean now) {
        View v = find(id);
        if (v != null) v.expected = now;
    }

    /** While reversing: the side from which something comes nearer, or null. It stays for a while, because one look can miss a thing. */
    public synchronized void side(Place coming, long now) {
        if (situation != Situation.REVERSING) {
            side = null;
        } else if (coming == null) {
            if (now - sideMs > NO_SIDE_MS) side = null;
        } else if (side == null || side == coming || now - sideMs > SIDE_MS) {
            side = coming;
            sideMs = now;
        }
    }

    /** The view has a picture now, whether or not the detector is free. */
    public synchronized void offered(String id, Place place, long now) {
        View v = find(id);
        if (v == null) views.add(v = new View(id));
        v.place = place;
        v.offeredMs = now;
        newestMs = Math.max(newestMs, now);
    }

    private View find(String id) {
        for (int i = 0; i < views.size(); i++) if (views.get(i).id.equals(id)) return views.get(i);
        return null;
    }

    /** Whether this view will be looked at next, so that its picture is worth preparing. */
    public synchronized boolean next(String id, long now) {
        // Nothing was made ready yet for a view without a new picture, so another one can take its place.
        if (next == null || next.offeredMs == next.seenMs || !waits(next, now)) next = choose(now);
        return next != null && next.id.equals(id);
    }

    private View choose(long now) {
        share(now);
        View best = best(now, false, true);
        if (best != null && others >= situation.others() && best.place != situation.main()) {
            View main = best(now, true, true);
            if (main != null) return main;
        }
        // Without any new picture an old one is better than nothing: it can still come once more.
        return best != null ? best : best(now, false, false);
    }

    /**
     * @param main only the main view
     * @param news only views with a picture that was not looked at yet. Those of the recorder come several at once, and waiting
     *             for the next one would leave the detector idle
     */
    private View best(long now, boolean main, boolean news) {
        View best = null;
        float most = 0;
        // With nearly equal shares the wait until the next chance counts too, or whole looks would leave nothing of a raise.
        float more = situation.main() == null ? cycleMs : 0;
        for (int i = 0; i < views.size(); i++) {
            View v = views.get(i);
            if (main && v.place != situation.main() || news && v.offeredMs == v.seenMs || v.share <= 0 || !waits(v, now)) continue;
            float score = Math.min(LONGEST_WAIT_MS, now - v.turnMs + more) * v.share;
            if (standing && v.still && v.wasStill) score *= UNCHANGED;
            if (v.expected && v.place != situation.main() && now - v.lookedMs >= EXPECTED_MS && !anotherWaits(v, now)) score *= EXPECTED;
            if (score <= most && best != null) continue;
            best = v;
            most = score;
        }
        return best;
    }

    private boolean anotherWaits(View v, long now) {
        for (int i = 0; i < views.size(); i++) {
            View o = views.get(i);
            if (o != v && o.share > 0 && now - o.turnMs >= EXPECTED_WAIT_MS && waits(o, now)) return true;
        }
        return false;
    }

    /** It gives pictures, and a look would tell something new. */
    private boolean waits(View v, long now) {
        if (now - v.offeredMs > SILENT_MS || newestMs - v.offeredMs > APART_MS || now - v.failedMs < FAILED_MS) return false;
        if (!standing || situation == Situation.REVERSING || !v.still || !v.wasStill || now - v.lookedMs >= STILL_MS) return true;
        v.leftOut = true;
        return false;
    }

    /** Gives each view its share for now: that of its place in the order, divided when several views show the same side. */
    private void share(long now) {
        order(now);
        for (int k = regular; k < places; k++) shares[k] = 0;
        for (int i = 0; i < views.size(); i++) {
            View v = views.get(i);
            int same = 0;
            for (int k = 0; k < views.size(); k++) if (views.get(k).place == v.place && waits(views.get(k), now)) same++;
            for (int k = 0; k < places; k++) if (order[k] == v.place) v.share = shares[k] / Math.max(1, same);
        }
        float sum = 0;
        for (int i = 0; i < views.size(); i++) if (waits(views.get(i), now)) sum += views.get(i).share;
        if (sum <= 0) return;
        for (int i = 0; i < views.size(); i++) views.get(i).share /= sum;
    }

    /** The places that have a view now, the most important first, with the share of each. */
    private void order(long now) {
        places = 0;
        for (int i = 0; i < views.size(); i++) {
            Place p = views.get(i).place;
            boolean known = false;
            for (int k = 0; k < places; k++) known |= order[k] == p;
            if (known) continue;
            float share = situation.share(p, side) * (raised(p, now) ? RAISED : 1);
            int at = places++;
            for (; at > 0 && share > shares[at - 1]; at--) {
                order[at] = order[at - 1];
                shares[at] = shares[at - 1];
            }
            order[at] = p;
            shares[at] = share;
        }
    }

    private boolean raised(Place p, long now) {
        // The rear comes first there, and of the others only the side with traffic counts.
        if (situation == Situation.REVERSING) return false;
        return signal && isSide(p) || movesOff && p == Place.FRONT || watched(p) || situation.main() == null && near(p, now);
    }

    private static boolean isSide(Place p) {
        return p == Place.LEFT || p == Place.RIGHT;
    }

    private boolean watched(Place p) {
        if (watched == null) return false;
        for (int i = 0; i < views.size(); i++) if (views.get(i).place == p && views.get(i).id.equals(watched)) return true;
        return false;
    }

    private boolean near(Place p, long now) {
        for (int i = 0; i < views.size(); i++) {
            View v = views.get(i);
            if (v.place == p && now - Math.max(v.closeMs, v.movedMs) <= NEWS_MS) return true;
        }
        return false;
    }

    /** So long the detector must still rest. */
    public synchronized long restMs(long now) {
        return Math.max(0, nextMs - now);
    }

    /** A look at this view begins. {@link #finished} must follow. @param cameMs when its picture was offered */
    public synchronized void began(String id, long cameMs, long now) {
        View mine = find(id);
        if (mine == null) return;
        turn(mine, now);
        mine.seenMs = cameMs;
        mine.lookedMs = now;
        mine.wasStill = mine.still;
        mine.still = false;
        mine.wasLeftOut = mine.leftOut;
        mine.leftOut = false;
        next = null;
        if (beganMs != NEVER && now - beganMs < Nap.SLEPT_MS) {
            float gap = now - beganMs;
            cycleMs += (gap - cycleMs) * (cycleMs == 0 ? 1 : 0.1f);
        }
        beganMs = now;
    }

    /** Its picture could not be read, so there will be no look. That was its turn; the others go on. */
    public synchronized void failed(String id, long now) {
        View v = find(id);
        if (v == null) return;
        v.failedMs = now;
        turn(v, now);
        if (next == v) next = null;
    }

    private void turn(View v, long now) {
        v.turnMs = now;
        others = v.place == situation.main() ? 0 : others + 1;
    }

    /** What the last look has shown. @param close something that can move is close or approaches */
    public synchronized void found(String id, boolean close, long now) {
        View v = find(id);
        if (v != null && close) v.closeMs = now;
    }

    /** Something changes in this view while the car stands. */
    public synchronized void moved(String id, long now) {
        View v = find(id);
        if (v != null) v.movedMs = now;
    }

    /** Whether the newest picture of this view is still the same as the one of its last look, see Stir. */
    public synchronized void still(String id, boolean still) {
        View v = find(id);
        if (v != null) v.still = still;
    }

    /** @param cpuMs what all threads of the app have worked since the end of the look before; below 0 when not known */
    public synchronized void finished(long startMs, long endMs, long cpuMs, int threads) {
        long took = Nap.took(startMs, endMs, averageMs);
        // React to getting slower at once and to getting faster slowly.
        averageMs += (took - averageMs) * (averageMs == 0 ? 1 : took > averageMs ? 0.5f : 0.1f);
        if (usualMs == 0 || averageMs < usualMs) usualMs = averageMs;
        else usualMs += (averageMs - usualMs) * 0.0005f;
        float allowed = cores * SHARE;
        long passed = endedMs == NEVER || cpuMs < 0 ? took : Math.max(took, endMs - endedMs);
        endedMs = endMs;
        if (passed <= Nap.SLEPT_MS) {
            float work = cpuMs >= 0 ? cpuMs : took * threads;
            // What was left over before does not allow more now.
            debt = Math.max(0, debt + work - passed * allowed);
        }
        float rest = Math.max(debt / allowed, (averageMs - BUSY * usualMs) / 2);
        nextMs = endMs + (long) Math.min(MOST_REST_MS, Math.max(LEAST_CYCLE_MS - took, rest));
        // With an unknown clock of the processor the rest counts here, as nobody will see it there.
        if (cpuMs < 0) debt = 0;
    }

    public synchronized void remove(String id) {
        View v = find(id);
        if (v == null) return;
        views.remove(v);
        if (next == v) next = null;
    }

    /** By the present shares, about so long after a look the next one at the same view begins; 0 when not known. */
    public synchronized long gapMs(String id) {
        View v = find(id);
        return v == null || v.share <= 0 ? 0 : (long) (cycleMs / v.share);
    }

    /** An answer for this view is of use for so long. Longer when it has few looks by plan, or was left out on purpose. */
    public synchronized long usefulMs(String id) {
        View v = find(id);
        if (v == null || v.share <= 0) return USEFUL_MS;
        long ms = Math.max(USEFUL_MS, Math.min(USEFUL_MOST_MS, (long) (SLOWEST_LOOK_MS / v.share)));
        return v.leftOut || v.wasLeftOut ? Math.max(ms, STILL_MS + USEFUL_MS) : ms;
    }

    /**
     * Usual gaps longer than this mean that the player is too slow for this view. A view with few looks gets the time of one more:
     * its gaps go up in whole looks, and its side would else change between watched and not watched all the time.
     */
    public synchronized long lateMs(String id) {
        View v = find(id);
        long useful = usefulMs(id);
        if (v == null || v.share <= 0) return useful;
        return Math.max(useful, Math.min(LATE_MOST_MS, (long) (SLOWEST_LOOK_MS / v.share) + SLOWEST_LOOK_MS));
    }

    /** With so many views an answer for each of them comes sooner than this; else something is wrong. */
    public synchronized long stallMs(int count) {
        return USEFUL_MS + (long) (averageMs * 2 * Math.max(1, count));
    }

    /** Average time for one look in ms, 0 before the first. */
    public synchronized long averageMs() {
        return Math.round(averageMs);
    }
}
