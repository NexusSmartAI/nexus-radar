/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.car.Situation;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

public class StatsTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void oneLineHoldsTheMinute() {
        Stats s = new Stats();
        s.begin(1000, 500);
        s.source("recorder");
        s.way("cpu 2 threads 416x416");
        for (int i = 0; i < 1320; i++) s.picture("rec:front");
        for (int i = 1; i <= 300; i++) s.used("rec:front", i, 40_000 - i, true);
        s.used("rec:front", 5, 1, false); // For the movement; the answer belongs to the one before.
        s.answer(80, 40_100);
        s.event("live");
        s.event("a \"b\"\n");
        s.hidden(700);
        Stats.Usage u = new Stats.Usage();
        u.cpuMs = 30_500;
        u.javaKb = 9000;
        u.nativeKb = 40_000;
        u.threads = 31;
        assertEquals("{\"t\":7,\"up\":61,\"ms\":60000,\"source\":\"recorder\",\"age_hidden_max\":700,\"views\":{\"rec:front\":"
                + "{\"pictures_s\":22.0,\"age_ms\":[150,300],\"looks_s\":0.0,\"answer_ms\":[400,400]}},"
                + "\"detector\":{\"way\":\"cpu 2 threads 416x416\",\"run_ms\":[80,80]},\"cpu\":50,\"java_kb\":9000,"
                + "\"native_kb\":40000,\"threads\":31,\"events\":[\"live\",\"a \\\"b\\\" \"]}", s.line(7, 61_000, u));
        String next = s.line(8, 121_000, u);
        assertTrue(next, next.contains("\"views\":{}") && next.contains("\"events\":[]") && next.contains("\"cpu\":0"));
    }

    @Test
    public void manyValuesKeepTheirMiddleAndTheirWorst() {
        Stats s = new Stats();
        s.begin(0, 0);
        for (int i = 0; i < 100_000; i++) s.answer("a", i == 777 ? 5000 : 100 + i % 3, 0, i);
        assertTrue(s.line(0, 1, new Stats.Usage()).contains("\"run_ms\":[101,5000]"));
    }

    /** Where the time goes: see docs/ARCHITECTURE.md for each name. */
    @Test
    public void tellsWhereTheTimeOfALookGoes() {
        Stats s = new Stats();
        s.begin(0, 0);
        s.answer("a", 200, 0, 700);
        s.times("a", 90, 60, 5, 20, 0);
        s.times("a", 110, 80, 15, 30, 640);
        s.times("a", -1, 40, -1, 25, 660);
        s.unwatched("a", 2600);
        s.lost();
        s.situation(Situation.NORMAL, 40_000);
        s.situation(Situation.REVERSING, 250);
        s.situation(Situation.HEAVY_TRAFFIC, 19_750);
        s.decoder(0);
        s.decoder(4);
        s.decoder(1);
        String line = s.line(0, 60_000, new Stats.Usage());
        assertTrue(line, line.contains("\"look_age_ms\":[110,110],\"gap_ms\":[660,660],\"unwatched_s\":3}"));
        assertTrue(line, line.contains("\"wait_ms\":[60,80],\"idle_ms\":[15,15],\"after_ms\":[25,30],\"lost\":1}"));
        assertTrue(line, line.contains("},\"situation_s\":{\"normal\":40,\"heavy_traffic\":20},\"decoder_waiting\":[1,4],"));
        line = s.line(0, 120_000, new Stats.Usage());
        assertFalse("a new minute", line.contains("situation_s") || line.contains("lost") || line.contains("decoder_waiting"));
    }

    @Test
    public void tellsTheCostOfTheLinesOnlyWhenTheyWereLookedFor() {
        Stats s = new Stats();
        s.begin(0, 0);
        assertFalse(s.line(0, 1, new Stats.Usage()).contains("road_ms"));
        s.road(12);
        assertTrue(s.line(0, 1, new Stats.Usage()).contains("},\"road_ms\":[12,12],\"cpu\":"));
    }

    @Test
    public void theFileStaysSmall() throws IOException {
        StatsFile f = new StatsFile(new File(folder.getRoot(), "radar"), 2000);
        for (int i = 0; i < 500; i++) f.add("{\"n\":" + i + "}");
        File file = new File(folder.getRoot(), "radar/stats.jsonl");
        assertTrue(file.length() <= 2000 && file.length() > 900);
        List<String> lines = Files.readAllLines(file.toPath());
        assertEquals("{\"n\":499}", lines.get(lines.size() - 1));
        for (String l : lines) assertTrue(l, l.matches("\\{\"n\":\\d+\\}"));
        assertEquals(1, file.getParentFile().list().length);
    }

    /** The app around Radar runs in another process and says with a file whether it wants the notes. */
    @Test
    public void notesOnlyWhileTheyAreWanted() throws Exception {
        File radar = folder.newFolder("notes");
        StatsFile f = new StatsFile(radar, "unsure.jsonl", 2000, "unsure.on");
        File file = new File(radar, "unsure.jsonl");
        File on = new File(radar, "unsure.on");
        f.add("a");
        assertFalse(file.exists());
        assertTrue(on.createNewFile());
        f.add("b");
        assertTrue(on.delete() && file.delete());
        f.add("c");
        assertFalse("nothing comes back after it was deleted", file.exists());
    }

    /** The recorder, a slow stick and Radar itself can each be the reason for old pictures. */
    @Test
    public void tellsWhoWasLate() {
        Stats s = new Stats();
        s.begin(0, 0);
        assertFalse(s.line(0, 60_000, new Stats.Usage()).contains("\"rec\""));
        for (int i = 0; i < 99; i++) s.recorder.grew(1024 * 600, 100);
        s.recorder.grew(1024 * 600, 12_000);
        s.recorder.grew(1024, -1);
        s.recorder.pictures(44);
        s.recorder.pictures(300);
        s.recorder.pictures(900);
        s.recorder.tooOld();
        s.recorder.read(4);
        s.recorder.read(700);
        s.recorder.scan(30);
        s.recorder.open(9);
        s.recorder.free(5L << 30);
        s.recorder.copied();
        s.recorder.state("running", 47_600);
        s.recorder.state("paused", 12_000);
        String line = s.line(0, 120_000, new Stats.Usage());
        assertTrue(line, line.contains(",\"rec\":{\"kb_s\":1000,\"grow_gap_ms\":[100,100,12000],\"grow_gaps\":[1,1,1,1],\"pts_gap_ms\":[900,1200],"
                + "\"too_old\":1,\"read_ms\":700,\"scan_ms\":30,\"open_ms\":9,\"free_mb\":5120,\"copy\":1,"
                + "\"state_s\":{\"paused\":12,\"running\":48}}"));
        assertFalse(s.line(0, 180_000, new Stats.Usage()).contains("\"rec\""));
    }

    @Test
    public void tellsWhoSaidThatTheCarStands() {
        Stats s = new Stats();
        s.begin(0, 0);
        for (int i = 0; i < 120; i++) s.stands(i < 80, i < 40, 250);
        s.stepFault();
        s.stepFault();
        for (int i = 0; i < 300; i++) s.grey("rec:front", 200);
        Stats.Usage u = new Stats.Usage();
        u.processS = 95;
        String line = s.line(0, 60_000, u);
        assertTrue(line, line.contains(",\"stands_s\":{\"pictures\":20,\"gps\":10},\"step_faults\":2,"));
        assertTrue(line, line.contains("\"grey_s\":5.0") && line.contains(",\"process_s\":95,"));
        assertFalse(s.line(0, 120_000, new Stats.Usage()).contains("stands_s"));
    }
}
