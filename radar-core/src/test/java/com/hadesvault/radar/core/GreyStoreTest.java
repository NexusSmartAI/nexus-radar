/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GreyStoreTest {
    private final GreyStore<Object> store = new GreyStore<>(Object::new);

    @Test
    public void onePictureHasOneOwner() {
        Object a = store.fill(1000);
        assertNull("another source fills it", store.fill(1001));
        assertTrue(store.hand(a));
        assertFalse("the worker has it, however long it takes", store.idle(1_000_000));
        assertNull(store.fill(1_000_000));
        store.free(a);
        assertTrue(store.idle(1_000_001));
        assertSame("no new memory", a, store.fill(1_000_001));
    }

    @Test
    public void aSourceThatHangsLosesIt() {
        Object a = store.fill(1000);
        assertFalse(store.idle(1000 + LookStore.STUCK_MS));
        Object b = store.fill(1001 + LookStore.STUCK_MS);
        assertNotSame(a, b);
        assertFalse("too late", store.hand(a));
        store.free(a);
        assertFalse("it belongs to the other one now", store.idle(1002 + LookStore.STUCK_MS));
        assertTrue(store.hand(b));
        store.free(b);
        assertTrue(store.idle(1002 + LookStore.STUCK_MS));
    }
}
