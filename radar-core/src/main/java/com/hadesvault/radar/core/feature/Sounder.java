/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.SystemClock;

import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Plays the short tones. When the player has no free audio channel it tries again with a later alert, and {@link #failed}
 * says so meanwhile; the border is shown in any case. One thread only.
 */
public final class Sounder {
    public interface Fault {
        void report(Throwable t);
    }

    /** One open audio channel. */
    interface Channel {
        /** @return false when the tone was not started */
        boolean play(AlertLevel level);

        void release();
    }

    /** Opening a channel can take time, so not at each alert. */
    static final long PAUSE_MS = 1000;
    private static final int VOLUME = 85;

    private final Supplier<Channel> opener;
    private final LongSupplier clock;
    private final Fault fault;
    private Channel channel;
    private boolean failed;
    private long failedMs;

    public Sounder(Fault fault) {
        this(Tones::new, SystemClock::elapsedRealtime, fault);
    }

    /** @param opener throws a RuntimeException when there is no channel */
    Sounder(Supplier<Channel> opener, LongSupplier clock, Fault fault) {
        this.opener = opener;
        this.clock = clock;
        this.fault = fault;
    }

    public void play(AlertLevel level) {
        if (level.compareTo(AlertLevel.WARNING) >= 0) sound(level);
    }

    /** Radar has no pictures any more. Not the tone of a warning, because nothing is known to be near the car. */
    public void outage() {
        sound(AlertLevel.NOTICE);
    }

    private void sound(AlertLevel level) {
        if (failed && clock.getAsLong() - failedMs < PAUSE_MS) return;
        RuntimeException why = null;
        try {
            if (channel == null) channel = opener.get();
            if (channel.play(level)) {
                failed = false;
                return;
            }
        } catch (RuntimeException e) {
            why = e;
        }
        close();
        // Once for each row of failures, otherwise the fault file would hold nothing else.
        if (!failed) fault.report(why == null ? new IllegalStateException("tone") : why);
        failed = true;
        failedMs = clock.getAsLong();
    }

    /** The last tone could not be played, so the driver must not wait for the next one. */
    public boolean failed() {
        return failed;
    }

    public void release() {
        close();
        failed = false;
    }

    private void close() {
        Channel old = channel;
        channel = null;
        if (old != null) old.release();
    }

    private static final class Tones implements Channel {
        private final ToneGenerator generator = new ToneGenerator(AudioManager.STREAM_MUSIC, VOLUME);

        @Override
        public boolean play(AlertLevel level) {
            if (level == AlertLevel.NOTICE) return generator.startTone(ToneGenerator.TONE_PROP_NACK, 400);
            return level == AlertLevel.DANGER ? generator.startTone(ToneGenerator.TONE_CDMA_HIGH_PBX_SLS, 350)
                    : generator.startTone(ToneGenerator.TONE_PROP_BEEP, 120);
        }

        @Override
        public void release() {
            generator.release();
        }
    }
}
