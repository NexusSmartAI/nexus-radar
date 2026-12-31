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
        SvgPen p = new SvgPen();
        d.ground(p, s, state, ring, state.drive.linesMs != CarState.Drive.NO_LINES);
        int[] calls = new int[1];
        d.live(counting(p, calls), s, state, things, ring);
        d.message(p, s, state);
        // The band goes over what reaches into it, as CarPainter does it.
        SvgPen band = new SvgPen();
        d.ground(band, s, state, ring, state.drive.linesMs != CarState.Drive.NO_LINES);
        float[] said = {(int) d.said[0], (int) d.said[1], (int) Math.ceil(d.said[2]), (int) Math.ceil(d.said[3])};
        String part = said[0] + " " + said[1] + " " + (said[2] - said[0]) + " " + (said[3] - said[1]);
        String page = p.page(w, h, 0xFF000000);
        int end = page.lastIndexOf("</svg>");
        String under = band.page(w, h, 0xFF000000);
        String ground = under.substring(under.indexOf("<rect"), under.lastIndexOf("</svg>"));
        Fade over = CarDrawing.over(s);
        String fades = "<linearGradient id=\"over\" gradientUnits=\"userSpaceOnUse\" x1=\"0\" x2=\"0\" y1=\"" + over.y0 + "\" y2=\"" + over.y1
                + "\"><stop stop-color=\"#000\"/><stop offset=\"1\" stop-color=\"#fff\"/></linearGradient><mask id=\"band\" maskUnits=\"userSpaceOnUse\" x=\"0\" y=\""
                + s.bottom + "\" width=\"" + w + "\" height=\"" + (h - s.bottom) + "\"><rect width=\"" + w + "\" height=\"" + h
                + "\" fill=\"url(#over)\"/></mask><g mask=\"url(#band)\">" + ground + "</g>";
        if (CarDrawing.below(s, things)) page = page.substring(0, end) + fades + "<svg x=\"" + said[0] + "\" y=\"" + said[1] + "\" width=\"" + (said[2] - said[0]) + "\" height=\"" + (said[3] - said[1])
                + "\" viewBox=\"" + part + "\">" + ground + "</svg></svg>";
        File folder = new File("build/pictures");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        Files.write(new File(folder, "radar-" + name + ".html").toPath(), page.getBytes(StandardCharsets.UTF_8));
        figures.begin(Coat.of(theme), s.metre);
        System.out.println("LOOK " + name + ": " + things.count + " things, " + calls[0] + " orders, figures " + figures.bytes() / 1024 + " kB, ground "
                + w * h * 4 / 1024 + " kB");
        assertTrue(name + " needs " + calls[0], calls[0] <= 90);
        assertTrue(name + " takes " + figures.bytes(), figures.bytes() <= Figures.MOST_BYTES);
    }

    private void jam() {
        add(Kind.CAR, 0.05, 5.3, Lane.OWN);
        moves(add(Kind.MOTORCYCLE, -1.75, 3, Lane.LEFT), 2.4);
        add(Kind.BUS, -3.6, -0.9, Lane.LEFT);
        add(Kind.THREE_WHEELER, 2.85, 2.75, Lane.RIGHT);
        add(Kind.VAN, 3, -2, Lane.RIGHT);
        add(Kind.THREE_WHEELER, -0.1, -4.45, Lane.OWN);
        add(Kind.MOTORCYCLE, 1.62, -3.2, Lane.RIGHT);
        add(Kind.PERSON, 5.9, 0.75, Lane.ROADSIDE);
        AroundThing t = add(Kind.VEHICLE, 6.1, -3.3, Lane.FAR_RIGHT);
        t.state = AroundThing.State.CARRIED;
        t.ageMs = 300;
        // Two more far ahead, for which there is no room.
        add(Kind.CAR, 0, 11, Lane.OWN);
        add(Kind.CAR, 0.2, 17, Lane.OWN);
        ages[Place.RIGHT.ordinal()] = 1900;
    }

    @Test
    public void jamInAllThemes() throws IOException {
        jam();
        for (Palette p : Palette.values()) picture("jam-" + p.name().toLowerCase(), 520, 392, p.name(), state(CarState.Say.NOTHING, JAM));
        picture("jam-tall", 256, 487, "GRAPHITE", state(CarState.Say.NOTHING, JAM));
        picture("jam-little", 240, 160, "GRAPHITE", state(CarState.Say.NOTHING, JAM));
    }

    @Test
    public void road() throws IOException {
        m.stands = false;
        add(Kind.VAN, 0, 7.1, Lane.OWN);
        moves(add(Kind.MOTORCYCLE, -2.4, 3.9, Lane.LEFT), 14);
        moves(add(Kind.CAR, 3.6, 6.6, Lane.RIGHT), 14).way = Way.ONCOMING;
        moves(add(Kind.TRUCK, 3.75, -2.45, Lane.RIGHT), 14).way = Way.ONCOMING;
        moves(add(Kind.CAR, -3.5, -3, Lane.LEFT), 14);
        rough(add(Kind.VEHICLE, 0.05, -4.95, Lane.OWN), 0.8, 0.35);
        add(Kind.BICYCLE, -5.7, 3.2, Lane.ROADSIDE);
        add(Kind.OBJECT, 6.8, 2.8, Lane.ROADSIDE);
        ages[Place.LEFT.ordinal()] = 2300;
        ages[Place.REAR.ordinal()] = 1400;
        picture("road", 520, 392, "GRAPHITE", state(CarState.Say.NOTHING, ROAD));
    }

    @Test
    public void reversing() throws IOException {
        add(Kind.CAR, 3.1, -3.6, Lane.RIGHT);
        add(Kind.THREE_WHEELER, -3.9, -2.2, Lane.LEFT);
        add(Kind.MOTORCYCLE, 5.7, -0.6, Lane.FAR_RIGHT);
        AroundThing dog = add(Kind.DOG, -2.1, -7.3, Lane.LEFT);
        ages[Place.FRONT.ordinal()] = 1900;
        picture("reverse", 520, 392, "GRAPHITE", state(CarState.Say.NOTHING, BACK));
        m.all.remove(dog);
        AroundThing t = add(Kind.PERSON, -0.75, -5.2, Lane.OWN);
        m.mark(Place.REAR, t, 5, AlertLevel.WARNING);
        picture("reverse-warning", 520, 392, "GRAPHITE", state(Cars.alert(AlertLevel.WARNING, "Careful: Person, rear", "Person, rear"), BACK));
        watch[Place.FRONT.ordinal()] = Watch.NOT;
        picture("reverse-front-off", 520, 392, "GRAPHITE", state(CarState.Say.NOTHING, BACK));
    }

    @Test
    public void warningAndDanger() throws IOException {
        add(Kind.CAR, 0.05, 5.3, Lane.OWN);
        AroundThing t = moves(add(Kind.MOTORCYCLE, -2.75, -0.75, Lane.LEFT), 6);
        add(Kind.CAR, 3.1, 1.3, Lane.RIGHT);
        add(Kind.TRUCK, 6.3, 1.6, Lane.FAR_RIGHT);
        add(Kind.VEHICLE_OR_CYCLE, 0, -4.1, Lane.OWN);
        AroundThing old = add(Kind.VEHICLE, 3.3, -3.7, Lane.RIGHT);
        old.state = AroundThing.State.CARRIED;
        old.ageMs = 300;
        m.mark(Place.LEFT, t, 5, AlertLevel.WARNING);
        ages[Place.RIGHT.ordinal()] = 1400;
        for (Palette p : Palette.values()) {
            picture("warning-" + p.name().toLowerCase(), 520, 392, p.name(),
                    state(Cars.alert(AlertLevel.WARNING, "Careful: Motorcycle, left", "Motorcycle, left"), JAM));
        }
        m.mark(Place.LEFT, t, 5, AlertLevel.DANGER);
        picture("danger", 520, 392, "GRAPHITE", state(Cars.alert(AlertLevel.DANGER, "Danger: Motorcycle, left", "Motorcycle, left"), JAM));
        picture("danger-tall", 256, 487, "GRAPHITE", state(Cars.alert(AlertLevel.DANGER, "Danger: Motorcycle, left", "Motorcycle, left"), JAM));
    }

    @Test
    public void unsureAtNight() throws IOException {
        m.stands = false;
        rough(add(Kind.VEHICLE, 0.3, 5.2, Lane.OWN), 1.1, 0.7);
        rough(add(Kind.OBJECT, 3.3, 3.6, Lane.RIGHT), 0.9, 0.9);
        rough(add(Kind.PERSON, 5.6, -0.8, Lane.ROADSIDE), 0.8, 0.8);
        add(Kind.VEHICLE, -0.15, -4.6, Lane.OWN).state = AroundThing.State.CARRIED;
        watch[0] = watch[1] = watch[3] = Watch.PARTLY;
        watch[2] = Watch.NOT;
        ages[1] = 2700;
        picture("unsure", 520, 392, "GRAPHITE", state(CarState.Say.NOTHING, new CarState.Drive(false, 24, CarState.Drive.NO_LINES)));
        picture("unsure-little", 320, 180, "GRAPHITE", state(CarState.Say.NOTHING, new CarState.Drive(false, 24, CarState.Drive.NO_LINES)));
    }

    @Test
    public void wholeScreen() throws IOException {
        add(Kind.CAR, 0.05, 5.6, Lane.OWN);
        add(Kind.MOTORCYCLE, -1.85, 3.1, Lane.LEFT);
        add(Kind.TRUCK, -3.75, -2.65, Lane.LEFT);
        add(Kind.THREE_WHEELER, 3.1, 3.2, Lane.RIGHT);
        add(Kind.BUS, 7.2, 1.45, Lane.FAR_RIGHT);
        rough(add(Kind.VEHICLE, 0, -4.95, Lane.OWN), 0.8, 0.4);
        // Three more far ahead, for which there is no room.
        for (int i = 0; i < 3; i++) add(Kind.CAR, 0, 11 + 6 * i, Lane.OWN);
        add(Kind.MOTORCYCLE, 1.65, -3.6, Lane.RIGHT);
        add(Kind.BICYCLE, -5.2, 2.9, Lane.FAR_LEFT);
        AroundThing old = add(Kind.VEHICLE, 3.3, -2.2, Lane.RIGHT);
        old.state = AroundThing.State.CARRIED;
        old.ageMs = 300;
        ages[Place.RIGHT.ordinal()] = 2000;
        add(Kind.PERSON, -8.2, 3, Lane.ROADSIDE);
        add(Kind.COW, -10.6, 4.6, Lane.ROADSIDE);
        for (Palette p : Palette.values()) picture("full-" + p.name().toLowerCase(), 1280, 720, p.name(), state(CarState.Say.NOTHING, STANDS));
        for (int[] z : new int[][]{{800, 480}, {1024, 600}, {1280, 800}}) {
            picture("full-" + z[0], z[0], z[1], "GRAPHITE", state(CarState.Say.NOTHING, STANDS));
        }
        picture("message", 520, 392, "GRAPHITE", new CarState(Collections.singletonList(Cars.dark(Place.REAR)),
                Cars.message("Radar has no pictures", "Check the camera of the recorder")));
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
        picture("crowd", 520, 392, "GRAPHITE", state(CarState.Say.NOTHING, JAM));
        picture("crowd-full", 1280, 720, "GRAPHITE", state(CarState.Say.NOTHING, JAM));
    }
}
