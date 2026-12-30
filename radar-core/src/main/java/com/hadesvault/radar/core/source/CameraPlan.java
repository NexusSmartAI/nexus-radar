/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides which cameras are open. It opens them one after the other and so measures how many this player can open at the
 * same time; when these are fewer than wanted, they take turns. When another app uses a camera, all are given up at once,
 * because that app may be the factory reversing view. They are opened again after a tap, or some seconds after the player has
 * said that the car does not drive backwards. No Android here; one thread only.
 */
final class CameraPlan {
    interface Act {
        /** Must be answered by running() or failed(). */
        void open(String id);

        /** Must be answered by closed(); nothing else may come from this use of the camera any more. */
        void close(String id);

        void tell(String id, SourceState state);
    }

    /** Shortest time of a camera in its turn, counted from its first picture. */
    static final long TURN_MS = 4000;
    /** A camera service that gives no answer at all in this time counts as failed. */
    static final long OPEN_LIMIT_MS = 8000;
    /** An open camera without any picture; happens when the player cannot carry one more. */
    static final long PICTURE_LIMIT_MS = 3000;
    static final long CLOSE_LIMIT_MS = 3000;
    /** A last use of a camera, ours or a preview of the launcher, may still be closing. */
    static final long FREE_WAIT_MS = 3000;
    /** Android's news about free cameras can come this much later than our own opening and closing. */
    static final long SETTLE_MS = 1500;
    /** The same for a camera that we have closed, as long as Android has not said that it is free: some players are slow. */
    static final long OWN_CLOSE_MS = 4000;
    /** Cameras that are busy so early were in use before Radar started. */
    static final long BEFORE_MS = 1000;
    /** A camera that ends so soon after we opened another one was probably pushed out by that. */
    static final long PUSHED_MS = 2000;
    /** Time for the news that another app has a camera now. */
    static final long DOUBT_MS = 500;
    /**
     * Until cameras are opened without a tap after the car has driven backwards. While another app uses a camera, the player
     * must also say for so long that the car does not drive backwards.
     */
    static final long FORWARD_MS = 5000;
    private static final long AGAIN_MS = 1000;
    private static final int ALL = Integer.MAX_VALUE;
    private static final long NEVER = -1;

    private enum Phase { WAITING, OPENING, NO_PICTURE_YET, OPEN, CLOSING, DOUBT, ENDED }

    private static final class Cam {
        final String id;
        Place place;
        boolean external;
        Phase phase = Phase.WAITING;
        SourceState told;
        /** Begin of the phase; for a waiting camera the end of its last use. */
        long since;
        long notBefore = Long.MIN_VALUE;
        boolean hasRun;
        boolean triedAgain;
        /** Next in the row, after a tap. */
        boolean first;
        /** How it ended, while it is not clear why. */
        SourceState doubt;
        /** The limit before this camera failed beside others; 0 when it did not. */
        int limitBefore;
        /** How many others were open when it failed beside them the last time. */
        int failedBeside;

        Cam(String id, Place place, long now) {
            this.id = id;
            this.place = place;
            since = now;
        }

        boolean open() {
            return phase == Phase.OPENING || phase == Phase.NO_PICTURE_YET || phase == Phase.OPEN;
        }
    }

    private final Act act;
    private final List<Cam> cams = new ArrayList<>();
    /** Cameras that ended with an error; only a tap may open them again. */
    private final Map<String, SourceState> ended = new HashMap<>();
    private final Set<String> busy = new HashSet<>();
    /** Busy since before Radar started or since before the last tap, so they are no sign of the reversing view. */
    private final Set<String> before = new HashSet<>();
    /** When we opened or closed a camera the last time. */
    private final Map<String, Long> touched = new HashMap<>();
    /** Closed by us, and Android still calls them busy. */
    private final Set<String> releasing = new HashSet<>();
    private Set<Place> preferred = EnumSet.noneOf(Place.class);
    private long watchedSince;
    private int measured = ALL;
    /** The smallest limit that is real: a camera that failed beside so many others has worked in its turn. */
    private int proven = ALL;
    private int cap = ALL;
    /** Another app took a camera, or we gave ours up for it. A tap ends this, or the news that the car goes forward. */
    private boolean yielded;
    /** One of our own cameras was taken or refused. Then only a tap goes on. */
    private boolean robbed;
    /** The cameras of other apps for which ours were given up the last time. */
    private final Set<String> gaveUpFor = new HashSet<>();
    /** The camera that the app around Radar shows itself, or null. It is no other app. */
    private String own;
    /** Started with the car and not by a tap: nobody has seen yet whether the reversing view is on the screen. */
    private boolean alone;
    /** The same until the first camera is opened: Radar does not start while the car drives backwards. */
    private boolean notBegun;
    private long backUntil = Long.MIN_VALUE;
    /** Since when the player says that the car does not drive backwards, or NEVER. */
    private long forwardSince = NEVER;
    /** Since when another app keeps ours closed, or NEVER. */
    private long pausedSince = NEVER;
    private String lastOpened;
    private long lastOpenedMs;
    private long lastClosedMs = Long.MIN_VALUE / 2;

    CameraPlan(Act act) {
        this.act = act;
    }

    // --- Wishes

    void add(String id, Place place, long now) {
        Cam c = new Cam(id, place, now);
        cams.add(c);
        SourceState old = ended.get(id);
        if (old != null) c.phase = Phase.ENDED;
        tell(c, old != null ? old : SourceState.OPENING);
    }

    void place(String id, Place place) {
        Cam c = find(id);
        if (c != null) c.place = place;
    }

    void external(String id) {
        Cam c = find(id);
        if (c != null) c.external = true;
    }

    /** The camera is not wanted any more; the caller closes it. */
    void remove(String id, long now) {
        Cam c = find(id);
        if (c == null) return;
        if (c.phase != Phase.WAITING && c.phase != Phase.ENDED) {
            touch(id, now);
            lastClosedMs = now;
        }
        cams.remove(c);
    }

    /** Views that are important now, for example the rear while reversing: they rest only when there is no other way. */
    void prefer(Set<Place> places) {
        preferred = places.isEmpty() ? EnumSet.noneOf(Place.class) : EnumSet.copyOf(places);
    }

    /** Upper limit because of heat or little memory. */
    void cap(int cameras) {
        cap = Math.max(1, cameras);
    }

    void uncap() {
        cap = ALL;
    }

    /** After a tap. */
    void forgetError(String id) {
        ended.remove(id);
        tapped();
    }

    /** After a tap on "start": also measures the limit again. */
    void forgetErrors() {
        ended.clear();
        measured = ALL;
        proven = ALL;
        tapped();
    }

    /**
     * Radar starts without a tap. Then a camera that is busy from the start counts as well: the car may have been started
     * in reverse gear.
     */
    void startsAlone() {
        alone = true;
        notBegun = true;
        before.clear();
    }

    /** What the player says about the car, before each step. */
    void reversing(Reversing now, long ms) {
        if (now == Reversing.YES) backUntil = ms + FORWARD_MS;
        if (now != Reversing.NO) forwardSince = NEVER;
        else if (forwardSince == NEVER) forwardSince = ms;
    }

    /**
     * The app around Radar opens this camera itself, or has let it go (null). It says so before it opens it; when the word
     * comes late all the same, what was given up for this camera comes back.
     */
    void own(String id, long now) {
        if (id == null ? own == null : id.equals(own)) return;
        if (own != null && busy.contains(own)) {
            touch(own, now); // It may still be closing.
            releasing.add(own);
        }
        own = id;
        if (yielded && !robbed && gaveUpFor.size() == 1 && gaveUpFor.contains(id)) {
            yielded = false;
            gaveUpFor.clear();
        }
        step(now);
    }

    /** Another app has taken a camera, or uses one since Radar has started. It may be the factory reversing view. */
    boolean otherApp(long now) {
        return yielded || notBegun && now < backUntil || otherAppCame(now);
    }

    private void tapped() {
        goOn();
        robbed = false;
    }

    /** What the other apps hold now is no reversing view. */
    private void goOn() {
        alone = false;
        notBegun = false;
        yielded = false;
        gaveUpFor.clear();
        before.addAll(busy);
    }

    /** Without a tap, and only when the player says it clearly. Its word may come later than the news about the camera. */
    private boolean goesForward(long now) {
        return !robbed && forwardSince != NEVER && now - Math.max(forwardSince, pausedSince) >= FORWARD_MS;
    }

    /** After a tap: opens the camera again, or for the first time. */
    void retry(String id, long now) {
        forgetError(id);
        Cam c = find(id);
        if (c == null || c.phase == Phase.OPENING) return;
        c.first = true;
        c.triedAgain = false;
        c.hasRun = false;
        if (c.phase == Phase.NO_PICTURE_YET || c.phase == Phase.OPEN) {
            shut(c, SourceState.OPENING, now);
        } else if (c.phase != Phase.CLOSING) {
            waiting(c, now);
            tell(c, SourceState.OPENING);
        }
        step(now);
    }

    /** How many cameras may be open at the same time, as far as it is known. */
    int limit() {
        return Math.min(measured, cap);
    }

    // --- News about free cameras

    void watching(long now) {
        watchedSince = now;
        busy.clear();
        before.clear();
        releasing.clear();
    }

    void busy(String id, long now) {
        busy.add(id);
        Cam c = find(id);
        boolean ours = c != null && c.phase != Phase.WAITING && c.phase != Phase.ENDED;
        if (!ours && !alone && now - watchedSince < BEFORE_MS) before.add(id);
        step(now);
    }

    void free(String id, long now) {
        busy.remove(id);
        before.remove(id);
        releasing.remove(id);
        Cam c = find(id);
        // Nobody took this one: it was not there yet, or it was unplugged.
        if (c != null && c.phase == Phase.ENDED && c.told == SourceState.MISSING) {
            waiting(c, now);
            tell(c, SourceState.OPENING);
        }
        step(now);
    }

    /** Android does not list this lost camera any more, so it was unplugged. Only for cameras that can be unplugged. */
    void unplugged(String id) {
        Cam c = find(id);
        if (c == null || c.phase != Phase.ENDED || !c.external
                || c.told != SourceState.LOST && c.told != SourceState.IN_USE) {
            return;
        }
        ended.remove(id);
        busy.remove(id);
        tell(c, SourceState.MISSING);
    }

    private boolean usedElsewhere(String id, long now) {
        if (!busy.contains(id)) return false;
        Cam c = find(id);
        if (c != null && c.phase != Phase.WAITING && c.phase != Phase.ENDED) return false;
        Long last = touched.get(id);
        return last == null || now - last >= (releasing.contains(id) ? OWN_CLOSE_MS : SETTLE_MS);
    }

    private boolean otherAppCame(long now) {
        for (String id : busy) {
            if (counts(id, now)) return true;
        }
        return false;
    }

    /** Whether this busy camera is a sign of another app that came after us. */
    private boolean counts(String id, long now) {
        if (id.equals(own) || before.contains(id) || !usedElsewhere(id, now)) return false;
        Cam c = find(id);
        // Android calls an unplugged camera busy too.
        return c == null || !c.external;
    }

    // --- Answers of the cameras

    void running(String id, long now) {
        Cam c = find(id);
        if (c == null || c.phase != Phase.OPENING) return;
        c.phase = Phase.NO_PICTURE_YET;
        c.since = now;
        tell(c, SourceState.RUNNING);
    }

    void picture(String id, long now) {
        Cam c = find(id);
        if (c == null || c.phase != Phase.NO_PICTURE_YET) return;
        c.phase = Phase.OPEN;
        c.since = now;
        c.hasRun = true;
        c.triedAgain = false;
        if (c.limitBefore != 0) {
            c.limitBefore = 0;
            proven = Math.min(proven, c.failedBeside);
        }
        step(now);
    }

    void closed(String id, long now) {
        Cam c = find(id);
        touch(id, now);
        if (busy.contains(id)) releasing.add(id);
        lastClosedMs = now;
        if (c != null && c.phase == Phase.CLOSING) waiting(c, now);
        step(now);
    }

    /**
     * The camera ended by itself and is released.
     *
     * @param asked Android had said that the camera is free, and Radar had asked for it
     */
    void failed(String id, SourceState why, boolean asked, long now) {
        Cam c = find(id);
        if (c == null || !c.open()) return;
        boolean worked = c.phase == Phase.OPEN;
        boolean freshStart = now - lastClosedMs < PUSHED_MS;
        touch(id, now);
        if (worked) {
            if (now - lastOpenedMs < PUSHED_MS && !id.equals(lastOpened) && others(c) > 0) {
                c.phase = Phase.DOUBT;
                c.since = now;
                c.doubt = why;
                tell(c, SourceState.RESTING);
            } else {
                end(c, why);
            }
        } else if (why == SourceState.MISSING || why == SourceState.BLOCKED || why == SourceState.LOST || !asked) {
            end(c, why);
        } else if (freshStart && !c.triedAgain) {
            // Some players need a moment until the camera that was closed last is really free.
            c.triedAgain = true;
            waiting(c, now);
            c.notBefore = now + AGAIN_MS;
        } else if (others(c) > 0) {
            lower(c);
            waiting(c, now);
            tell(c, SourceState.RESTING);
        } else {
            end(c, why);
        }
        step(now);
    }

    /** One less than now would have been open with this camera. */
    private void lower(Cam c) {
        if (c.limitBefore == 0) c.limitBefore = measured;
        c.failedBeside = Math.max(1, others(c));
        measured = c.failedBeside;
    }

    /** The camera does not even work alone, so it said nothing about the limit; what others have shown stays. */
    private void restoreLimit(Cam c) {
        if (c.limitBefore != 0) measured = Math.min(c.limitBefore, proven);
        c.limitBefore = 0;
    }

    private void end(Cam c, SourceState why) {
        c.phase = Phase.ENDED;
        c.first = false;
        restoreLimit(c);
        if (why.needsTap()) ended.put(c.id, why);
        // A camera on a cable was more likely unplugged than taken.
        if (why == SourceState.LOST && !c.external || why == SourceState.LIMIT) {
            yielded = true;
            robbed = true;
        }
        tell(c, why);
    }

    private void waiting(Cam c, long now) {
        c.phase = Phase.WAITING;
        c.since = now;
        c.notBefore = Long.MIN_VALUE;
    }

    private void shut(Cam c, SourceState told, long now) {
        c.phase = Phase.CLOSING;
        c.since = now;
        tell(c, told);
        act.close(c.id);
    }

    // --- The plan

    /** After each piece of news, and about twice a second. */
    void step(long now) {
        boolean wait = false;
        for (Cam c : new ArrayList<>(cams)) wait |= !settle(c, now);
        boolean pause = otherApp(now);
        if (!pause) {
            pausedSince = NEVER;
        } else {
            if (pausedSince == NEVER) pausedSince = now;
            if (goesForward(now)) {
                goOn();
                pausedSince = NEVER;
                pause = false;
            } else {
                giveUp(now);
            }
        }
        if (wait) return; // One change at a time, otherwise nobody could say what an error means.
        int open = others(null);
        if (open > limit()) {
            shut(victim(), SourceState.RESTING, now);
            return;
        }
        // Without a tap first hear from Android which cameras are in use.
        if (pause || alone && now - watchedSince < DOUBT_MS) return;
        for (Cam c : cams) {
            if (c.told == SourceState.PAUSED) tell(c, SourceState.OPENING);
        }
        Cam next = next(now);
        if (open >= limit()) tellWaiting(SourceState.RESTING);
        if (next == null) return;
        if (open < limit()) {
            start(next, now);
            return;
        }
        Cam victim = victim();
        if (rank(victim) < rank(next) || rank(victim) == rank(next) && now - victim.since >= TURN_MS) {
            shut(victim, SourceState.RESTING, now);
        }
    }

    /**
     * Closes everything at once. Some camera services refuse one camera too many instead of taking ours away, so the
     * reversing view could stay black while we hold any camera.
     */
    private void giveUp(long now) {
        Set<String> why = new HashSet<>();
        for (String id : busy) {
            if (counts(id, now)) why.add(id);
        }
        for (Cam c : cams) {
            if (!c.open()) continue;
            yielded = true;
            gaveUpFor.addAll(why);
            shut(c, SourceState.PAUSED, now);
        }
        tellWaiting(SourceState.PAUSED);
    }

    /** @return false while the camera is between two states */
    private boolean settle(Cam c, long now) {
        long time = now - c.since;
        switch (c.phase) {
            case OPENING:
                if (time < OPEN_LIMIT_MS) return false;
                touch(c.id, now);
                end(c, SourceState.FAILED);
                act.close(c.id);
                return true;
            case NO_PICTURE_YET:
                if (time < PICTURE_LIMIT_MS) return false;
                if (others(c) > 0) {
                    lower(c);
                    shut(c, SourceState.RESTING, now);
                    return false;
                }
                if (c.limitBefore != 0) {
                    touch(c.id, now);
                    end(c, SourceState.FAILED);
                    act.close(c.id);
                } else {
                    // The only one: leave it open, the engine shows that there are no pictures.
                    c.phase = Phase.OPEN;
                    c.since = now;
                }
                return true;
            case CLOSING:
                if (time < CLOSE_LIMIT_MS) return false;
                touch(c.id, now);
                waiting(c, now); // Before it opens again Android must still say that it is free.
                return true;
            case DOUBT:
                return settleDoubt(c, now);
            case WAITING:
                if (usedElsewhere(c.id, now) && (c.hasRun || time >= FREE_WAIT_MS)) end(c, SourceState.IN_USE);
                return true;
            default:
                return true;
        }
    }

    /** The camera was lost just after we had opened another one: did we do that ourselves, or another app? */
    private boolean settleDoubt(Cam c, long now) {
        if (now - c.since < DOUBT_MS) return false;
        if (!busy.contains(c.id) && !otherAppCame(now)) {
            lower(c);
            waiting(c, now);
            tell(c, SourceState.RESTING);
            return true;
        }
        if (now - c.since < SETTLE_MS) return false;
        end(c, c.doubt);
        return true;
    }

    private void start(Cam c, long now) {
        c.phase = Phase.OPENING;
        c.since = now;
        c.first = false;
        notBegun = false;
        touch(c.id, now);
        lastOpened = c.id;
        lastOpenedMs = now;
        tell(c, SourceState.OPENING);
        act.open(c.id);
    }

    private Cam next(long now) {
        Cam best = null;
        for (Cam c : cams) {
            if (c.phase != Phase.WAITING || now < c.notBefore || usedElsewhere(c.id, now)) continue;
            if (best == null || rank(c) > rank(best) || rank(c) == rank(best) && c.hasRun && best.hasRun
                    && c.since < best.since || rank(c) == rank(best) && !c.hasRun && best.hasRun) {
                best = c;
            }
        }
        return best;
    }

    /** The open camera that rests next: the least important one, and among these the one that is open longest. */
    private Cam victim() {
        Cam worst = null;
        for (Cam c : cams) {
            if (!c.open()) continue;
            if (worst == null || rank(c) < rank(worst) || rank(c) == rank(worst) && c.since < worst.since) worst = c;
        }
        return worst;
    }

    private int rank(Cam c) {
        return c.first ? 2 : preferred.contains(c.place) ? 1 : 0;
    }

    private int others(Cam not) {
        int n = 0;
        for (Cam c : cams) {
            if (c != not && c.open()) n++;
        }
        return n;
    }

    private void touch(String id, long now) {
        touched.put(id, now);
    }

    private void tellWaiting(SourceState state) {
        for (Cam c : cams) {
            if (c.phase == Phase.WAITING) tell(c, state);
        }
    }

    private void tell(Cam c, SourceState state) {
        if (c.told == state) return;
        c.told = state;
        act.tell(c.id, state);
    }

    private Cam find(String id) {
        for (Cam c : cams) {
            if (c.id.equals(id)) return c;
        }
        return null;
    }
}
