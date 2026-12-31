/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.Names;
import com.hadesvault.radar.Watch;
import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.MemoryCare;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.road.RoadWatch;
import com.hadesvault.radar.core.source.Geometry;
import com.hadesvault.radar.core.source.PictureSink;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;

import java.nio.ShortBuffer;
import java.util.function.IntConsumer;

/**
 * One view as a live picture, with a box around each found thing. The picture is read out only while this pane is a sink, on
 * the thread of the source, into one of two bitmaps; the other one is on the screen, and the graphics chip brings it to its
 * size. New memory only when the size changes. A picture that is not live is covered, never left standing.
 */
@SuppressLint("ViewConstructor")
final class LivePane extends FrameLayout implements PictureSink {
    /** Time between two pictures: about 11 in a second from the recorder; 4 for a small one to choose from. */
    static final long LARGE_MS = 80, SMALL_MS = 250;
    /** From this age on the picture is called late. */
    static final long LATE_MS = 500;
    /** Another view needs a moment until its first picture. */
    private static final long WAIT_MS = 500;

    private final boolean large;
    private final BoxPainter painter;
    private final LanePainter lanes;
    /** Null when this view has no lines of the lane, or must not show them now. */
    private RoadWatch road;
    private final BoxPlaces places = new BoxPlaces();
    private final TextView cover;
    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint border = new Paint();
    private final Paint plate = new Paint();
    private final Paint dim = new Paint();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect target = new Rect();
    /** Of the corners; 0 when the picture fills the screen. */
    private float radius;
    /** Called with 1 or -1. */
    private IntConsumer swipe;
    private float downX;
    private float downY;
    private AlertLevel level = AlertLevel.NONE;
    private boolean chosen;
    private Place place;
    private Watch watch;
    private String label = "";
    private String lateLabel = "";
    private float labelWidth;
    private float lateWidth;
    private long sinceMs;

    private volatile String sourceId = "";
    /** Width in the high and height in the low half; written by the main thread. */
    private volatile long room;
    private volatile boolean closed;

    /** Only one source writes; for a moment two can call after another view was chosen. The main thread never waits here. */
    private final Object writing = new Object();
    /** While it is false the source owns what follows, while it is true the main thread does. */
    private volatile boolean fresh;
    private Bitmap back;
    private String backId;
    private long backMs;
    private int backW;
    private int backH;
    // Thread of the source, inside of writing.
    private final ReadPlan pace;
    private short[] points = {};
    private ShortBuffer pointsBuffer;
    private int[] wide = {};
    // Main thread.
    private Bitmap front;
    private boolean has;
    private long frontMs;
    private int frontW;
    private int frontH;
    /** The picture on the screen is called late. */
    private boolean saysLate;

    LivePane(Context c, boolean large) {
        super(c);
        this.large = large;
        setWillNotDraw(false);
        setBackgroundColor(Look.color(R.color.surface));
        painter = new BoxPainter(c, large);
        lanes = large ? new LanePainter(c) : null;
        pace = new ReadPlan(large ? LARGE_MS : SMALL_MS);
        cover = Look.text(c, "", large ? Look.TEXT : Look.SMALL, R.color.text);
        cover.setGravity(Gravity.CENTER);
        cover.setBackgroundColor(Look.color(R.color.surface));
        addView(cover, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        border.setStyle(Paint.Style.STROKE);
        plate.setColor(Marks.PLATE);
        dim.setColor(0xA6101416);
        text.setTextSize(Look.sp(c, large ? Look.TEXT : Look.SMALL));
        text.setColor(Marks.color(AlertLevel.NONE));
    }

    /** Shows this view from now on; the old picture is gone at once. */
    void watch(SourceConfig source) {
        if (source.id.equals(sourceId)) return;
        sourceId = source.id;
        has = false;
        road = null;
        places.clear();
        sinceMs = SystemClock.elapsedRealtime();
        place = source.place;
        lateLabel = getContext().getString(R.string.live_late, Names.begin(getContext().getString(Names.of(place))));
        lateWidth = text.measureText(lateLabel);
        watch = null;
        label(Watch.YES);
        invalidate();
    }

    /** The place, and also that nobody looks at this picture: a live picture without boxes must not look like an empty street. */
    private void label(Watch now) {
        if (now == watch) return;
        watch = now;
        Context c = getContext();
        label = now == Watch.YES ? Names.begin(c.getString(Names.of(place))) : Names.side(c, place, now);
        labelWidth = text.measureText(label);
        setContentDescription(label);
        invalidate();
    }

    String watched() {
        return sourceId;
    }

    void onSwipe(IntConsumer to) {
        swipe = to;
    }

    /** Round corners, for a picture among others. */
    void round() {
        radius = Look.dp(getContext(), 12);
        border.setAntiAlias(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        setClipToOutline(true);
    }

    /** Marks a small picture as the one that is shown large. */
    void choose(boolean on) {
        if (chosen == on) return;
        chosen = on;
        setSelected(on);
        invalidate();
    }

    /** Nothing is read out any more, also when a last picture is on its way. */
    void close() {
        closed = true;
    }

    void show(RadarState state) {
        long now = SystemClock.elapsedRealtime();
        SourceView s = state.source(sourceId);
        boolean live = s != null && s.live();
        boolean picture = has || pending();
        boolean old = has && !pending() && now - frontMs > BoxPlaces.LATE_MS;
        boolean covered = !live || old || !picture && now - sinceMs > WAIT_MS;
        label(s == null ? Watch.NOT : Watch.of(live, s.banner));
        // The reason stands on the page of the cameras.
        if (covered) Look.set(cover, watch == Watch.YES ? getContext().getString(R.string.live_wait, label) : label);
        int seen = covered ? VISIBLE : INVISIBLE;
        if (cover.getVisibility() != seen) {
            cover.setVisibility(seen);
            invalidate();
        }
        // When no new picture comes, nothing else would draw the word "late" before the cover comes.
        if (!covered && has && late(now - frontMs) != saysLate) invalidate();
        if (live && s.banner.live()) {
            if (places.take(s.scene)) invalidate();
        } else if (places.scene().count > 0) {
            places.clear();
            invalidate();
        }
        road = large && live ? s.road : null;
        // Also around a covered picture: a lost camera is an alert of its own.
        AlertLevel next = sourceId.equals(state.alert.sourceId) ? state.alert.level : AlertLevel.NONE;
        if (next != level) {
            level = next;
            invalidate();
        }
    }

    static boolean late(long ageMs) {
        return ageMs > LATE_MS;
    }

    private boolean pending() {
        return fresh && sourceId.equals(backId);
    }

    // --- Thread of the source

    @Override
    public boolean last() {
        return large;
    }

    @Override
    public void onPicture(String id, RawFrame frame) {
        long space = room;
        if (closed || space == 0 || !id.equals(sourceId)) return;
        long now = SystemClock.elapsedRealtime();
        synchronized (writing) {
            // The last one is not drawn yet: the screen is slower than the pictures.
            if (fresh || !id.equals(sourceId) || !pace.due(now)) return;
            long size = ReadPlan.size(frame.width(), frame.height(), (int) (space >> 32) / MemoryCare.part(), (int) space / MemoryCare.part());
            if (size == 0) return;
            read(frame, (int) (size >> 32), (int) size);
            backId = id;
            backMs = frame.takenMs() > 0 ? frame.takenMs() : now;
            backW = frame.width();
            backH = frame.height();
            fresh = true;
            pace.done(now, SystemClock.elapsedRealtime());
        }
        postInvalidate();
    }

    private void read(RawFrame frame, int w, int h) {
        if (points.length != w * h) {
            points = new short[w * h];
            pointsBuffer = ShortBuffer.wrap(points);
        }
        if (back == null || back.getWidth() != w || back.getHeight() != h) {
            back = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        }
        if (!frame.rgb565(points, w, h)) {
            if (wide.length != w * h) wide = new int[w * h];
            frame.argb(wide, w, h);
            for (int i = 0; i < wide.length; i++) {
                int p = wide[i];
                points[i] = (short) (p >> 8 & 0xF800 | p >> 5 & 0x7E0 | p >> 3 & 0x1F);
            }
        }
        pointsBuffer.rewind();
        back.copyPixelsFromBuffer(pointsBuffer);
    }

    // --- Drawing

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        room = (long) w << 32 | h;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (fresh) {
            if (sourceId.equals(backId)) {
                Bitmap b = front;
                front = back;
                back = b;
                frontMs = backMs;
                frontW = backW;
                frontH = backH;
                has = true;
            }
            fresh = false;
        }
        long age = SystemClock.elapsedRealtime() - frontMs;
        if (!has || age > BoxPlaces.LATE_MS || cover.getVisibility() == VISIBLE) return;
        long fit = Geometry.fit(frontW, frontH, getWidth(), getHeight());
        int w = (int) (fit >> 32);
        int h = (int) fit;
        int x = (getWidth() - w) / 2;
        int y = (getHeight() - h) / 2;
        target.set(x, y, x + w, y + h);
        c.drawBitmap(front, null, target, smooth);
        // Among the small ones it is seen at a glance which picture nobody looks at. The large one the driver may still want to see.
        if (!large && watch == Watch.NOT) c.drawRect(target, dim);
        boolean late = saysLate = late(age);
        float pad = text.getTextSize() * 0.4f;
        // Inside of the widest border, so that it does not jump when an alert comes.
        float in = large ? Look.dp(getContext(), OverlayView.border(AlertLevel.DANGER)) : 0;
        float right = in + (late ? lateWidth : labelWidth) + 2 * pad;
        float bottom = in + text.getTextSize() * 1.5f;
        c.save();
        c.translate(x, y);
        c.clipRect(0, 0, w, h);
        if (road != null && !late) lanes.draw(c, road, frontMs, w, h);
        painter.keepFree(right, bottom, border(level));
        painter.draw(c, places, frontMs, w, h);
        c.drawRect(in, in, right, bottom, plate);
        c.drawText(late ? lateLabel : label, in + pad, in + text.getTextSize() * 1.1f, text);
        c.restore();
    }

    private float border(AlertLevel of) {
        return Look.dp(getContext(), OverlayView.border(of)) * (large ? 1 : 0.5f);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        float width = border(level);
        int color = Marks.color(level);
        if (width == 0 && chosen) {
            width = Look.dp(getContext(), 3);
            color = Look.color(R.color.accent);
        }
        if (width == 0) return;
        border.setColor(color);
        border.setStrokeWidth(width);
        float r = Math.max(0, radius - width / 2);
        canvas.drawRoundRect(width / 2, width / 2, getWidth() - width / 2, getHeight() - width / 2, r, r, border);
    }

    // --- Touch

    /** A finger that goes to the left brings the next view, like turning a page. @return 1, -1, or 0 for no swipe */
    static int swiped(float dx, float dy, float least) {
        if (Math.abs(dx) < least || Math.abs(dx) < 2 * Math.abs(dy)) return 0;
        return dx < 0 ? 1 : -1;
    }

    @Override
    @SuppressLint("ClickableViewAccessibility") // Everything that is no swipe goes on to the usual click.
    public boolean onTouchEvent(MotionEvent e) {
        if (swipe != null && e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
        } else if (swipe != null && e.getActionMasked() == MotionEvent.ACTION_UP) {
            int step = swiped(e.getX() - downX, e.getY() - downY, Look.dp(getContext(), 60));
            if (step != 0) {
                e.setAction(MotionEvent.ACTION_CANCEL);
                super.onTouchEvent(e);
                swipe.accept(step);
                return true;
            }
        }
        return super.onTouchEvent(e);
    }
}
