/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Asks the part of Android that shows sticks and cards, inside of the chosen folder only. Reads only. Thread of the recorder. */
final class ChosenDocs implements TreeShelf.Docs {
    private static final String[] COLUMNS = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE};

    private final ContentResolver resolver;
    private final Uri tree;

    ChosenDocs(ContentResolver resolver, Uri tree) {
        this.resolver = resolver;
        this.tree = tree;
    }

    @Override
    public String top() {
        return DocumentsContract.getTreeDocumentId(tree);
    }

    @Override
    public boolean children(String folder, Child each) {
        Uri list = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder);
        try (Cursor c = resolver.query(list, COLUMNS, null, null, null)) {
            if (c == null) return false;
            while (c.moveToNext()) {
                each.is(c.getString(0), c.getString(1), Document.MIME_TYPE_DIR.equals(c.getString(2)),
                        c.isNull(3) ? 0 : c.getLong(3));
            }
            return true;
        } catch (RuntimeException e) {
            return false; // The stick is out, or the permission was taken back.
        }
    }

    @Override
    public Shelf.Video open(String id) throws IOException {
        ParcelFileDescriptor file;
        try {
            file = resolver.openFileDescriptor(DocumentsContract.buildDocumentUriUsingTree(tree, id), "r");
        } catch (RuntimeException e) {
            throw new IOException("chosen folder", e);
        }
        if (file == null) throw new FileNotFoundException("chosen folder");
        FileInputStream in = new FileInputStream(file.getFileDescriptor());
        return new Shelf.Video() {
            @Override
            public int read(byte[] to, int at, int count) throws IOException {
                return in.read(to, at, count);
            }

            @Override
            public void seek(long at) throws IOException {
                in.getChannel().position(at);
            }

            @Override
            public long length() throws IOException {
                return in.getChannel().size();
            }

            @Override
            public void close() throws IOException {
                // First the file itself, because Android ends an app that keeps one open on a stick that is taken out.
                file.close();
                in.close();
            }
        };
    }
}
