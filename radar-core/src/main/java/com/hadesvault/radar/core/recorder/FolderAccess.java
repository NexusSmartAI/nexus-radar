/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.File;

/**
 * The folder of the recorder that the owner has chosen in Android's own page. Android keeps the permission until the app is
 * removed, so nothing is saved here. It belongs to that one stick: another stick, or the same one after it was formatted, must
 * be chosen again. Only for reading. Any thread, any process.
 */
public final class FolderAccess {
    /** The part of Android that shows sticks, cards and the storage of the player. Others, like a cloud, have no live video. */
    private static final String STORAGE = "com.android.externalstorage.documents";
    /** Its name for the storage inside of the player. */
    static final String INSIDE = "primary";

    private FolderAccess() {
    }

    /** Android's own page. It is missing on many players: startActivityForResult() throws then. */
    public static Intent question() {
        return new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
    }

    /** Keeps the answer instead of an older one. @return false when this folder cannot be used */
    public static boolean keep(Context c, Uri folder) {
        if (folder == null || !STORAGE.equals(folder.getAuthority()) || !DocumentsContract.isTreeUri(folder)) return false;
        ContentResolver r = c.getContentResolver();
        try {
            r.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (RuntimeException e) {
            return false;
        }
        for (UriPermission p : r.getPersistedUriPermissions()) {
            if (usable(p) && !p.getUri().equals(folder)) {
                r.releasePersistableUriPermission(p.getUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
        }
        return true;
    }

    /** Forgets the chosen folder. */
    public static void drop(Context c) {
        ContentResolver r = c.getContentResolver();
        for (UriPermission p : r.getPersistedUriPermissions()) {
            if (usable(p)) r.releasePersistableUriPermission(p.getUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
    }

    /** The chosen folder as the owner knows it, or null. */
    public static String name(Context c) {
        Uri folder = find(c);
        return folder == null ? null : name(DocumentsContract.getTreeDocumentId(folder));
    }

    static String name(String id) {
        String below = below(id);
        return INSIDE.equals(volume(id)) ? "/" + below : below.isEmpty() ? volume(id) : volume(id) + "/" + below;
    }

    public static boolean chosen(Context c) {
        return find(c) != null;
    }

    /** @return the chosen folder, or null */
    static Uri find(Context c) {
        try {
            UriPermission newest = null;
            for (UriPermission p : c.getContentResolver().getPersistedUriPermissions()) {
                if (usable(p) && (newest == null || p.getPersistedTime() > newest.getPersistedTime())) newest = p;
            }
            return newest == null ? null : newest.getUri();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static boolean usable(UriPermission p) {
        return p.isReadPermission() && STORAGE.equals(p.getUri().getAuthority()) && DocumentsContract.isTreeUri(p.getUri());
    }

    /**
     * From Android 11 on a list by the path has only files that Android's own index of media knows already. A video that has just
     * begun can be missing there, and that is the reason why somebody chooses a folder. Android's page for folders has all of them.
     */
    static boolean pathShowsAll(int sdk) {
        return sdk < 30;
    }

    /** The stick of a folder, from Android's name for it, like "1A2B-3C4D:DCIM/Camera". */
    static String volume(String id) {
        int colon = id.indexOf(':');
        return colon < 0 ? id : id.substring(0, colon);
    }

    private static String below(String id) {
        int colon = id.indexOf(':');
        return colon < 0 ? "" : id.substring(colon + 1);
    }

    /** Where the folder lies when the player lets it be read by its path. @param inside top folder of the player's storage, or null */
    static File path(String id, File inside) {
        String below = below(id);
        File top = INSIDE.equals(volume(id)) ? inside : new File(Volumes.STORAGE, volume(id));
        if (top == null) return null;
        return below.isEmpty() ? top : new File(top, below);
    }
}
