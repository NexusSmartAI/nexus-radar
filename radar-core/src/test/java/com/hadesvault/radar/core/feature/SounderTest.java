/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A player whose sound is busy for a while. */
public class SounderTest {
    private long now;
    private boolean opens = true;
    private boolean starts = true;
    private int open;
    private int tones;
    private int faults;

    /** Test double for the audio channel of Android. */
    private final class Fake implements Sounder.Channel {
        Fake() {
            if (!opens) throw new IllegalStateException();
            open++;
        }

        @Override
        public boolean play(AlertLevel level) {
            if (starts) tones++;
            return starts;
        }

        @Override
        public void release() {
            open--;
        }
    }

    private final Sounder sounder = new Sounder(Fake::new, () -> now, t -> faults++);

    private void play(AlertLevel level) {
        now += Sounder.PAUSE_MS;
        sounder.play(level);
    }

    @Test
    public void aBusyMomentDoesNotSilenceTheWholeDrive() {
        opens = false;
        for (int i = 0; i < 3; i++) play(AlertLevel.WARNING);
        assertTrue(sounder.failed());
        assertEquals("said once", 1, faults);
        opens = true;
        sounder.play(AlertLevel.DANGER);
        assertEquals("not at once again", 0, tones);
        play(AlertLevel.DANGER);
        assertEquals(1, tones);
        assertFalse(sounder.failed());
    }

    @Test
    public void aToneThatDoesNotStartIsAFailureToo() {
        play(AlertLevel.WARNING);
        starts = false;
        play(AlertLevel.WARNING);
        assertTrue(sounder.failed());
        assertEquals("the bad channel is given back", 0, open);
        starts = true;
        play(AlertLevel.WARNING);
        assertFalse(sounder.failed());
        assertEquals(2, tones);
        sounder.release();
        assertEquals(0, open);
    }

    @Test
    public void anOutageHasASoundAlthoughItIsNoAlert() {
        sounder.outage();
        assertEquals(1, tones);
    }

    @Test
    public void noticesAreSilent() {
        play(AlertLevel.NOTICE);
        assertEquals(0, open);
    }
}
