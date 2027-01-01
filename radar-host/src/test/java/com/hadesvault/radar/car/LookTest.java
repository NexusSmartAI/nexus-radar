/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.around.AroundThing;
import com.hadesvault.radar.core.around.Lane;
import com.hadesvault.radar.core.around.Way;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The pictures that the owner has chosen, by the real classes, and what they cost. Open build/pictures/radar-*.html to look at them. */
public class LookTest {
    private static final long NOW = 100_000;
    private static final CarState.Drive JAM = new CarState.Drive(false, 6, NOW), ROAD = new CarState.Drive(false, 60, NOW),
            BACK = new CarState.Drive(true, 3, CarState.Drive.NO_LINES), STANDS = new CarState.Drive(false, 0, NOW);
    private final Metres m = new Metres();
    private final Watch[] watch = {Watch.YES, Watch.YES, Watch.YES, Watch.YES};
    private final long[] ages = {200, 1100, 500, 900};

    private AroundThing add(Kind k, double x, double y, Lane lane) {
        return m.add(k, x, y, lane);
    }

    /** Its place is not sure by so many metres. */
    private void rough(AroundThing t, double along, double aside) {
        t.exact = false;
        t.errorAlong = (float) along;
        t.errorAside = (float) aside;
    }

    private AroundThing moves(AroundThing t, double speed) {
        t.speed = (float) speed;
        return t;
    }

    private CarState state(CarState.Say say, CarState.Drive drive) {
        List<CarState.Camera> all = new ArrayList<>();
        for (Place p : CarState.SIDES) {
            int i = p.ordinal();
            all.add(new CarState.Camera("rec:" + p, p, true, watch[i], m.scenes[i], false, m.levels[i], false, true, NOW - ages[i]));
        }
        return new CarState(all, say, null, m, NOW, drive);
    }

    /** Counts the orders of one frame. */
    private static Pen counting(Pen p, int[] count) {
        return (Pen) Proxy.newProxyInstance(Pen.class.getClassLoader(), new Class<?>[]{Pen.class}, (o, method, args) -> {
            String name = method.getName();
            if (!name.equals("push") && !name.equals("pop") && !name.equals("textWidth")) count[0]++;
            return method.invoke(p, args);
        });
    }

    private void picture(String name, int w, int h, String theme, CarState state) throws IOException {
        Stage s = new Stage(w, h, 18, true, new Stage.Choice().of(state.drive.back, state.drive.kmh, 0));
        Figures figures = new Figures(SvgPen::make, Runnable::run, () -> { });
        CarDrawing d = new CarDrawing(CarDrawingTest.TEXTS, figures);
        d.theme(theme);
        Placed things = new Placed();
        things.update(state, s, NOW - 2000);
        things.update(state, s, NOW);
        Ring ring = new Ring();
        ring.update(state, NOW);
        int[] calls = new int[1];
        String page = SvgPen.whole(d, s, state, things, ring, p -> counting(p, calls)).page(w, h, 0xFF000000);
        File folder = new File("build/pictures");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        Files.write(new File(folder, "radar-" + name + ".html").toPath(), page.getBytes(StandardCharsets.UTF_8));
        figures.begin(Palette.of(theme), s);
        System.out.println("LOOK " + name + ": " + things.count + " things, " + calls[0] + " orders, figures " + figures.bytes() / 1024 + " kB, ground "
                + w * h * 4 / 1024 + " kB");
        assertTrue(name + " needs " + calls[0], calls[0] <= 90);
        // What one surface may take of the small memory of a player, which has 128 MB for everything.
        assertTrue(name + " takes " + figures.bytes(), figures.bytes() + w * h * 4 <= 12 << 20);
    }

    private void traffic() {
        add(Kind.BUS, -3.5, 7.1, Lane.LEFT);
        add(Kind.CAR, 0.05, 10.6, Lane.OWN);
        add(Kind.THREE_WHEELER, 3.3, 8.6, Lane.RIGHT);
        add(Kind.CAR, -0.1, -6.2, Lane.OWN);
        add(Kind.OBJECT, 5.5, 5.2, Lane.ROADSIDE);
        AroundThing t = add(Kind.VEHICLE, -3.3, -4, Lane.LEFT);
        t.state = AroundThing.State.CARRIED;
        t.ageMs = 300;
    }

    @Test
    public void calm() throws IOException {
        traffic();
        add(Kind.MOTORCYCLE, 2.9, -2.6, Lane.RIGHT);
        everywhere("calm", state(CarState.Say.NOTHING, JAM));
    }

    /** In all themes on the home screen, and on all sizes. */
    private void everywhere(String name, CarState state) throws IOException {
        for (Palette p : Palette.values()) picture(name + "-" + p.name().toLowerCase(), 720, 488, p.name(), state);
        for (int[] z : new int[][]{{1280, 720}, {520, 392}, {360, 240}, {240, 160}, {256, 487}}) picture(name + "-" + z[0], z[0], z[1], "GRAPHITE", state);
    }

    private void alert(String name, Kind k, double x, double y, Lane lane, Place side, AlertLevel level, CarState.Drive drive) throws IOException {
        AroundThing t = add(k, x, y, lane);
        m.mark(side, t, 5, level);
        String what = k == Kind.PERSON ? "Person" : k == Kind.MOTORCYCLE ? "Motorcycle" : k == Kind.THREE_WHEELER ? "Three-wheeler" : "Car";
        String brief = what + ", " + side.name().toLowerCase();
        everywhere(name, state(Cars.alert(level, (level == AlertLevel.DANGER ? "Danger: " : "Careful: ") + brief, brief), drive));
    }

    @Test
    public void carefulInFront() throws IOException {
        traffic();
        add(Kind.DOG, -5.2, 0.4, Lane.ROADSIDE);
        add(Kind.MOTORCYCLE, 2.4, 5.2, Lane.RIGHT);
        alert("careful-front", Kind.PERSON, 1.6, 4.6, Lane.OWN, Place.FRONT, AlertLevel.WARNING, JAM);
    }

    @Test
    public void dangerInFront() throws IOException {
        traffic();
        alert("danger-front", Kind.PERSON, 0.2, 3.9, Lane.OWN, Place.FRONT, AlertLevel.DANGER, JAM);
    }

    @Test
    public void dangerAtTheLeft() throws IOException {
        add(Kind.CAR, 0.05, 7, Lane.OWN);
        add(Kind.CAR, 3.3, 2, Lane.RIGHT);
        alert("danger-left", Kind.THREE_WHEELER, -2.9, 0.6, Lane.LEFT, Place.LEFT, AlertLevel.DANGER, JAM);
    }

    @Test
    public void dangerAtTheRight() throws IOException {
        traffic();
        add(Kind.PERSON, 5.4, 6.6, Lane.ROADSIDE);
        alert("danger-right", Kind.MOTORCYCLE, 3, -0.9, Lane.RIGHT, Place.RIGHT, AlertLevel.DANGER, JAM);
    }

    @Test
    public void dangerBehind() throws IOException {
        add(Kind.BUS, -3.5, 7.1, Lane.LEFT);
        add(Kind.CAR, 0.05, 10.6, Lane.OWN);
        add(Kind.MOTORCYCLE, 2.9, -1, Lane.RIGHT);
        alert("danger-rear", Kind.CAR, 0, -5.4, Lane.OWN, Place.REAR, AlertLevel.DANGER, JAM);
    }

    @Test
    public void reversing() throws IOException {
        add(Kind.CAR, 3.1, -5.6, Lane.RIGHT);
        add(Kind.THREE_WHEELER, -3.9, -3.2, Lane.LEFT);
        add(Kind.MOTORCYCLE, 4.9, 0.6, Lane.FAR_RIGHT);
        AroundThing dog = add(Kind.DOG, -2.1, -8.3, Lane.LEFT);
        everywhere("reverse", state(CarState.Say.NOTHING, BACK));
        m.all.remove(dog);
        alert("reverse-careful", Kind.PERSON, -0.75, -5.2, Lane.OWN, Place.REAR, AlertLevel.WARNING, BACK);
    }

    @Test
    public void notWatched() throws IOException {
        traffic();
        AroundThing car = add(Kind.VEHICLE, 3.3, -4.2, Lane.RIGHT);
        car.state = AroundThing.State.CARRIED;
        watch[Place.REAR.ordinal()] = watch[Place.LEFT.ordinal()] = Watch.NOT;
        everywhere("off", state(CarState.Say.NOTHING, JAM));
        watch[Place.FRONT.ordinal()] = Watch.PARTLY;
        watch[Place.RIGHT.ordinal()] = Watch.STARTING;
        everywhere("off-more", state(CarState.Say.NOTHING, STANDS));
    }

    /** Close together, and much of it only roughly known. */
    @Test
    public void jam() throws IOException {
        add(Kind.CAR, 0.05, 5.3, Lane.OWN);
        moves(add(Kind.MOTORCYCLE, -1.75, 3, Lane.LEFT), 2.4);
        add(Kind.BUS, -3.6, -0.9, Lane.LEFT);
        add(Kind.THREE_WHEELER, 2.85, 2.75, Lane.RIGHT);
        rough(add(Kind.VAN, 3, -2, Lane.RIGHT), 0.8, 0.5);
        add(Kind.THREE_WHEELER, -0.1, -4.45, Lane.OWN);
        add(Kind.MOTORCYCLE, 1.62, -3.2, Lane.RIGHT);
        add(Kind.PERSON, 5.9, 0.75, Lane.ROADSIDE);
        add(Kind.CAR, 0, 11, Lane.OWN);
        ages[Place.RIGHT.ordinal()] = 1900;
        everywhere("jam", state(CarState.Say.NOTHING, JAM));
    }

    /** Ends that nobody has seen, and two that are across. */
    @Test
    public void openAndAcross() throws IOException {
        m.stands = false;
        add(Kind.BUS, -3.5, 3, Lane.LEFT).openFront = true;
        add(Kind.TRUCK, 3.5, -3, Lane.RIGHT).openRear = true;
        AroundThing t = add(Kind.CAR, 0.6, 9, Lane.OWN);
        t.across = true;
        t.heading = 90;
        t = add(Kind.MOTORCYCLE, 3.6, 6.5, Lane.RIGHT);
        t.across = true;
        t.heading = -90;
        everywhere("open", state(CarState.Say.NOTHING, ROAD));
    }

    @Test
    public void wordsOfAllKinds() throws IOException {
        m.levels[Place.REAR.ordinal()] = AlertLevel.WARNING;
        everywhere("long", state(Cars.alert(AlertLevel.WARNING, "Careful: Something moved near the car, rear", "Something moved near the car, rear"), JAM));
        m.levels[Place.REAR.ordinal()] = AlertLevel.DANGER;
        everywhere("longer", state(Cars.alert(AlertLevel.DANGER, "Danger: Closing in fast on what is ahead, front", "Closing in fast on what is ahead, front"), JAM));
        m.levels[Place.REAR.ordinal()] = AlertLevel.NOTICE;
        everywhere("notice", state(Cars.alert(AlertLevel.NOTICE, "Seen: Three-wheeler, right", "Three-wheeler, right"), JAM));
        everywhere("message", new CarState(Collections.singletonList(Cars.dark(Place.REAR)), Cars.message("Radar has no pictures", "Check the camera of the recorder")));
    }

    /** As many as Radar can hold: the dearest frame. */
    @Test
    public void aFullStreetStaysCheap() throws IOException {
        Kind[] kinds = {Kind.CAR, Kind.BUS, Kind.MOTORCYCLE, Kind.THREE_WHEELER, Kind.TRUCK, Kind.PERSON, Kind.VAN};
        for (int i = 0; i < 36; i++) {
            double x = i * 37 % 17 - 8;
            double y = i * 23 % 29 - 14;
            add(kinds[i % kinds.length], x, y, Math.abs(x) < 1.8 ? Lane.OWN : Math.abs(x) > 5 ? x < 0 ? Lane.FAR_LEFT : Lane.FAR_RIGHT : x < 0 ? Lane.LEFT
                    : Lane.RIGHT).exact = i % 3 > 0;
        }
        everywhere("crowd", state(CarState.Say.NOTHING, JAM));
    }
}
