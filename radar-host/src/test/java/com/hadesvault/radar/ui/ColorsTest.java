/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;

/** Every text of the pages can be read on every area it may stand on, dark and light. */
public class ColorsTest {
    private static final String[] TEXTS = {"text", "text_dim", "accent", "warning", "danger"};
    private static final String[] GROUNDS = {"background", "surface", "raised", "chosen"};

    private static Map<String, Integer> colors(String folder) throws Exception {
        File f = new File("src/main/res/" + folder + "/colors.xml");
        if (!f.exists()) f = new File("radar-host/" + f.getPath());
        NodeList all = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).getElementsByTagName("color");
        Map<String, Integer> out = new HashMap<>();
        for (int i = 0; i < all.getLength(); i++) {
            out.put(((Element) all.item(i)).getAttribute("name"), Integer.parseInt(all.item(i).getTextContent().substring(1), 16));
        }
        return out;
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

    @Test
    public void allTextsCanBeRead() throws Exception {
        assertEquals("the rule itself", 21, contrast(0, 0xFFFFFF), 0.01);
        for (String look : new String[]{"values", "values-night"}) {
            Map<String, Integer> c = colors(look);
            for (String text : TEXTS) {
                for (String ground : GROUNDS) {
                    double k = contrast(c.get(text), c.get(ground));
                    assertTrue(look + ": " + text + " on " + ground + " has " + k, k >= 4.5);
                }
            }
            assertTrue(look, contrast(c.get("on_accent"), c.get("accent")) >= 4.5);
        }
    }
}
