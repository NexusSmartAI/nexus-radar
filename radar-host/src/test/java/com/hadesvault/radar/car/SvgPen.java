/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import java.util.Locale;
import java.util.function.ToDoubleFunction;
import java.util.function.UnaryOperator;

/** Writes a drawing as SVG, so that the real classes can be looked at on a PC. */
final class SvgPen implements Pen {
    /** A drawing instead of a bitmap. It is cut at its edges in the same way, and says how much memory the bitmap would take. */
    private static final class Part implements Picture {
        final int width, height;
        final String drawn;

        Part(int width, int height, String drawn) {
            this.width = width;
            this.height = height;
            this.drawn = drawn;
        }

        @Override
        public int bytes() {
            return width * height * 4;
        }
    }

    /** How wide a text of size 1 is. This is about right for Roboto; who has the letters can measure them. */
    static ToDoubleFunction<String> letters = s -> s.length() * 0.51;
    private static int ids;
    private boolean bold;
    private final StringBuilder out = new StringBuilder();

    static Picture make(int width, int height, Figures.Drawing drawing) {
        SvgPen p = new SvgPen();
        drawing.draw(p);
        return new Part(width, height, p.out.toString());
    }

    /** The parts of a page, without the page. */
    String parts() {
        return out.toString();
    }

    /**
     * A whole picture, put together as {@link CarPainter} does it.
     *
     * @param live gets the orders of one moment, before they go to the pen
     */
    static SvgPen whole(CarDrawing d, Stage s, CarState state, Things things, Ring ring, UnaryOperator<Pen> live) {
        SvgPen p = new SvgPen();
        d.ground(p, s, state, state.drive.linesMs != CarState.Drive.NO_LINES && s.scale != Stage.Scale.BACK);
        d.live(live.apply(p), s, state, things, ring);
        d.message(p, s, state);
        return p;
    }

    /** A page of this size with all that was drawn. */
    String page(int width, int height, int ground) {
        return "<!doctype html><meta charset=\"utf-8\"><style>html,body{margin:0}svg{display:block}text{font-family:Roboto,Arial}</style>"
                + "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + width + "\" height=\"" + height + "\"><rect width=\"100%\" height=\"100%\""
                + color("fill", ground) + "/>" + out + "</svg>";
    }

    private static String n(double v) {
        return String.format(Locale.ROOT, "%.3f", v);
    }

    private static String color(String key, int argb) {
        return " " + key + "=\"" + String.format("#%06X", argb & 0xFFFFFF) + "\" " + (key.startsWith("stop") ? "stop" : key) + "-opacity=\""
                + n((argb >>> 24) / 255.0) + "\"";
    }

    private static String line(float width) {
        return " stroke-width=\"" + n(width) + "\" stroke-linecap=\"round\" stroke-linejoin=\"round\"";
    }

    private static String look(int color, float width) {
        return width <= 0 ? color("fill", color) : " fill=\"none\"" + color("stroke", color) + line(width);
    }

    private String look(Fade f, float width) {
        String id = "q" + ids++;
        boolean round = f.radius > 0;
        out.append(round ? "<radialGradient" : "<linearGradient").append(" id=\"").append(id).append("\" gradientUnits=\"userSpaceOnUse\"");
        if (round) out.append(" cx=\"").append(n(f.x0)).append("\" cy=\"").append(n(f.y0)).append("\" r=\"").append(n(f.radius)).append("\">");
        else {
            out.append(" x1=\"").append(n(f.x0)).append("\" y1=\"").append(n(f.y0)).append("\" x2=\"").append(n(f.x1)).append("\" y2=\"")
                    .append(n(f.y1)).append("\">");
        }
        for (int i = 0; i < f.at.length; i++) {
            out.append("<stop offset=\"").append(n(f.at[i])).append('"').append(color("stop-color", f.colors[i])).append("/>");
        }
        out.append(round ? "</radialGradient>" : "</linearGradient>");
        String paint = "=\"url(#" + id + ")\"";
        return width <= 0 ? " fill" + paint : " fill=\"none\" stroke" + paint + line(width);
    }

    private void path(String d, String look) {
        out.append("<path d=\"").append(d).append('"').append(look).append("/>\n");
    }

    private static String corners(float[] c) {
        StringBuilder d = new StringBuilder("M");
        for (int i = 0; i < c.length; i += 2) d.append(i == 0 ? " " : " L ").append(n(c[i])).append(' ').append(n(c[i + 1]));
        return d.append(" Z").toString();
    }

    private static String broken(float on, float off) {
        return on > 0 ? " stroke-dasharray=\"" + n(on) + " " + n(off) + "\"" : "";
    }

    @Override
    public void push(float x, float y, float scale, float turn) {
        out.append("<g transform=\"translate(").append(n(x)).append(' ').append(n(y)).append(") rotate(").append(n(turn)).append(") scale(")
                .append(String.format(Locale.ROOT, "%.5f", scale)).append(")\">");
    }

    @Override
    public void pop() {
        out.append("</g>\n");
    }

    @Override
    public void circle(float x, float y, float r, int color, float width) {
        oval(x, y, r, r, color, width);
    }

    @Override
    public void oval(float x, float y, float rx, float ry, int color, float width) {
        out.append("<ellipse cx=\"").append(n(x)).append("\" cy=\"").append(n(y)).append("\" rx=\"").append(n(rx)).append("\" ry=\"").append(n(ry))
                .append('"').append(look(color, width)).append("/>\n");
    }

    @Override
    public void box(float l, float t, float r, float b, float round, int color, float width) {
        out.append("<rect x=\"").append(n(l)).append("\" y=\"").append(n(t)).append("\" width=\"").append(n(r - l)).append("\" height=\"")
                .append(n(b - t)).append("\" rx=\"").append(n(round)).append('"').append(look(color, width)).append("/>\n");
    }

    @Override
    public void area(float[] corners, int color, float width) {
        path(corners(corners), look(color, width));
    }

    @Override
    public void area(float[] corners, Fade f, float width) {
        path(corners(corners), look(f, width));
    }

    @Override
    public void text(String s, float left, float middle, float size, int color) {
        out.append("<text x=\"").append(n(left)).append("\" y=\"").append(n(middle + size * 0.34)).append("\" font-size=\"").append(n(size))
                .append("\" font-weight=\"").append(bold ? 700 : 500).append('"').append(color("fill", color)).append('>').append(s.replace("&", "&amp;").replace("<", "&lt;"))
                .append("</text>\n");
    }

    @Override
    public float textWidth(String s, float size) {
        return (float) letters.applyAsDouble(s) * size;
    }

    @Override
    public void dashes(float[] corners, int color, float width, float on, float off) {
        path(corners(corners), look(color, width) + broken(on, off));
    }

    @Override
    public void masked(Fade f, Figures.Drawing drawing) {
        String fill = look(f, 0);
        String id = "q" + ids++;
        out.append("<mask id=\"").append(id).append("\" style=\"mask-type:alpha\" maskUnits=\"userSpaceOnUse\"").append(ALL).append("><rect").append(ALL)
                .append(fill).append("/></mask><g mask=\"url(#").append(id).append(")\">");
        drawing.draw(this);
        out.append("</g>\n");
    }

    private static final String ALL = " x=\"-3000\" y=\"-3000\" width=\"9000\" height=\"9000\"";

    @Override
    public void bold(boolean on) {
        bold = on;
    }

    @Override
    public void picture(Picture p, float left, float top, float tone, int ground, float strength) {
        pulled(p, new float[]{1, 0, 0, 1, left, top}, tone, ground, strength);
    }

    @Override
    public void pulled(Picture p, float[] m, float tone, int ground, float strength) {
        Part part = (Part) p;
        String filter = "";
        if (tone < 1) {
            String id = "q" + ids++;
            out.append("<filter id=\"").append(id).append("\" x=\"0\" y=\"0\" width=\"1\" height=\"1\" color-interpolation-filters=\"sRGB\"><feComponentTransfer>");
            for (int i = 0; i < 3; i++) {
                out.append("<feFunc").append("RGB".charAt(i)).append(" type=\"linear\" slope=\"").append(n(tone)).append("\" intercept=\"")
                        .append(n((ground >> 16 - 8 * i & 255) / 255.0 * (1 - tone))).append("\"/>");
            }
            out.append("</feComponentTransfer></filter>");
            filter = " filter=\"url(#" + id + ")\"";
        }
        out.append("<g transform=\"matrix(");
        for (int i = 0; i < 6; i++) out.append(i == 0 ? "" : " ").append(String.format(Locale.ROOT, "%.5f", m[i]));
        out.append(")\" opacity=\"").append(n(strength)).append('"').append(filter).append("><svg width=\"").append(part.width).append("\" height=\"")
                .append(part.height).append("\">").append(part.drawn).append("</svg></g>\n");
    }
}
