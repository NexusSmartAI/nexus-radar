/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.hadesvault.radar.core.layout.FrameLuma;
import com.hadesvault.radar.core.layout.Layout;
import com.hadesvault.radar.core.layout.LayoutChoice;
import com.hadesvault.radar.core.layout.LayoutSession;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The set-up of an unknown recorder: follows any video that grows, looks how its picture is divided and shows it to the user,
 * who has the last word. It opens no camera and writes nothing. Radar has to give up its sources before, because a second
 * decoder can be too much for a player; the first pictures come only after its threads have ended. Main thread only, except where it is said.
 */
public final class LayoutLook {
    public interface Listener {
        /** The state, the progress or the answer has changed. */
        void onChange();

        /** Thread of the recorder: the whole picture, valid only during the call. */
        void onPicture(RawFrame whole);
    }

    private final RecorderLink link;
    private final LayoutSession session = new LayoutSession();
    private final BooleanSupplier forward;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SourceConfig all = SourceConfig.recorder(Place.FRONT);
    /** For the thread of the recorder; each new one gets its own. */
    private volatile ViewFrame whole;
    private SourceState state = SourceState.OPENING;
    private boolean closed;

    /**
     * @param series  {@link RecorderLink#ANY}, or one of {@link #cameras} when there are several
     * @param forward the car surely drives forward now; asked from the thread of the recorder
     */
    public LayoutLook(Context context, String series, BooleanSupplier forward, Listener listener) {
        this.forward = forward;
        this.listener = listener;
        all.laid = true;
        all.partLeft = all.partTop = 0;
        all.partRight = all.partBottom = 1000;
        link = new RecorderLink(context, series, true, new RecorderLink.Listener() {
            @Override
            public void onBegin() {
                whole = new ViewFrame(all);
            }

            @Override
            public void onRecorder(SourceState now) {
                state = now;
                LayoutLook.this.listener.onChange();
            }

            @Override
            public void onPicture(RecorderPicture picture) {
                look(picture);
            }

            @Override
            public void onEvent(String what) {
            }
        });
    }

    public void open() {
        link.open();
    }

    public void close() {
        closed = true;
        link.close();
    }

    /** Thread of the recorder. */
    private void look(RecorderPicture picture) {
        ViewFrame whole = this.whole;
        if (picture.over()) return;
        whole.set(picture, false);
        try {
            session.video(link.series());
            long now = SystemClock.elapsedRealtime();
            if (session.wants(now)) {
                session.picture(new FrameLuma(whole), now, forward.getAsBoolean());
                main.post(() -> {
                    if (!closed) listener.onChange();
                });
            }
            listener.onPicture(whole);
        } finally {
            whole.set(null, false);
        }
    }

    /** Whether there is a video at all. */
    public SourceState state() {
        return state;
    }

    /** The videos that are looked at now, see {@link SourceConfig#series}; "" before the first one. Any thread. */
    public String series() {
        return link.series();
    }

    /** The video has the name and the folder of the first player, whose four views are known and measured. */
    public boolean usual() {
        return link.usual();
    }

    /** With {@link SourceState#UNAVAILABLE}: why the video cannot be used, or null. */
    public VideoKind refused() {
        return link.refused();
    }

    /** More than one: the recorder writes a video for each camera, and each of them needs its own look. */
    public List<String> cameras() {
        return link.cameras();
    }

    /** How far it is, and whether it was sure. Any thread. */
    public LayoutSession session() {
        return session;
    }

    /** What the user sees first, or null; no view counts before he has said its side. */
    public LayoutChoice proposal() {
        return hint(session.proposal());
    }

    /** The user has said how the picture is divided. */
    public LayoutChoice divided(int columns, int rows) {
        return hint(session.divided(columns, rows));
    }

    /** The same with borders that need not lie evenly. */
    public LayoutChoice divided(Layout layout) {
        return hint(session.divided(layout));
    }

    /** With one view in each video the name can tell which side it is. */
    private LayoutChoice hint(LayoutChoice c) {
        if (c == null || c.views.size() != 1) return c;
        Place p = AnyName.place(c.series());
        if (p != null) c.hint(c.views.get(0), p);
        return c;
    }

    /**
     * Several cameras write videos whose names do not differ. Then nobody can tell later which video shows which side, so
     * nothing can be confirmed.
     */
    public boolean alike() {
        return link.alike();
    }

    /** What the user has said yes to, for the settings; nothing when the cameras cannot be told apart. */
    public List<SourceConfig> confirmed(LayoutChoice c) {
        return alike() ? Collections.emptyList() : c.confirmed();
    }
}
