/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

import static com.hadesvault.radar.core.layout.DrawnVideo.cell;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.layout.DrawnVideo.Cell;
import com.hadesvault.radar.core.layout.DrawnVideo.Way;

import org.junit.Test;

/** With drawn streets only. What it does with real recordings is written in the notes of the version. */
public class LayoutFinderTest {
    private static final int W = 960, H = 540;

    private static LayoutFinder look(DrawnVideo v) {
        LayoutFinder f = new LayoutFinder();
        for (int i = 0; i < 6; i++) f.add(v.draw(i, 0));
        return f;
    }

    private static Layout find(int w, int h, Cell... cells) {
        return look(new DrawnVideo(w, h, cells)).find();
    }

    private static Cell[] grid(int columns, int rows, boolean round) {
        Layout l = Layout.grid(columns, rows);
        Cell[] out = new Cell[l.views.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = new Cell(l.views.get(i), Way.OUT, i + 1);
            out[i].round = round;
        }
        return out;
    }

    @Test
    public void findsEveryGridWithAndWithoutDarkCorners() {
        for (boolean round : new boolean[]{false, true}) {
            for (int[] g : new int[][]{{1, 1}, {2, 1}, {1, 2}, {2, 2}, {3, 1}, {1, 3}, {4, 1}, {3, 2}}) {
                Layout l = find(W, H, grid(g[0], g[1], round));
                String name = g[0] + "x" + g[1] + (round ? " round " : " ") + l;
                assertEquals(name, Layout.grid(g[0], g[1]).views, l.views);
                assertTrue(name, l.isSure());
                assertTrue(name, l.empty.isEmpty());
            }
        }
    }

    @Test
    public void findsViewsOfDifferentSizes() {
        Layout l = find(W, H, cell(0, 0, 12, 6, Way.OUT, 1), cell(0, 6, 6, 12, Way.OUT, 2), cell(6, 6, 12, 12, Way.OUT, 3));
        assertEquals("[0,0-12,6, 0,6-6,12, 6,6-12,12]", l.views.toString());
        assertTrue(l.isSure());
        l = find(W, H, cell(0, 0, 8, 12, Way.OUT, 1), cell(8, 0, 12, 4, Way.OUT, 2), cell(8, 4, 12, 8, Way.OUT, 3),
                cell(8, 8, 12, 12, Way.OUT, 4));
        assertEquals("[0,0-8,12, 8,0-12,4, 8,4-12,8, 8,8-12,12]", l.views.toString());
        assertTrue(l.isSure());
    }

    /** Much black between the circles hides a part of the joins: found, but the user is asked. */
    @Test
    public void circlesInTallViewsAreFoundButNotForSure() {
        Cell[] c = grid(3, 1, false);
        for (Cell one : c) one.circle();
        Layout l = find(W, H, c);
        assertEquals(Layout.grid(3, 1).views, l.views);
        assertFalse(l.isSure());
    }

    /** The study failed here as long as a join was tested as a whole. */
    @Test
    public void aBlackQuarterIsAPlaceWithoutACamera() {
        for (int black = 0; black < 4; black++) {
            for (boolean round : new boolean[]{false, true}) {
                Cell[] c = grid(2, 2, round);
                c[black].black = true;
                Layout l = find(W, H, c);
                String name = black + " " + round + " " + l;
                assertEquals(name, 3, l.views.size());
                assertEquals(name, c[black].part, l.empty.get(0));
                assertEquals(name, 1, l.empty.size());
                assertTrue(name, l.isSure());
            }
        }
    }

    /** The upper half of a night can be black. Without a sharp edge it must not count as an empty place for sure. */
    @Test
    public void theNightSkyIsNoEmptyPlace() {
        DrawnVideo v = new DrawnVideo(W, H, cell(0, 0, 12, 12, Way.OUT, 1));
        LayoutFinder f = new LayoutFinder();
        for (int i = 0; i < 6; i++) {
            v.draw(i, 0);
            f.add(new Luma() {
                @Override
                public int width() {
                    return W;
                }

                @Override
                public int height() {
                    return H;
                }

                @Override
                public void row(int y, byte[] out) {
                    v.row(y, out);
                    // The light of the lamps grows from the horizon down.
                    float light = Math.max(0, Math.min(1, (y - 0.5f * H) / (0.2f * H)));
                    for (int x = 0; x < W; x++) out[x] = (byte) (16 + ((out[x] & 0xFF) - 16) * light);
                }
            });
        }
        assertFalse(f.find() + "", f.find().isSure());
    }

    @Test
    public void whileTheCarStandsItIsNeverSure() {
        Cell pole = cell(0, 0, 6, 12, Way.STILL, 1);
        Layout l = find(W, H, pole, cell(6, 0, 12, 12, Way.STILL, 2));
        assertEquals(2, l.views.size());
        assertFalse(l.isSure());
    }

    @Test
    public void inTheDarkThereIsNoAnswer() {
        DrawnVideo v = new DrawnVideo(W, H, grid(2, 2, false));
        v.dark = true;
        LayoutFinder f = look(v);
        assertTrue(f.dark());
        assertNull(f.find());
        assertNull(new LayoutFinder().find());
    }

    @Test
    public void aRoundPictureShowsAVeryWideLens() {
        LayoutFinder f = look(new DrawnVideo(W, H, cell(0, 0, 6, 6, Way.OUT, 1).round(), cell(6, 0, 12, 6, Way.OUT, 2)));
        assertTrue(f.roundPicture(new ViewPart(0, 0, 6, 6)));
        assertFalse(f.roundPicture(new ViewPart(6, 0, 12, 6)));
        assertFalse("nothing is there", f.roundPicture(new ViewPart(0, 6, 6, 12)));
    }

    @Test
    public void edgesAreExactInEverySize() {
        for (int size : new int[]{1920, 1280, 720, 2560}) {
            assertEquals(size / 2, ViewPart.edge(500, size));
            assertEquals(size / 3, ViewPart.edge(333, size));
            assertEquals(size * 2 / 3, ViewPart.edge(667, size));
            assertEquals(size, ViewPart.edge(1000, size));
            assertEquals(0, ViewPart.edge(0, size));
        }
        assertEquals("what the user has drawn himself", 192, ViewPart.edge(100, 1920));
    }

    /** Such pictures are not known here, so it must not say "one view" with certainty. */
    @Test
    public void aSmallPictureInABigOneIsNeverOverlookedForSure() {
        for (int size = 3; size <= 5; size++) {
            for (int left : new int[]{0, 12 - size}) {
                DrawnVideo v = new DrawnVideo(W, H, cell(0, 0, 12, 12, Way.OUT, 1), cell(left, 0, left + size, size, Way.IN, 2));
                Layout l = look(v).find();
                assertFalse(size + " at " + left + ": " + l, l.isSure());
            }
        }
    }

    @Test
    public void viewsOfUnusualSizesAreNeverMissedForSure() {
        for (boolean round : new boolean[]{false, true}) {
            for (int at : new int[]{3, 7, 9}) {
                Cell a = cell(0, 0, at, 12, Way.OUT, 1), b = cell(at, 0, 12, 12, Way.OUT, 2);
                a.round = b.round = round;
                Layout l = find(W, H, a, b);
                assertFalse(at + " " + round + " " + l, l.isSure());
                a = cell(0, 0, 12, at, Way.OUT, 1);
                b = cell(0, at, 12, 12, Way.OUT, 2);
                a.round = b.round = round;
                l = find(W, H, a, b);
                assertFalse("rows " + at + " " + round + " " + l, l.isSure());
            }
        }
    }

    /** Some recorders draw a wide bright line between the views. */
    @Test
    public void aWideLineBetweenTwoViewsIsNeverOverlookedForSure() {
        for (int wide : new int[]{8, 12, 20}) {
            DrawnVideo v = new DrawnVideo(W, H, grid(2, 1, false));
            LayoutFinder f = new LayoutFinder();
            for (int i = 0; i < 6; i++) {
                v.draw(i, 0);
                f.add(new Luma() {
                    @Override
                    public int width() {
                        return W;
                    }

                    @Override
                    public int height() {
                        return H;
                    }

                    @Override
                    public void row(int y, byte[] out) {
                        v.row(y, out);
                        java.util.Arrays.fill(out, W / 2 - wide / 2, W / 2 + wide / 2, (byte) 220);
                    }
                });
            }
            Layout l = f.find();
            assertTrue(wide + " " + l, l.views.size() == 2 || !l.isSure());
        }
    }
}
