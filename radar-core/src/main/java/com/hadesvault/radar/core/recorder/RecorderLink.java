/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import com.hadesvault.radar.core.Base;
import com.hadesvault.radar.core.source.SourceState;

import java.util.Collections;
import java.util.List;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

/**
 * The recorder of the player as a source: its thread, the news about the stick, and a watch over the decoder, which can hang
 * in the player's own code. Main thread only, except for the pictures.
 */
public final class RecorderLink {
    public interface Listener {
        /** Main thread: a new thread will hand over the pictures. The one before may still hold what it got from here. */
        void onBegin();

        /** Main thread; not called any more after close(). */
        void onRecorder(SourceState state);

        /** Thread of the recorder. */
        void onPicture(RecorderPicture picture);

        /** Thread of the recorder: the last picture can still be read, see RecorderLoop. */
        default void onAgain(RecorderPicture picture) {
        }

        /** Any thread. */
        void onEvent(String what);
    }

    public static final String ANY = VideoSearch.ANY;
    private static final long LOOK_MS = 1000;
    private static final long FIRST_REST_MS = 2000, LONGEST_REST_MS = 60_000;
    /** So many looks without a fault, and the next rest is short again. */
    private static final int GOOD_LOOKS = 600;
    /** Shorter than the time after which a thread counts as hanging. */
    private static final long LONGEST_WAIT_MS = 2000;
    private static final ReaderTurn TURN = new ReaderTurn();

    private final Context context;
    private final String series;
    /** For the set-up, beside which Radar must not read. */
    private final boolean alone;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable look = this::look;
    private RecorderLoop loop;
    private boolean closed;
    private boolean listens;
    private int hangs;
    private int goodLooks;
    private HangWatch watch = new HangWatch();

    /** @param series the videos of one camera as in the settings, "" for the first player, {@link #ANY} for the set-up */
    public RecorderLink(Context context, String series, Listener listener) {
        this(context, series, false, listener);
    }

    RecorderLink(Context context, String series, boolean alone, Listener listener) {
        this.context = context.getApplicationContext();
        this.series = series;
        this.alone = alone;
        this.listener = listener;
    }

    public void open() {
        IntentFilter f = new IntentFilter(Intent.ACTION_MEDIA_EJECT);
        f.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        f.addAction(Intent.ACTION_MEDIA_REMOVED);
        f.addAction(Intent.ACTION_MEDIA_BAD_REMOVAL);
        f.addDataScheme("file");
        try {
            context.registerReceiver(stick, f);
            listens = true;
        } catch (RuntimeException e) {
            Base.of(context).report("stick_watch", e);
        }
        begin();
    }

    /** Does not wait: the thread ends within some hundredths of a second, and it holds nothing that another app needs. */
    public void close() {
        closed = true;
        main.removeCallbacks(look);
        if (listens) context.unregisterReceiver(stick);
        listens = false;
        end();
    }

    /** At most so much must be added to the age of a picture, or -1: see VideoClock. */
    public long hiddenMs() {
        RecorderLoop l = loop;
        return l == null ? VideoClock.UNKNOWN : l.hiddenMs();
    }

    /** The kind of a video that grows but cannot be read before it is finished, or not at all; else null. */
    public VideoKind refused() {
        RecorderLoop l = loop;
        return l == null ? null : l.refused();
    }

    /** What is followed now, for the settings; "" before the first picture. */
    public String series() {
        RecorderLoop l = loop;
        return l == null ? "" : l.series();
    }

    /** See {@link RecorderLoop#usual}. */
    boolean usual() {
        RecorderLoop l = loop;
        return l != null && l.usual();
    }

    /** See {@link RecorderLoop#alike}. */
    boolean alike() {
        RecorderLoop l = loop;
        return l != null && l.alike();
    }

    /** One for each video that grows at the same time, only with {@link #ANY}. */
    public List<String> cameras() {
        RecorderLoop l = loop;
        return l == null ? Collections.emptyList() : l.cameras();
    }

    private void begin() {
        if (closed) return;
        listener.onBegin();
        RecorderLoop[] mine = new RecorderLoop[1];
        mine[0] = new RecorderLoop(series, new Volumes(context), HardDecoder.FACTORY, TIME, new RecorderLoop.Listener() {
            @Override
            public void state(SourceState state) {
                main.post(() -> {
                    if (!closed && loop == mine[0]) listener.onRecorder(state);
                });
            }

            @Override
            public void picture(RecorderPicture p) {
                listener.onPicture(p);
            }

            @Override
            public void again(RecorderPicture p) {
                listener.onAgain(p);
            }

            @Override
            public void event(String what) {
                listener.onEvent(what);
            }

            @Override
            public void fault(String tag, Throwable t) {
                Base.of(context).report(tag, t);
            }
        });
        loop = mine[0];
        watch = new HangWatch();
        goodLooks = 0;
        new Thread(() -> {
            // Before the detection, which waits for these pictures, and behind everything that can be seen.
            Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + Process.THREAD_PRIORITY_LESS_FAVORABLE);
            // Radar and the set-up must not read at the same time. After close() the other thread needs a moment to end.
            TURN.enter(alone, LONGEST_WAIT_MS);
            try {
                mine[0].run();
            } catch (RuntimeException | OutOfMemoryError e) {
                Base.of(context).report("recorder", e);
                main.post(() -> {
                    if (loop == mine[0]) again();
                });
            } finally {
                TURN.leave(alone);
            }
        }, "recorder").start();
        main.removeCallbacks(look);
        main.postDelayed(look, LOOK_MS);
    }

    private void end() {
        if (loop != null) loop.close();
        loop = null;
    }

    private void look() {
        if (closed || loop == null) return;
        if (watch.hangs(loop.aliveMs(), SystemClock.uptimeMillis())) {
            Base.of(context).report("recorder_hangs", null);
            again();
            return;
        }
        if (++goodLooks == GOOD_LOOKS) hangs = 0;
        main.postDelayed(look, LOOK_MS);
    }

    /** The old thread may never come back, so it is left behind; a growing pause keeps their number small. */
    private void again() {
        end();
        if (closed) return;
        listener.onEvent("recorder_again");
        listener.onRecorder(SourceState.FAILED);
        long rest = Math.min(LONGEST_REST_MS, FIRST_REST_MS << Math.min(10, hangs++));
        main.postDelayed(this::begin, rest);
    }

    private final BroadcastReceiver stick = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            // Which stick it is does not matter: after another one the video is found again within a second.
            if (loop != null) loop.letGo();
        }
    };

    private static final RecorderLoop.Time TIME = new RecorderLoop.Time() {
        @Override
        public long now() {
            return SystemClock.elapsedRealtime();
        }

        @Override
        public long wall() {
            return System.currentTimeMillis();
        }

        @Override
        public void sleep(long ms) throws InterruptedException {
            Thread.sleep(ms);
        }
    };
}
