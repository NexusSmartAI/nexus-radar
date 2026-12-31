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

    private final Watchers watchers = new Watchers(() -> own, Runnable::run, on -> muted = !on, () -> changes++);

    /** The other side, as Android hands it over. */
    private static final class Ear extends IRadarPanelEvents.Default {
        final List<String> heard = new ArrayList<>();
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
        }

        @Override
        public void onSound(boolean on) {
            heard.add(on ? "sound" : "mute");
        }
    }

    private void tell(int level, long now) {
        watchers.tell(level == 0 ? 0 : RadarContract.SIDE_LEFT, level, level == 0 ? "" : "Vehicle", !muted, now);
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
