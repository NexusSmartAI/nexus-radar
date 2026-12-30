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

import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/** A drive with a turn signal whose values nobody has explained. */
public class TurnSignalTest {
    private final List<String> kept = new ArrayList<>();
    private String value = "0";
    private long now = 100_000;
    private float bearing = 350;
    private TurnSignal signal;

    @Before
    public void begin() {
        signal = new TurnSignal(n -> n.equals(TurnSignal.PROPERTY) ? value : "", "", kept::add);
        drive(3, 0, 40);
    }

    /** One answer of GPS and four looks in each second. */
    private void drive(int seconds, float degreesEachSecond, float kmh) {
        for (int i = 0; i < seconds; i++) {
            for (int k = 0; k < 4; k++) signal.look(now += 250);
            bearing = (bearing + degreesEachSecond + 360) % 360;
            signal.course(kmh < 5 ? Float.NaN : bearing, kmh, false, now);
        }
    }

    /** Signal, a wait at the crossing, the corner, and the lever goes back. */
    private void corner(String v, boolean right) {
        value = v;
        drive(4, 0, 30);
        drive(20, 0, 0);
        drive(6, right ? 15 : -15, 20);
        value = "0";
        drive(20, 0, 40);
    }

    @Test
    public void theSideIsLearnedFromThreeCornersOfEachValue() {
        for (int i = 0; i < 3; i++) corner("1", false);
        value = "1";
        drive(1, 0, 40);
        assertEquals("nothing stands for the other side yet", Turn.ON, signal.turn());
        value = "0";
        drive(3, 0, 40);
        assertEquals(Turn.NONE, signal.turn());
        corner("2", true);
        corner("2", true);
        value = "1";
        drive(1, 0, 40);
        assertEquals("two are not enough", Turn.ON, signal.turn());
        value = "0";
        drive(3, 0, 40);
        corner("2", true);
        value = "1";
        drive(1, 0, 40);
        assertEquals(Turn.LEFT, signal.turn());
        value = "0";
        drive(3, 0, 40);
        value = "2";
        drive(1, 0, 40);
        assertEquals(Turn.RIGHT, signal.turn());
        assertEquals("1=-3,2=3", kept.get(kept.size() - 1));
        TurnSignal next = new TurnSignal(n -> value, kept.get(kept.size() - 1), kept::add);
        value = "0";
        next.look(0);
        value = "1";
        assertEquals("known at the next start", Turn.LEFT, next.look(250));
    }

    /** As on the first player: "1" for both sides. Many corners to one side in a row are only chance. */
    @Test
    public void aSignalThatIsOnlyOnOrOffNeverHasASide() {
        for (int i = 0; i < 12; i++) {
            corner("1", false);
            value = "1";
            drive(1, 0, 40);
            assertEquals(Turn.ON, signal.turn());
            Attention both = Attention.of(signal.turn(), false);
            assertTrue(both.urgent(Place.LEFT) && both.urgent(Place.RIGHT));
            value = "0";
            drive(3, 0, 40);
        }
        // Learned by an older version, and still there after an update.
        TurnSignal old = new TurnSignal(n -> value, "1=-3", kept::add);
        old.look(0);
        value = "1";
        assertEquals(Turn.ON, old.look(250));
    }

    @Test
    public void aContradictionTakesItBack() {
        for (int i = 0; i < 4; i++) corner("1", false);
        assertEquals("1=-3", kept.get(kept.size() - 1));
        assertEquals("nothing is written without news", 3, kept.size());
        corner("1", true);
        assertEquals("", kept.get(kept.size() - 1));
        value = "1";
        drive(1, 0, 40);
        assertEquals(Turn.ON, signal.turn());
    }

    @Test
    public void bendsAndSmallTurnsAndMissingCoursesTeachNothing() {
        value = "1";
        drive(40, 3, 50);
        value = "0";
        drive(20, 0, 40);
        value = "1";
        drive(3, 13, 30);
        value = "0";
        drive(20, 0, 40);
        drive(6, 15, 30);
        assertTrue("a corner without a signal", kept.isEmpty());
        value = "2";
        for (int i = 0; i < 10; i++) signal.course(bearing += 15, 20, true, now += 1000);
        assertTrue("backwards", kept.isEmpty());
    }

    @Test
    public void blinkingValuesAreOneSignalAndHazardLightsHaveNoSide() {
        for (int i = 0; i < 3; i++) corner("1", false);
        for (int i = 0; i < 3; i++) corner("2", true);
        for (int i = 0; i < 20; i++) {
            value = i % 4 < 2 ? "1" : "0";
            signal.look(now += 250);
            assertEquals(Turn.LEFT, signal.turn());
        }
        value = "0";
        drive(3, 0, 40);
        int before = kept.size();
        for (int i = 0; i < 40; i++) {
            value = i % 4 < 2 ? "1" : "2";
            signal.look(now += 250);
            if (i > 1) assertEquals(Turn.ON, signal.turn());
        }
        value = "2";
        drive(6, -15, 20);
        // Soon after them the lever counts again, but one corner alone changes only what it contradicts.
        value = "0";
        drive(20, 0, 40);
        assertTrue(kept.size() <= before + 1);
    }

    @Test
    public void aValueThatNeverChangesIsNoSignal() {
        TurnSignal other = new TurnSignal(n -> "5", "", kept::add);
        for (int i = 0; i < 100; i++) assertEquals(Turn.NONE, other.look(i * 250L));
        TurnSignal none = new TurnSignal(n -> "", "", kept::add);
        assertEquals(Turn.NONE, none.look(0));
        value = "3";
        drive(100, 0, 40);
        assertEquals(Turn.ON, signal.turn());
        drive(100, 0, 40);
        assertEquals("nobody signals for so long", Turn.NONE, signal.turn());
        signal.stop();
        assertEquals(Turn.NONE, signal.turn());
    }

    @Test
    public void twoValuesForOneSideAreNotBelieved() {
        TurnSides s = TurnSides.of("1=3,2=3,4=-3,x y=3,5=9,6=,=2");
        assertEquals("1=3,2=3,4=-3", s.toString());
        assertEquals(Turn.ON, s.side("1"));
        assertEquals(Turn.LEFT, s.side("4"));
        assertEquals(Turn.ON, s.side("9"));
        assertEquals("", TurnSides.of(null).toString());
    }

    @Test
    public void attentionIsOnlyAHint() {
        assertSame(Attention.NONE, Attention.of(Turn.NONE, false));
        Attention left = Attention.of(Turn.LEFT, false);
        assertTrue(left.urgent(Place.LEFT));
        assertFalse(left.urgent(Place.RIGHT));
        Attention both = Attention.of(Turn.ON, true);
        assertTrue(both.urgent(Place.LEFT) && both.urgent(Place.RIGHT) && both.urgent(Place.REAR));
        assertEquals(Attention.URGENT_MS, left.wanted(Place.LEFT, 600));
        assertEquals(100, left.wanted(Place.LEFT, 100));
        assertEquals("others wait no longer than usual", 600, left.wanted(Place.RIGHT, 600));
        assertEquals(left, Attention.of(Turn.LEFT, false));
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
