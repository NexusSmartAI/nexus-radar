/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.content.Intent;

/** How a launcher with a built-in Radar opens the pages of Radar. The separate app ignores all of this in an intent. */
public final class RadarPages {
    static final String NIGHT = "night";
    /** Name of the launcher's theme. The pages take the first theme for a name that they do not know. */
    static final String THEME = "theme";
    static final String PAGE = "page";

    private RadarPages() {
    }

    /** As they were left. */
    public static Intent intent(Context c) {
        return new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /**
     * @param night has no meaning any more, all themes are dark; the pages keep the theme that was said last
     * @param setUp true for the cameras, false for the live page
     */
    public static Intent intent(Context c, boolean night, boolean setUp) {
        return intent(c).putExtra(NIGHT, night).putExtra(PAGE, setUp ? MainActivity.CAMERAS : MainActivity.LIVE);
    }

    /** The same for a launcher with several dark themes. @param theme its name, such as "GRAPHITE", "DUSK" or "TEAL"; Radar runs in another process and cannot read it */
    public static Intent intent(Context c, String theme, boolean setUp) {
        return intent(c, true, setUp).putExtra(THEME, theme);
    }
}
