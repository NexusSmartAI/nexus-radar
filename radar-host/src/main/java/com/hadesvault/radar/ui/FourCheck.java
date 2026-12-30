/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.host.R;

import java.util.ArrayList;
import java.util.List;

/** One page for four cameras: their live pictures with the usual sides. Two taps swap two of them, one button saves all. */
final class FourCheck implements Inner {
    private final MainActivity a;
    private final CameraProposal proposal;
    private final Runnable leave;
    private final List<PicturePane> panes = new ArrayList<>();
    private LinearLayout grid;
    private TextView use;
    private TextView wait;
    /** The first one of two, or -1. */
    private int chosen = -1;

    /** @param leave closes this and shows the list */
    FourCheck(MainActivity a, CameraProposal proposal, Runnable leave) {
        this.a = a;
        this.proposal = proposal;
        this.leave = leave;
    }

    @Override
    public void open(FrameLayout holder) {
        holder.removeAllViews();
        LinearLayout all = new LinearLayout(a);
        all.setOrientation(a.landscape() ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wide = a.landscape() ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 2)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 2);
        all.addView(grid, wide);
        LinearLayout side = Look.column(a);
        Look.add(side, Look.title(a, R.string.setup_check_title));
        Look.add(side, Look.text(a, a.getText(R.string.setup_four_help), Look.TEXT, R.color.text));
        wait = Look.add(side, Look.text(a, a.getText(R.string.setup_four_wait), Look.TEXT, R.color.warning));
        use = Look.add(side, Look.button(a, 0, R.string.setup_confirm, true, this::save));
        Look.add(side, Look.button(a, R.drawable.ui_ic_back, R.string.back, false, leave));
        Look.fill(all, Look.scroll(side));
        holder.addView(all);
        pictures();
        a.radar().beginSetUp(proposal.four);
        show(a.radar().state());
    }

    @Override
    public void close() {
        for (PicturePane p : panes) a.radar().removeSink(p);
        panes.clear();
        a.radar().endSetUp();
    }

    private void pictures() {
        for (PicturePane p : panes) a.radar().removeSink(p);
        panes.clear();
        grid.removeAllViews();
        LinearLayout row = null;
        for (int i = 0; i < proposal.four.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(a);
                Look.fill(grid, row);
            }
            int index = i;
            SourceConfig c = proposal.four.get(i);
            PicturePane pane = new PicturePane(a, c.id, a.getString(Names.of(c.place)));
            pane.setContentDescription(a.getString(Names.of(c.place)));
            pane.setOnClickListener(v -> tap(index));
            Look.fill(row, pane);
            panes.add(pane);
            a.radar().addSink(pane);
        }
        chosen = -1;
    }

    private void tap(int i) {
        if (chosen < 0) {
            chosen = i;
            panes.get(i).setAlpha(0.5f);
            return;
        }
        if (chosen != i) proposal.swap(chosen, i);
        pictures();
        a.radar().beginSetUp(proposal.four);
        show(a.radar().state());
    }

    private void save() {
        for (SourceConfig c : proposal.four) {
            c.checked = true;
            if (a.radar().settings().put(c)) continue;
            a.say(a.getText(R.string.setup_full));
            return;
        }
        a.radar().save();
        leave.run();
    }

    @Override
    public void show(RadarState s) {
        if (panes.isEmpty()) return;
        boolean live = true;
        for (PicturePane p : panes) p.show(s);
        for (SourceConfig c : proposal.four) {
            SourceView v = s.source(c.id);
            live &= v != null && v.live();
        }
        Look.visible(use, live);
        Look.visible(wait, !live);
    }
}
