/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class TurnSignalTest {
    private String value = "0";
    private long now = 100_000;
    private final TurnSignal signal = new TurnSignal(n -> n.equals(TurnSignal.PROPERTY) ? value : "");

    private void look(int seconds, boolean on) {
        for (int i = 0; i < seconds * 4; i++) assertEquals(on, signal.look(now += 250));
        assertEquals(on, signal.on());
    }

    /** On the first player the value is "1" for both sides. */
    @Test
    public void everyValueButRestMeansOnlyOn() {
        for (String v : new String[]{"1", "2", "left"}) {
            value = "0";
            look(3, false);
            value = v;
            look(20, true);
            Attention a = Attention.of(signal.on(), false);
            assertTrue(a.urgent(Place.LEFT) && a.urgent(Place.RIGHT));
            value = "0";
            signal.look(now += TurnSignal.HOLD_MS + 1);
        }
        assertFalse(signal.on());
    }

    @Test
    public void blinkingValuesAreOneSignal() {
        look(1, false);
        for (int i = 0; i < 40; i++) {
            value = i % 4 < 2 ? i % 8 < 4 ? "1" : "2" : "0";
            assertTrue(signal.look(now += 250));
        }
        value = "0";
        look(1, true);
        now += 1000;
        look(3, false);
    }

    @Test
    public void aValueThatNeverChangesIsNoSignal() {
        TurnSignal other = new TurnSignal(n -> "5");
        for (int i = 0; i < 100; i++) assertFalse(other.look(i * 250L));
        assertFalse(new TurnSignal(n -> "").look(0));
        look(1, false);
        value = "3";
        look(100, true);
        now += TurnSignal.STUCK_MS;
        look(100, false);
        signal.stop();
        assertFalse(signal.on());
    }

    @Test
    public void attentionIsOnlyAHint() {
        assertSame(Attention.NONE, Attention.of(false, false));
        Attention all = Attention.of(true, true);
        assertTrue(all.urgent(Place.LEFT) && all.urgent(Place.RIGHT) && all.urgent(Place.REAR));
        assertTrue(all.signal());
        assertFalse(Attention.NONE.signal() || Attention.of(false, true).signal());
        assertEquals(all, Attention.of(true, true));
    }

    @Test
    public void oneReaderForAll() {
        int[] reads = {0};
        long[] time = {0};
        PlayerProps p = new PlayerProps(n -> {
            reads[0]++;
            return n.equals("a") ? " 1 " : null;
        }, () -> time[0]);
        for (int i = 0; i < 10; i++) assertEquals("1", p.ask("a"));
        assertEquals("", p.ask("b"));
        assertEquals(2, reads[0]);
        time[0] = PlayerProps.KEEP_MS;
        p.ask("a");
        assertEquals(3, reads[0]);
        assertEquals("not on this computer", "", PlayerProps.get("sys.xy.backcar.status"));
    }

    /** It can read properties, but not write one or load anything else. */
    @Test
    public void theReaderOnlyReads() throws Exception {
        Path file = Paths.get("src/main/java/com/hadesvault/radar/core/car/PlayerProps.java");
        if (!Files.exists(file)) file = Paths.get("radar-core").resolve(file);
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        assertEquals("one fixed name", 2, text.split("Class.forName", -1).length);
        assertEquals("one method", 2, text.split("getMethod", -1).length);
        assertTrue(text.contains("Class.forName(\"android.os.SystemProperties\").getMethod(\"get\", String.class)"));
    }
}
