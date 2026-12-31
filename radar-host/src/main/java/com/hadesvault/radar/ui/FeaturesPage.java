/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.RadarSettings;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.feature.FeatureStatus;
import com.hadesvault.radar.core.feature.Reason;
import com.hadesvault.radar.core.source.Place;

import java.util.EnumMap;
import java.util.Map;

/** Every feature with its switch, what it needs, and what it really does now. */
final class FeaturesPage extends Page {
    private final Map<FeatureId, Rows.Row> rows = new EnumMap<>(FeatureId.class);
    private final Map<FeatureId, FeatureStatus> last = new EnumMap<>(FeatureId.class);
    private TextView works;
    private TextView worksNot;
    private TextView speed;
    private TextView cameras;

    FeaturesPage(MainActivity a) {
        super(a);
    }

    @Override
    View create() {
        RadarSettings o = a.radar().settings();
        LinearLayout l = Look.column(a);
        Look.add(l, Look.title(a, R.string.features_title));
        LinearLayout lists = new LinearLayout(a);
        lists.setOrientation(a.landscape() ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        works = list(lists, Look.title(a, R.string.features_work), true);
        worksNot = list(lists, Look.title(a, R.string.features_work_not), false);
        Look.add(l, lists);
        Look.add(l, Look.text(a, a.getText(R.string.features_text), Look.SMALL, R.color.text_dim));
        speed = Look.add(l, Look.button(a, R.drawable.ui_ic_speed, R.string.speed_allow, false,
                () -> a.ask(MainActivity.LOCATION)));
        cameras = Look.add(l, Look.button(a, R.drawable.ui_ic_cameras, R.string.main_set_up, false,
                () -> a.open(MainActivity.CAMERAS)));
        for (FeatureId f : FeatureId.values()) {
            Switch end = Rows.toggle(a, o.isOn(f));
            Rows.Row row = new Rows.Row(a, R.drawable.ui_ic_state_stopped, a.getText(Names.of(f)), end, () -> {
                o.setOn(f, !o.isOn(f));
                end.setChecked(o.isOn(f));
                a.radar().save();
            });
            rows.put(f, Look.add(l, row));
        }
        return Look.scroll(l);
    }

    /** One of the two short lists at the top. @return its lines */
    private TextView list(LinearLayout to, TextView head, boolean first) {
        LinearLayout card = Look.column(a);
        card.setBackground(Look.area(a, R.color.surface));
        head.setTextColor(Look.color(first ? R.color.text : R.color.text_dim));
        Look.add(card, head);
        TextView lines = Look.add(card, Look.text(a, "", Look.TEXT, first ? R.color.text : R.color.text_dim));
        boolean beside = to.getOrientation() == LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(beside ? 0 : ViewGroup.LayoutParams.MATCH_PARENT,
                beside ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT, beside ? 1 : 0);
        if (!first && beside) lp.leftMargin = Look.dp(a, Look.GAP);
        else if (!first) lp.topMargin = Look.dp(a, Look.GAP);
        to.addView(card, lp);
        return lines;
    }

    /** One feature in each line; the reasons stand below, at each feature. */
    private String lines(RadarState s, boolean working) {
        StringBuilder out = new StringBuilder();
        for (FeatureId f : FeatureId.values()) {
            FeatureStatus status = s.features.get(f);
            if (FeatureSum.works(status) != working) continue;
            String name = a.getString(Names.of(f));
            if (out.length() > 0) out.append('\n');
            out.append(FeatureSum.group(status) != FeatureSum.Group.PARTLY ? name
                    : a.getString(R.string.features_only, name, Names.places(a, status.watched)));
        }
        return out.length() > 0 ? out.toString() : a.getString(R.string.features_none);
    }

    @Override
    void show(RadarState s) {
        Look.set(works, lines(s, true));
        Look.set(worksNot, lines(s, false));
        Look.visible(speed, FeatureSum.any(s.features.values(), Reason.NO_SPEED) && !mayUseSpeed());
        Look.visible(cameras, FeatureSum.any(s.features.values(), FeatureSum.Group.NEEDS_SETUP));
        for (Map.Entry<FeatureId, Rows.Row> e : rows.entrySet()) {
            FeatureStatus status = s.features.get(e.getKey());
            FeatureStatus old = last.put(e.getKey(), status);
            if (status.equals(old)) continue;
            Rows.Row row = e.getValue();
            row.detail(Names.of(a, status) + '\n' + needs(e.getKey()));
            switch (FeatureSum.group(status)) {
                case WORKING: row.icon(R.drawable.ui_ic_state_working, R.color.accent); break;
                case WAITING: row.icon(R.drawable.ui_ic_state_waiting, R.color.text_dim); break;
                case PARTLY: case NEEDS_SETUP: row.icon(R.drawable.ui_ic_state_set_up, R.color.warning); break;
                case NOT_POSSIBLE: row.icon(R.drawable.ui_ic_state_not_possible, R.color.text_dim); break;
                default: row.icon(R.drawable.ui_ic_state_stopped, R.color.text_dim);
            }
        }
    }

    private boolean mayUseSpeed() {
        return a.may(MainActivity.LOCATION[1]);
    }

    /** "Views: front, rear. Up to 15 km/h. Needs object detection." */
    private String needs(FeatureId f) {
        StringBuilder views = new StringBuilder();
        for (Place p : Place.values()) {
            if (f.uses(p)) views.append(views.length() == 0 ? "" : ", ").append(a.getString(Names.of(p)));
        }
        String range;
        switch (FeatureSum.range(f)) {
            case STANDING: range = a.getString(R.string.range_standing); break;
            case UP_TO: range = a.getString(R.string.range_up_to, f.maxKmh); break;
            case FROM: range = a.getString(R.string.range_from, f.minKmh); break;
            default: range = a.getString(R.string.range_any);
        }
        return a.getString(R.string.feature_needs, views, range,
                a.getString(f.model ? R.string.needs_model : R.string.needs_plain));
    }
}
