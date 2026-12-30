/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * What Android tells about all cameras: whether another app uses one, and whether the camera service has crashed after we
 * opened one. Then all cameras are "in use" at once and free again a moment later. No Android here; one lock.
 */
final class CameraWatch {
    /** A crash and the new start of the camera service take less than this. */
    static final long CRASH_MS = 1000;
    /** So long after our closing a crash can still come from us, and Android can still call our camera busy. */
    static final long OWN_MS = 4000;
    private static final long NEVER = Long.MIN_VALUE / 2;

    private final Set<String> all = new HashSet<>();
    private final Set<String> busy = new HashSet<>();
    /** Ours: open now, or closed at this time. */
    private final Map<String, Long> own = new HashMap<>();
    private String host;
    private long allBusyMs = NEVER;
    private long usedMs = NEVER;
    private boolean crashed;

    synchronized void opening(String id, long now) {
        own.put(id, Long.MAX_VALUE);
        usedMs = now;
    }

    synchronized void closed(String id, long now) {
        if (own.containsKey(id)) own.put(id, now);
        usedMs = now;
    }

    /** The camera that the app around Radar shows itself, or null. */
    synchronized void host(String id) {
        host = id;
    }

    synchronized void busy(String id, long now) {
        all.add(id);
        busy.add(id);
        // One camera alone shows nothing: it is our own.
        if (all.size() > 1 && busy.size() == all.size()) allBusyMs = now;
    }

    /** @return true when the camera service has just crashed, once for each time */
    synchronized boolean free(String id, long now) {
        all.add(id);
        busy.remove(id);
        if (own.containsKey(id) && own.get(id) != Long.MAX_VALUE) own.remove(id);
        if (!busy.isEmpty() || now - allBusyMs > CRASH_MS || !ours(now)) return false;
        allBusyMs = NEVER;
        crashed = true;
        return true;
    }

    private boolean ours(long now) {
        return own.containsValue(Long.MAX_VALUE) || now - usedMs <= OWN_MS;
    }

    synchronized boolean crashed() {
        return crashed;
    }

    /** Another app uses any camera of the player now. */
    synchronized boolean others(long now) {
        for (String id : busy) {
            if (id.equals(host)) continue;
            Long mine = own.get(id);
            if (mine == null || mine != Long.MAX_VALUE && now - mine > OWN_MS) return true;
        }
        return false;
    }
}
