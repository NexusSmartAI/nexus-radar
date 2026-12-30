/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The drawn things: their texts can be read, and they fit into the frames that are made for them. */
public class ShapeTest {
    private float x;
    private float y;

    private final Outline size = new Outline() {
        @Override
        public void move(float x1, float y1) {
            line(x1, y1);
        }

        @Override
        public void line(float x1, float y1) {
            x = Math.max(x, Math.abs(x1));
            y = Math.max(y, Math.abs(y1));
        }

        @Override
        public void curve(float x1, float y1, float x2, float y2, float x3, float y3) {
            line(x3, y3);
        }

        @Override
        public void close() {
        }
    };

    @Test
    public void everyShapeCanBeReadAndHasTheSizeOfItsFrame() {
        for (Shape s : Shape.values()) {
            x = y = 0;
            Outline.read(s.path, size);
            assertTrue(s + " is " + x + " by " + y, x <= 80 && y > 0 && y <= 185);
        }
    }

    @Test
    public void otherLettersAreAMistake() {
        assertThrows(IllegalArgumentException.class, () -> Outline.read("M 0 0 Q 1 1 2 2", size));
        x = 0;
        Outline.read(" M 1,2 L 3 , 4 Z ", size);
        assertEquals(3, x, 0);
    }
}
