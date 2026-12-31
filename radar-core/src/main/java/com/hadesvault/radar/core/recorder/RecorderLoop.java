/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import com.hadesvault.radar.core.Nap;
import com.hadesvault.radar.core.StatsRecorder;
import com.hadesvault.radar.core.source.SourceState;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Follows the video that the player's recorder writes and hands over its newest pictures. One thread does all of it: read,
 * decode, hand over. It never waits busily, never writes to the stick, and never opens a camera, so the recorder and the 360
 * app do not notice it. A picture that is too old is left out: the views are live only while new pictures really come.
 */
final class RecorderLoop implements Runnable {
    /** The sticks of the player now. */
    interface Sticks {
        /** Android lets this app read files. */
        boolean allowed();

        /** The top folder of each one; empty when none is in. */
        List<File> roots();

        /** The top folder of the storage inside of the player, where some recorders can write too; or null. */
        default File inside() {
            return null;
        }

        /** Folders with videos that the owner has chosen himself; looked at as they are. */
        default List<File> chosen() {
            return Collections.emptyList();
        }

        /** Free bytes on one of the {@link #roots}, or -1 when not known. */
        default long free(File root) {
            return -1;
        }

        /** The app around Radar copies something to a stick now. */
        default boolean copying() {
            return false;
        }

        /** How all of these are read. */
        default Shelf shelf() {
            return Shelf.PLAIN;
        }
    }

    interface Time {
        /** As the clock of the engine. */
        long now();

        /** Day and time of the player in ms; it can jump. */
        long wall();

        /** All time that the player has slept, on any clock that never goes back. */
        default long asleep() {
            return 0;
        }

        void sleep(long ms) throws InterruptedException;
    }

    interface Listener {
        /** Thread of the recorder, like all calls; only when it has changed. */
        void state(SourceState state);

        /** Comes before the state that it explains, and again when only the reason has changed. */
        default void cause(RecorderCause why) {
        }

        void picture(RecorderPicture picture);

        /**
         * No newer picture is there yet: this one can still be read, for a view that the detector has not looked at in it. Comes
         * again and again, so it must cost nothing when nobody wants it.
         */
        default void again(RecorderPicture picture) {
        }

        /** For the numbers of the performance: fixed words, never a name or a place. */
        void event(String what);

        void fault(String tag, Throwable t);
    }

    /** The first player writes there. */
    static final String FOLDER = "DCIM/Camera";
    /** An older picture is not handed over. The same limit as for a camera that gives no pictures. */
    static final long MAX_AGE_MS = 1000;
    /** The recorder writes about 60 times a second. */
    private static final int NAP_MS = 15;
    /** With such a pause the video is probably finished, and the next one begins. */
    private static final long PAUSE_MS = 100;
    private static final long LOOK_MS = 250;
    /** After this pause the recorder counts as stopped. A slow stick can hold it up for more than a second. */
    static final long STOPPED_MS = 3000;
    /** Normally four; then an older picture waits for newer ones. A decoder that needs more for its first picture gets more. */
    private static final int WAITING = 4, MOST_WAITING = 16;
    private static final long DEEPER_MS = 250;
    private static final long STUCK_MS = 2000;
    /**
     * The recorder often writes several pictures at once. Then only the newest one is handed over, as soon as it is out of the
     * decoder, but never later than this after the first one.
     */
    static final long BURST_MS = 150;
    /** Nothing on the stick is touched for so long, until Android has let it go. */
    private static final long LET_GO_MS = 1500;
    /** After so many faults only key pictures are shown, with the decoder that every Android has. */
    private static final int PLAIN_AFTER = 3;
    private static final long FIRST_REST_MS = 1000, LONGEST_REST_MS = 60_000;
    /**
     * Then the player's own decoder gets another chance, because at a cold start others may only have been first. Twice as long
     * after each time in vain.
     */
    static final long FIRST_PLAIN_MS = 20_000, LONGEST_PLAIN_MS = 640_000;
    /** After a sleep the recorder can still write the rest of an old video. What it writes in this time is not looked at. */
    static final long SETTLE_MS = 2000;
    /** So long after a start, a sleep or a change of the sticks a video is looked for quickly; afterwards rarely, to spare the storage. */
    static final long QUICK_MS = 60_000;
    private static final long QUICK_LOOK_MS = 300, CALM_LOOK_MS = 2000;
    /** Nothing grows in the known folders: so often all are gone through again. Some recorders make a new one each day. */
    private static final long WALK_MS = 10_000;
    /** In the set-up all videos are looked at so often, also while one is written without a pause. */
    private static final long ALL_MS = 1000;
    /** A decoder that has worked so long was not the fault. */
    private static final long GOOD_MS = 20_000;
    private static final int NUMBERS = 64;
    /** The free room is asked for so often, and only while nothing grows: some sticks need long for the answer. */
    private static final long ROOM_MS = 10_000;
    private static final long NEVER = Long.MIN_VALUE;

    private final StickCalls sticks;
    private final Decoder.Factory decoders;
    private final Time time;
    private final Listener listener;
    private final Tail reader;
    /** Null for the first player, whose folder is known. */
    private final FolderWalk walk;
    private final VideoSearch finder;
    private final Shelf shelf;
    private final VideoClock clock = new VideoClock();
    private final RecorderPicture picture = new RecorderPicture();
    private volatile boolean closed;
    private volatile boolean letGo;
    /** Time of the last sign of life, for the one who watches over this thread. */
    private volatile long aliveMs;
    private volatile long hiddenMs = VideoClock.UNKNOWN;
    private volatile VideoKind refused;
    private volatile String series = "";
    private volatile List<String> cameras = Collections.emptyList();
    private volatile boolean alike;
    private volatile boolean usual;
    /** For the set-up: any video counts. */
    private final boolean any;

    private StatsRecorder numbers = new StatsRecorder();
    private SourceState told;
    private RecorderCause toldWhy = RecorderCause.NONE;
    /** When the loop has begun, or the player has woken up. */
    private long startMs;
    /** When a video has grown last since then, or NEVER. */
    private long lastGrewMs = NEVER;
    /** When the free room and the empty videos were looked at, or NEVER; and what was found. */
    private long roomMs = NEVER;
    private long room;
    private boolean empty;
    /** Time of the last picture in the video, or NEVER. */
    private long lastPts = NEVER;
    private boolean everLive;
    private boolean live;
    private Decoder decoder;
    private byte[] usedSps;
    private Sps size;
    /** Times in the video of the pictures in the decoder, by their number. */
    private final long[] times = new long[NUMBERS];
    private long number;
    private long answered;
    private int waiting = WAITING;
    private int fedSince;
    /** Number of a picture that the decoder holds and that was not handed over yet, 0: none; and since when. */
    private long kept;
    private long keptMs;
    /** {@link #picture} was handed over, and the decoder still holds it. */
    private boolean open;
    /** Pictures that went into the decoder since the last one was handed over. */
    private int burst;
    private long decoderMs;
    /** The number of the last picture of the video before: the decoder may still hold it, and its time says nothing now. */
    private long oldNumber;
    private int faults;
    /** The open decoder is the one for key pictures only. */
    private boolean plain;
    /** It has shown pictures, so a fault of the other one costs only a moment. */
    private boolean plainWorks;
    private long plainUntil;
    private long plainFor = FIRST_PLAIN_MS;
    /** The player has slept since this was last set back. */
    private boolean slept;
    /** Reading begins; what it hands over is only for finding the streams. */
    private boolean opening;
    /** A fault of the decoder inside of the parser, which knows no such faults. */
    private IOException broken;

    RecorderLoop(Sticks sticks, Decoder.Factory decoders, Time time, Listener listener) {
        this(VideoSearch.USUAL, sticks, decoders, time, listener);
    }

    /** @param series which videos count, see {@link VideoSearch} */
    RecorderLoop(String series, Sticks sticks, Decoder.Factory decoders, Time time, Listener listener) {
        this.sticks = new StickCalls(sticks, time, tookMs -> aliveMs += tookMs);
        shelf = this.sticks.shelf();
        reader = new AnyTail(this::unit, shelf);
        finder = new VideoSearch(series, shelf);
        walk = series.equals(VideoSearch.USUAL) ? null : new FolderWalk(series, shelf, time::now);
        any = series.equals(VideoSearch.ANY);
        this.decoders = decoders;
        this.time = time;
        this.listener = listener;
        aliveMs = startMs = time.now();
    }

    /** Before {@link #run}: where the numbers of the performance go. */
    void count(StatsRecorder to) {
        numbers = to;
        sticks.count(to);
    }

    /** Any thread: it waits for an answer of the stick, and there is nothing better to do. */
    boolean waitsForStick() {
        return sticks.waits();
    }

    /** Any thread. The loop ends soon; nothing is told any more. */
    void close() {
        closed = true;
        picture.close();
    }

    /** Any thread. The stick will be taken out: Android ends an app that keeps a file on it open. */
    void letGo() {
        letGo = true;
    }

    long aliveMs() {
        return aliveMs;
    }

    /** See {@link VideoClock#hiddenMs}. */
    long hiddenMs() {
        return hiddenMs;
    }

    /** The kind of the video that grows but cannot be read here, or null. */
    VideoKind refused() {
        return refused;
    }

    /** Of the video that is followed, or was followed last. */
    String series() {
        return series;
    }

    /** The video that is followed, or was followed last, has the name and the folder of the first player. */
    boolean usual() {
        return usual;
    }

    private boolean usualFolder(File folder) {
        return folder.getPath().replace(File.separatorChar, '/').endsWith("/" + FOLDER) || sticks.chosen().contains(folder);
    }

    /** Two videos of the same series grow at the same time, so their names do not tell the cameras apart. */
    boolean alike() {
        return alike;
    }

    /** See {@link VideoSearch#cameras}. */
    List<String> cameras() {
        return cameras;
    }

    @Override
    public void run() {
        aliveMs = startMs = time.now(); // Before that there was no thread that could have slept.
        tell(SourceState.OPENING);
        try {
            File next = null;
            while (!closed) {
                if (next == null) next = find();
                if (next == null) return;
                next = follow(next);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            reader.close();
            closeDecoder();
        }
    }

    // --- Which video

    /** Waits until a video grows. @return null when closed */
    private File find() throws InterruptedException {
        long since = time.now();
        long quick = since;
        List<File> before = null;
        if (slept) settle();
        finder.forget();
        if (walk != null) walk.again();
        long walked = since;
        while (!closed) {
            if (letGo) {
                letGo = false;
                nap(LET_GO_MS);
            }
            long start = alive();
            if (slept) {
                settle();
                quick = time.now();
                continue;
            }
            List<File> roots = sticks.allowed() ? sticks.roots() : null;
            if (roots != null && !roots.equals(before)) quick = start;
            before = roots;
            SourceState why;
            if (roots == null) {
                why = SourceState.BLOCKED;
            } else {
                if (walk != null && walk.done() && start - walked > WALK_MS) {
                    walk.again();
                    walked = start;
                }
                File f = scan(roots, null);
                alive();
                if (slept) continue; // In the middle of this look: the sizes are from two days.
                if (f != null) return f;
                boolean closedFor = !roots.isEmpty() && finder.unreadable() && sticks.chosen().isEmpty();
                why = finder.onlyRefused() || closedFor ? SourceState.UNAVAILABLE : missing(roots);
            }
            // At the start the stick and the recorder need some time too, and one look is too few to see a video grow.
            boolean early = why == SourceState.NOT_RECORDING && (finder.firstLook() || walk != null && !walk.done())
                    || !everLive && start - since < STOPPED_MS;
            if (why == SourceState.BLOCKED || !early) tell(why, roots);
            if (start - since > STOPPED_MS) closeDecoder(); // It holds memory that others can use now.
            long took = Nap.took(start, time.now(), 0);
            nap(Math.max(start - quick < QUICK_MS ? QUICK_LOOK_MS : CALM_LOOK_MS, Math.min(3000, took * 20)));
        }
        return null;
    }

    private File scan(List<File> roots, File not) {
        File f = finder.scan(folders(roots), not, time.now());
        if (walk != null) cameras = finder.cameras();
        if (walk != null && !series.isEmpty()) alike = finder.alike(series);
        return f;
    }

    /** Sizes from before the sleep prove nothing, and what is written right after it can be the rest of an old video. */
    private void settle() throws InterruptedException {
        slept = false; // The player can fall asleep again meanwhile.
        finder.forget();
        // For the recorder it is a new start.
        startMs = time.now();
        lastGrewMs = roomMs = NEVER;
        nap(SETTLE_MS);
    }

    /** Without a stick it is asked for, unless this recorder has written videos inside of the player: then it needs none. */
    private SourceState missing(List<File> roots) {
        File inside = sticks.inside();
        boolean needed = roots.isEmpty() && sticks.chosen().isEmpty() && (inside == null || !finder.holds(inside));
        return needed ? SourceState.NO_STICK : SourceState.NOT_RECORDING;
    }

    /** Where the recorder may write: in the chosen folder, on each stick or card, and inside of the player. */
    private List<File> folders(List<File> roots) {
        List<File> chosen = sticks.chosen();
        // The search for folders goes down from the first one by itself.
        List<File> out = new ArrayList<>(walk != null && !chosen.isEmpty() ? chosen.subList(0, 1) : chosen);
        for (File r : roots) out.add(walk != null ? r : new File(r, FOLDER));
        File inside = sticks.inside();
        if (inside != null && !roots.contains(inside)) out.add(walk != null ? inside : new File(inside, FOLDER));
        return walk != null ? walk.next(out) : out;
    }

    /** Sleeps in short pieces, so that closing does not have to wait. */
    private void nap(long ms) throws InterruptedException {
        long end = time.now() + ms;
        long left;
        while (!closed && (left = end - time.now()) > 0) {
            time.sleep(Math.min(left, 300));
            alive();
        }
    }

    private long alive() {
        long now = time.now();
        slept |= now - aliveMs > Nap.SLEPT_MS;
        aliveMs = now;
        return now;
    }

    // --- One video

    /** Reads until the video ends. @return the next one when it is known already, else null */
    private File follow(File f) throws InterruptedException {
        try {
            clock.restart(AnyName.startMs(f.getName()));
            oldNumber = number;
            lastPts = NEVER;
            // From the video before.
            if (kept != 0 || open) drop();
            kept = 0;
            if (!open(f)) return null;
            long grewMs = time.now();
            long lookedMs = grewMs;
            long allMs = grewMs;
            if (walk != null) walk.prefer(f.getParentFile());
            while (!closed && !letGo) {
                long now = alive();
                if (slept) {
                    // The clock of the video has perhaps stood still meanwhile. Its pictures would count as hours old, or old ones as new.
                    lost("slept");
                    return null;
                }
                int n = reader.read();
                check();
                if (n > 0) {
                    grewMs = time.now();
                    numbers.grew(n, lastGrewMs == NEVER ? -1 : grewMs - lastGrewMs);
                    lastGrewMs = grewMs;
                    long behind = reader.behind();
                    if (behind > TailReader.NEAR && reader.skip()) {
                        lastPts = NEVER;
                        listener.event("skipped");
                    }
                    pump(0);
                    // Else a newer picture is in the file already.
                    if (behind <= 0) newest();
                    if (behind <= 0 || late()) show();
                    if (any && now - allMs >= ALL_MS) {
                        allMs = now;
                        scan(sticks.roots(), f);
                    }
                    continue;
                }
                if (reader.behind() < 0) return null; // Another video has got its name.
                long pause = now - grewMs;
                if (pause > MAX_AGE_MS) lost("no_new_pictures");
                if (pause >= PAUSE_MS && now - lookedMs >= LOOK_MS) {
                    lookedMs = now;
                    File next = scan(sticks.roots(), f);
                    if (next != null) {
                        while (!closed && reader.read() > 0) check(); // The last pictures of the old one.
                        pump(0);
                        show();
                        return next;
                    }
                }
                if (pause >= STOPPED_MS) {
                    tell(missing(sticks.roots()));
                    return null;
                }
                if (number > answered) pump(NAP_MS);
                else time.sleep(NAP_MS);
                if (kept != 0) show();
                else if (open) again();
            }
            if (letGo) lost("stick_out");
            if (letGo && !closed) tell(missing(Collections.emptyList()));
        } catch (DecoderFault e) {
            rest(e);
        } catch (IOException e) {
            // Pulled out while it was read, or the stick is broken.
            lost("read");
            if (!closed) tell(missing(sticks.roots()));
        } finally {
            reader.close();
        }
        return null;
    }

    /** The tables at the begin of a new video are written a moment after the file is there. */
    private boolean open(File f) throws IOException, InterruptedException {
        long end = time.now() + STOPPED_MS;
        while (!closed && !letGo) {
            opening = true;
            try {
                if (reader.open(f)) {
                    refused = null;
                    series = shelf.series(f);
                    usual = AnyName.usual(f.getName()) && usualFolder(f.getParentFile());
                    return true;
                }
            } finally {
                opening = false;
            }
            if (reader.otherVideo()) {
                listener.event("unknown_video");
                refused = reader.kind();
                finder.refuse(f, time.now());
                tell(SourceState.UNAVAILABLE);
                return false;
            }
            if (time.now() > end) return false;
            nap(2 * NAP_MS);
        }
        return false;
    }

    private static final class DecoderFault extends IOException {
        DecoderFault(Throwable cause) {
            super("decoder", cause);
        }
    }

    private void check() throws IOException {
        IOException e = broken;
        broken = null;
        if (e != null) throw e instanceof DecoderFault ? e : new DecoderFault(e);
    }

    /** The decoder did not work: a longer pause each time, so that a player without it is not kept busy. */
    private void rest(DecoderFault e) throws InterruptedException {
        closeDecoder();
        lost("decoder");
        listener.fault("recorder_decoder", e.getCause());
        reader.close(); // Not for the whole pause: the stick may be taken out.
        long now = time.now();
        boolean inVain = !plain && plainWorks;
        if (plain) plainWorks = false;
        if (now - decoderMs > GOOD_MS && decoderMs != 0 && !inVain) faults = 0;
        faults = Math.max(faults + 1, inVain ? PLAIN_AFTER : 0);
        if (faults >= PLAIN_AFTER) {
            if (inVain) plainFor = Math.min(LONGEST_PLAIN_MS, 2 * plainFor);
            plainUntil = now + plainFor;
        }
        if (inVain) {
            // The key pictures come again at once; nothing has to be said.
            nap(300);
            return;
        }
        if (!closed) tell(SourceState.FAILED);
        nap(Math.min(LONGEST_REST_MS, FIRST_REST_MS << Math.min(10, faults - 1)));
    }

    // --- Pictures

    /** From the parser: one coded picture. */
    private void unit(byte[] data, int length, long pts, boolean key) {
        if (opening || closed || broken != null) return;
        clock.arrived(pts, time.now(), time.wall());
        if (lastPts != NEVER) numbers.pictures(VideoClock.ms(pts - lastPts));
        lastPts = pts;
        hiddenMs = clock.hiddenMs();
        try {
            decode(data, length, pts, key);
        } catch (IOException | RuntimeException e) {
            broken = e instanceof IOException ? (IOException) e : new IOException(e);
        }
    }

    private void decode(byte[] data, int length, long pts, boolean key) throws IOException {
        if (key && !Arrays.equals(usedSps, reader.sps())) closeDecoder(); // Another size.
        if (key && plain && decoder != null && time.now() >= plainUntil) closeDecoder();
        if (decoder == null) {
            if (!key || reader.sps() == null || reader.pps() == null) return;
            size = reader.size();
            if (size == null) throw new IOException("video settings");
            decoderMs = time.now();
            plain = faults >= PLAIN_AFTER && decoderMs < plainUntil;
            decoder = decoders.open(size, reader.sps(), reader.pps(), plain);
            usedSps = reader.sps();
            number = answered = 0;
            waiting = WAITING;
            fedSince = 0;
            listener.event(plain ? "decoder_plain" : "decoder_open");
        }
        if (plain && !key) return;
        long start = time.now();
        long next = number + 1;
        times[(int) (next % NUMBERS)] = pts;
        while (number - answered >= waiting || !decoder.put(data, length, next, key)) {
            if (closed || letGo) return;
            if (pump(NAP_MS)) continue;
            long took = alive() - start;
            if (took > DEEPER_MS && number - answered >= waiting && waiting < MOST_WAITING) {
                waiting = Math.min(MOST_WAITING, waiting + 2);
                listener.event("decoder_holds_" + waiting);
                start = time.now();
            } else if (took > STUCK_MS) {
                throw new IOException("decoder hangs");
            }
        }
        number = next;
        burst++;
        if (++fedSince > 3 * MOST_WAITING) throw new IOException("decoder silent");
        pump(0);
        if (late()) show();
    }

    /** After several pictures at once the newer ones come out of the decoder one after the other. Waits for the last one. */
    private void newest() throws IOException {
        while (burst > 1 && kept != 0 && number > answered && !late() && pump(NAP_MS)) alive();
    }

    private boolean late() {
        return kept != 0 && time.now() - keptMs >= BURST_MS;
    }

    /** Takes what is ready out of the decoder, for {@link #show}. @return whether there was a picture */
    private boolean pump(int waitMs) throws IOException {
        if (decoder == null) return false;
        long found;
        try {
            found = decoder.take(waitMs);
        } catch (IOException e) {
            throw new DecoderFault(e);
        }
        if (found == Decoder.NONE) return false;
        answered = Math.max(answered, Math.min(number, found));
        fedSince = 0;
        // The decoder has let go the one before.
        picture.end();
        open = false;
        if (found <= oldNumber) {
            decoder.drop();
            return true;
        }
        if (kept == 0) keptMs = time.now();
        kept = found;
        return true;
    }

    private void drop() throws IOException {
        picture.end();
        open = false;
        decoder.drop();
    }

    /** Hands over the picture that the decoder holds, if there is one. It stays until a newer one comes. */
    private void show() throws IOException {
        if (kept == 0) return;
        long shown = kept;
        kept = 0;
        burst = 0;
        long taken = clock.taken(times[(int) (shown % NUMBERS)]);
        if (closed || time.now() - taken > MAX_AGE_MS) {
            if (!closed) numbers.tooOld();
            drop();
            return;
        }
        if (!live) {
            live = everLive = true;
            listener.event("live");
        }
        tell(SourceState.RUNNING);
        plainWorks |= plain;
        if (!plain && plainWorks && time.now() - decoderMs > GOOD_MS) {
            // It works again for good.
            plainWorks = false;
            faults = 0;
            plainFor = FIRST_PLAIN_MS;
        }
        picture.set(decoder, size.width, size.height, taken, (int) (number - shown));
        open = true;
        if (closed) return;
        try {
            listener.picture(picture);
        } catch (RuntimeException e) {
            if (picture.fault() == null) listener.fault("recorder_view", e);
        }
        if (picture.fault() != null) throw new DecoderFault(picture.fault());
    }

    /** The detector can be free again before a newer picture comes. Another view of this one is better than none. */
    private void again() throws IOException {
        if (closed || time.now() - picture.takenMs() > MAX_AGE_MS) {
            drop();
            return;
        }
        try {
            listener.again(picture);
        } catch (RuntimeException e) {
            if (picture.fault() == null) listener.fault("recorder_view", e);
        }
        if (picture.fault() != null) throw new DecoderFault(picture.fault());
    }

    private void lost(String why) {
        if (!live) return;
        live = false;
        listener.event("lost_" + why);
    }

    private void closeDecoder() {
        Decoder old = decoder;
        decoder = null;
        usedSps = null;
        picture.end();
        open = false;
        number = answered = oldNumber = kept = 0;
        burst = 0;
        if (old != null) old.close();
    }

    private void tell(SourceState state) {
        tell(state, null);
    }

    /** @param roots the sticks, when they were looked at just now */
    private void tell(SourceState state, List<File> roots) {
        if (closed) return;
        RecorderCause why = state == SourceState.NOT_RECORDING ? why(roots) : RecorderCause.NONE;
        if (why != toldWhy) {
            toldWhy = why;
            listener.cause(why);
        }
        if (state == told) return;
        told = state;
        listener.state(state);
    }

    private RecorderCause why(List<File> roots) {
        long now = time.now();
        long pause = lastGrewMs == NEVER ? -1 : now - lastGrewMs;
        if (roots != null && (pause < 0 || pause >= RecorderCause.SURE_MS) && (roomMs == NEVER || now - roomMs >= ROOM_MS)) {
            roomMs = now;
            empty = finder.onlyEmpty();
            room = -1;
            for (File r : roots) {
                // Beside the stick a card with maps can be as full as it likes.
                if (roots.size() > 1 && !finder.holds(r)) continue;
                long free = sticks.free(r);
                if (free >= 0) room = room < 0 ? free : Math.min(room, free);
            }
            numbers.free(room);
        }
        boolean known = roomMs != NEVER;
        RecorderCause why = RecorderCause.of(sticks.copying(), pause, now - startMs, known ? room : -1, known && empty);
        // Only of the first player it is known that a 360 app records.
        return why == RecorderCause.NOT_STARTED && walk != null ? RecorderCause.NONE : why;
    }
}
