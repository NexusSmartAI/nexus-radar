/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.host.R;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;

import javax.xml.parsers.DocumentBuilderFactory;

/** Every text of the pages can be read on every area it may stand on, in all three themes. */
public class ColorsTest {
    private static final int[] TEXTS = {R.color.text, R.color.text_dim, R.color.accent, R.color.warning, R.color.danger};
    private static final int[] GROUNDS = {Skin.GROUND, Skin.TILE, Skin.WELL};

    private static NodeList read(String name, String tag) throws Exception {
        File f = new File("src/main/res/values/" + name);
        if (!f.exists()) f = new File("radar-host/" + f.getPath());
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).getElementsByTagName(tag);
    }

    private static double part(int c) {
        double v = (c & 0xFF) / 255.0;
        return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static double contrast(int a, int b) {
        double x = 0.2126 * part(a >> 16) + 0.7152 * part(a >> 8) + 0.0722 * part(a);
        double y = 0.2126 * part(b >> 16) + 0.7152 * part(b >> 8) + 0.0722 * part(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static int middle(int a, int b) {
        return ((a & 0xFEFEFE) >> 1) + ((b & 0xFEFEFE) >> 1);
    }

    private static void readable(String what, int text, int... grounds) {
        for (int ground : grounds) {
            double k = contrast(text, ground);
            assertTrue(what + " has " + k, k >= 4.5);
        }
    }

    @Test
    public void allTextsCanBeRead() {
        assertEquals("the rule itself", 21, contrast(0, 0xFFFFFF), 0.01);
        for (Skin s : Skin.values()) {
            for (int i = 0; i < TEXTS.length; i++) {
                String what = s + ": text " + i;
                for (int ground : GROUNDS) readable(what + " on " + ground, s.color(TEXTS[i]), s.gradient(ground));
                readable(what, s.color(TEXTS[i]), s.color(R.color.background), s.color(R.color.surface));
            }
            // A key has its word in one of these two; an accent colour is there only for a sign with a word below it.
            readable(s + ": key", s.color(R.color.text), s.gradient(Skin.RAISED));
            readable(s + ": key", s.color(R.color.text_dim), s.gradient(Skin.RAISED));
            readable(s + ": chosen", s.color(R.color.text), s.gradient(Skin.CHOSEN));
            for (int ground : s.gradient(Skin.RAISED)) assertTrue(s + ": sign", contrast(s.color(R.color.accent), ground) >= 3);
            // The word stands in the middle of the gradient.
            int[] main = s.gradient(Skin.MAIN);
            readable(s + ": main key", s.color(R.color.on_accent), middle(main[0], main[1]), main[1]);
        }
    }

    /** Dialogs, switches and the widget are drawn by Android from the resources. */
    @Test
    public void theResourcesHaveTheSameColours() throws Exception {
        NodeList colors = read("colors.xml", "color");
        for (int i = 0; i < colors.getLength(); i++) {
            Element e = (Element) colors.item(i);
            if (e.getAttribute("name").equals("icon_background")) continue;
            int res = R.color.class.getField(e.getAttribute("name")).getInt(null);
            assertEquals(e.getAttribute("name"), e.getTextContent(), hex(Skin.GRAPHITE.color(res)));
        }
        NodeList styles = read("themes.xml", "style");
        int found = 0;
        for (int i = 0; i < styles.getLength(); i++) {
            Element style = (Element) styles.item(i);
            for (Skin s : Skin.values()) {
                if (!style.getAttribute("name").toUpperCase(java.util.Locale.ROOT).endsWith("." + s)) continue;
                found++;
                NodeList items = style.getElementsByTagName("item");
                for (int k = 0; k < items.getLength(); k++) {
                    Element item = (Element) items.item(k);
                    if (item.getAttribute("name").equals("android:colorAccent")) {
                        assertEquals(style.getAttribute("name"), hex(s.color(R.color.accent)), item.getTextContent());
                    }
                }
            }
        }
        assertEquals(6, found);
    }

    private static String hex(int color) {
        return String.format("#%06X", color & 0xFFFFFF);
    }

    @Test
    public void anUnknownNameIsTheFirstTheme() {
        assertEquals(Skin.TEAL, Skin.of("TEAL"));
        assertEquals(Skin.GRAPHITE, Skin.of(null));
        assertEquals(Skin.GRAPHITE, Skin.of("purple"));
    }
}
