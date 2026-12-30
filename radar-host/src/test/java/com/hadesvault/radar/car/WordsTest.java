/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.lang.reflect.Proxy;

public class WordsTest {
    /** Each letter is half as wide as it is high. */
    private final Pen pen = (Pen) Proxy.newProxyInstance(Pen.class.getClassLoader(), new Class<?>[]{Pen.class},
            (p, m, a) -> m.getName().equals("textWidth") ? ((String) a[0]).length() * (Float) a[1] / 2 : null);
    private final Words words = new Words();

    private String fit(String text, String brief, float room, int most) {
        words.fit(pen, text, brief, room, 20, 10, most);
        assertTrue("fits", words.width <= room + 0.1f && words.size >= 10);
        return words.count == 1 ? words.lines[0] : words.lines[0] + "|" + words.lines[1];
    }

    @Test
    public void smallerThenTwoLinesThenBriefThenCut() {
        assertEquals("Person, rear", fit("Person, rear", "Person", 200, 2));
        assertEquals(20, words.size, 0);
        assertEquals("Person, rear", fit("Person, rear", "Person", 80, 2));
        assertTrue(words.size < 20);
        assertEquals("Careful: Person,|rear side", fit("Careful: Person, rear side", "Person", 90, 2));
        assertEquals("Person", fit("Careful: Person, rear side", "Person", 90, 1));
        assertEquals("Pers\u2026", fit("Careful: Person", "Person", 25, 2));
    }
}
