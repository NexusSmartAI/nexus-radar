/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.IBinder;
import android.os.RemoteException;

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.Watched;
import com.hadesvault.radar.client.IRadarPanelEvents;
import com.hadesvault.radar.client.RadarContract;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

public class WatchersTest {
    private boolean own = true;
    private boolean muted;
    private int changes;
    private Sides sides = Sides.UNKNOWN;

    private final Watchers watchers = new Watchers(() -> own, Runnable::run, on -> muted = !on, () -> changes++);

    /** The other side, as Android hands it over. */
    private static final class Ear extends IRadarPanelEvents.Default {
        final List<String> heard = new ArrayList<>();
        /** Apart, because it is repeated also without a warning. */
        final List<String> watched = new ArrayList<>();
        /** Both together. */
        final List<String> all = new ArrayList<>();
        IBinder.DeathRecipient death;
        boolean dead;
        private final IBinder binder = (IBinder) Proxy.newProxyInstance(IBinder.class.getClassLoader(), new Class<?>[]{IBinder.class},
                (self, method, args) -> {
                    switch (method.getName()) {
                        case "equals": return self == args[0];
                        case "hashCode": return System.identityHashCode(self);
                        case "linkToDeath":
                            if (dead) throw new RemoteException();
                            death = (IBinder.DeathRecipient) args[0];
                            return null;
                        case "unlinkToDeath":
                            death = null;
                            return true;
                        default: return null;
                    }
                });

        @Override
        public IBinder asBinder() {
            return binder;
        }

        @Override
        public void onWarning(int side, int level, String text) throws RemoteException {
            if (dead) throw new RemoteException();
            heard.add(side + "/" + level + "/" + text);
            all.add("warning");
        }

        @Override
        public void onWatched(int front, int rear, int left, int right) throws RemoteException {
            if (dead) throw new RemoteException();
            watched.add(front + "," + rear + "," + left + "," + right);
            all.add("watched");
        }

        @Override
        public void onSound(boolean on) {
            heard.add(on ? "sound" : "mute");
        }
    }

    private void tell(int level, long now) {
        watchers.tell(sides, level == 0 ? 0 : RadarContract.SIDE_LEFT, level, level == 0 ? "" : "Vehicle", !muted, now);
    }

    @Test
    public void anotherAppGetsNothingAndChangesNothing() {
        Ear ear = new Ear();
        own = false;
        watchers.watch(ear);
        watchers.sound(false);
        assertTrue(watchers.none());
        assertFalse(muted);
        tell(2, 1000);
        assertEquals("[]", ear.heard.toString());
        own = true;
        watchers.watch(ear);
        own = false;
        watchers.unwatch(ear);
        assertFalse("nor can it end the watch of the launcher", watchers.none());
    }

    @Test
    public void aWarningIsRepeatedEachSecondUntilItEnds() {
        Ear ear = new Ear();
        watchers.watch(ear);
        tell(0, 0);
        tell(0, 5000);
        assertEquals("[sound, 0/0/]", ear.heard.toString());
        ear.heard.clear();
        tell(2, 10_000);
        tell(2, 10_300);
        tell(2, 11_000);
        tell(3, 11_100);
        tell(0, 11_200);
        tell(0, 13_000);
        assertEquals("[3/2/Vehicle, 3/2/Vehicle, 3/3/Vehicle, 0/0/]", ear.heard.toString());
    }

    private static Sides sides(Watch front, Watch rear, Watch left, Watch right) {
        Watched w = new Watched();
        w.add(Place.FRONT, true, front);
        w.add(Place.REAR, true, rear);
        w.add(Place.LEFT, true, left);
        w.add(Place.RIGHT, true, right);
        return Sides.of(w);
    }

    @Test
    public void theWatchedSidesComeAtOnceAtEachChangeAndEachSecond() {
        Ear ear = new Ear();
        watchers.watch(ear);
        tell(0, 0);
        tell(0, 5000);
        assertEquals("a stopped Radar says it once", "[0,0,0,0]", ear.watched.toString());
        ear.watched.clear();
        sides = sides(Watch.YES, Watch.PARTLY, Watch.STARTING, Watch.NOT);
        tell(0, 10_000);
        tell(0, 10_300);
        tell(0, 11_000);
        sides = sides(Watch.YES, Watch.YES, Watch.STARTING, Watch.NOT);
        tell(0, 11_100);
        sides = Sides.UNKNOWN;
        tell(0, 11_200);
        tell(0, 13_000);
        assertEquals("[3,2,1,4, 3,2,1,4, 3,3,1,4, 0,0,0,0]", ear.watched.toString());
        Ear late = new Ear();
        sides = sides(Watch.YES, Watch.YES, Watch.YES, Watch.YES);
        tell(0, 14_000);
        watchers.watch(late);
        tell(0, 14_100);
        assertEquals("a new one does not wait for a change", "[3,3,3,3]", late.watched.toString());
    }

    @Test
    public void theSidesComeBeforeTheWarning() {
        Ear ear = new Ear();
        watchers.watch(ear);
        sides = sides(Watch.NOT, Watch.NOT, Watch.YES, Watch.NOT);
        tell(2, 0);
        assertEquals("[watched, warning]", ear.all.toString());
    }

    /** As in Radar's own picture. */
    @Test
    public void aViewFromAboveCountsForTheSidesWithoutACameraOfTheirOwn() {
        Watched w = new Watched();
        w.add(Place.TOP, true, Watch.YES);
        w.add(Place.REAR, false, Watch.NOT);
        w.add(Place.INSIDE, true, Watch.YES);
        assertEquals("3,4,3,3", Sides.of(w).toString());
        assertEquals("4,4,4,4", Sides.of(new Watched()).toString());
        assertTrue(Sides.of(new Watched()).known());
        assertFalse(Sides.UNKNOWN.known());
    }

    @Test
    public void theSoundIsSavedByRadarAndToldToAll() {
        Ear one = new Ear();
        Ear two = new Ear();
        watchers.watch(one);
        watchers.watch(two);
        tell(0, 0);
        watchers.sound(false);
        assertTrue(muted);
        tell(0, 100);
        assertEquals("[sound, 0/0/, mute]", one.heard.toString());
        assertEquals(one.heard, two.heard);
    }

    @Test
    public void whoDiesOrLeavesIsForgotten() {
        Ear ear = new Ear();
        watchers.watch(ear);
        watchers.watch(ear);
        assertEquals("the same one only once", 1, changes);
        ear.death.binderDied();
        assertTrue(watchers.none());
        watchers.watch(ear);
        watchers.unwatch(ear);
        assertTrue(watchers.none());
        assertEquals("not linked any more", null, ear.death);
        assertEquals(4, changes);

        watchers.watch(ear);
        ear.dead = true;
        tell(2, 0);
        assertTrue("its death had not been told yet", watchers.none());
        watchers.watch(ear);
        assertTrue(watchers.none());
    }

    @Test
    public void afterTheEndOfTheServiceNothingHappens() {
        Ear ear = new Ear();
        watchers.watch(ear);
        watchers.end();
        assertTrue(watchers.none());
        watchers.watch(ear);
        watchers.sound(false);
        assertTrue(watchers.none());
        assertFalse(muted);
    }

    @Test
    public void thereAreNeverManyOfThem() {
        List<Ear> ears = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ears.add(new Ear());
            watchers.watch(ears.get(i));
        }
        tell(1, 0);
        int heard = 0;
        for (Ear e : ears) heard += e.heard.isEmpty() ? 0 : 1;
        assertEquals(Watchers.MOST, heard);
        assertFalse("the newest one hears", ears.get(9).heard.isEmpty());
    }

    @Test
    public void onlyTheFourSidesHaveAName() {
        assertEquals(1, Watchers.side(Place.FRONT));
        assertEquals(2, Watchers.side(Place.REAR));
        assertEquals(3, Watchers.side(Place.LEFT));
        assertEquals(4, Watchers.side(Place.RIGHT));
        assertEquals(0, Watchers.side(Place.TOP));
        assertEquals(0, Watchers.side(Place.INSIDE));
        assertEquals(0, Watchers.side(null));
    }
}
