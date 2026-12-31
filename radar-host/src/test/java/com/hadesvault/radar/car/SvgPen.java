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
     * A whole picture, put together as {@link CarPainter} does it: the ground, what is on it, and over what reaches into the band
     * the ground once more.
     *
     * @param live gets the orders of one moment, before they go to the pen
     */
    static SvgPen whole(CarDrawing d, Stage s, CarState state, Things things, Ring ring, UnaryOperator<Pen> live) {
        boolean lines = state.drive.linesMs != CarState.Drive.NO_LINES && s.scale != Stage.Scale.BACK;
        SvgPen p = new SvgPen();
        d.ground(p, s, state, ring, lines);
        String ground = p.parts();
        d.live(live.apply(p), s, state, things, ring);
        if (CarDrawing.below(s, things)) p.band(d, s, ground);
        d.message(p, s, state);
        return p;
    }

    private void band(CarDrawing d, Stage s, String ground) {
        Fade over = CarDrawing.over(s);
        String id = "q" + ids++;
        out.append("<linearGradient id=\"").append(id).append("f\" gradientUnits=\"userSpaceOnUse\" x1=\"0\" x2=\"0\" y1=\"").append(n(over.y0))
                .append("\" y2=\"").append(n(over.y1)).append("\"><stop stop-color=\"#000\"/><stop offset=\"1\" stop-color=\"#fff\"/></linearGradient>")
                .append("<mask id=\"").append(id).append("\" maskUnits=\"userSpaceOnUse\" x=\"0\" y=\"").append(n(s.bottom)).append("\" width=\"")
                .append(s.width).append("\" height=\"").append(n(s.height - s.bottom)).append("\"><rect width=\"").append(s.width)
                .append("\" height=\"").append(s.height).append("\" fill=\"url(#").append(id).append("f)\"/></mask><g mask=\"url(#").append(id)
                .append(")\">").append(ground).append("</g>");
        int l = (int) d.said[0];
        int t = (int) d.said[1];
        int w = (int) Math.ceil(d.said[2]) - l;
        int h = (int) Math.ceil(d.said[3]) - t;
        if (w <= 0 || h <= 0) return;
        String box = "\" width=\"" + w + "\" height=\"" + h + "\"";
        out.append("<svg x=\"").append(l).append("\" y=\"").append(t).append(box).append(" viewBox=\"").append(l).append(' ').append(t).append(' ')
                .append(w).append(' ').append(h).append("\">").append(ground).append("</svg>\n");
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

    private static String arc(float x, float y, float rx, float ry, float start, float sweep) {
        double a = Math.toRadians(start);
        double b = Math.toRadians(start + sweep);
        return "M " + n(x + rx * Math.cos(a)) + " " + n(y + ry * Math.sin(a)) + " A " + n(rx) + " " + n(ry) + " 0 "
                + (Math.abs(sweep) > 180 ? 1 : 0) + " " + (sweep > 0 ? 1 : 0) + " " + n(x + rx * Math.cos(b)) + " " + n(y + ry * Math.sin(b));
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
    public void fill(Shape s, int color) {
        path(s.path, look(color, 0));
    }

    @Override
    public void fill(Shape s, Fade f) {
        path(s.path, look(f, 0));
    }

    @Override
    public void stroke(Shape s, int color, float width) {
        path(s.path, look(color, width));
    }

    @Override
    public void soft(Shape s, int color, float width, float blur) {
        String id = "q" + ids++;
        out.append("<filter id=\"").append(id).append("\" x=\"-1\" y=\"-1\" width=\"3\" height=\"3\"><feGaussianBlur stdDeviation=\"")
                .append(n(blur)).append("\"/></filter>");
        path(s.path, look(color, width) + " filter=\"url(#" + id + ")\"");
    }

    @Override
    public void dashes(Shape s, int color, float width, float on, float off) {
        path(s.path, look(color, width) + broken(on, off));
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
    public void arc(float x, float y, float rx, float ry, float start, float sweep, int color, float width, float on, float off) {
        path(arc(x, y, rx, ry, start, sweep), look(color, width) + broken(on, off));
    }

    @Override
    public void broken(float x, float y, float rx, float ry, float start, float sweep, int color, float width, float on, float off) {
        path(arc(x, y, rx, ry, start, sweep), look(color, width).replace("linecap=\"round\"", "linecap=\"butt\"") + broken(on, off));
    }

    @Override
    public void arc(float x, float y, float rx, float ry, float start, float sweep, Fade f, float width) {
        path(arc(x, y, rx, ry, start, sweep), look(f, width));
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
    public void glow(float[] corners, float x, float y, float radius, int near, int far) {
        area(corners, Fade.round(x, y, radius, new int[]{near, far}, 0.1f, 1), 0);
    }

    @Override
    public void hatch(float[] corners, float gap, int color, float width) {
        String id = "q" + ids++;
        out.append("<pattern id=\"").append(id).append("\" width=\"").append(n(gap / 1.4142)).append("\" height=\"9\" patternUnits=\"userSpaceOnUse\"")
                .append(" patternTransform=\"rotate(45)\"><path d=\"M 0 0 V 9\"").append(look(color, 2 * width)).append("/></pattern>");
        path(corners(corners), " fill=\"url(#" + id + ")\"");
    }

    @Override
    public void lane(float x, float top, float bottom, int color, float width) {
        path("M " + n(x) + " " + n(top) + " L " + n(x) + " " + n(bottom), " fill=\"none\"" + color("stroke", color) + " stroke-width=\""
                + n(width) + "\"" + broken(56, 40));
    }

    @Override
    public void text(String s, float left, float middle, float size, int color) {
        out.append("<text x=\"").append(n(left)).append("\" y=\"").append(n(middle + size * 0.34)).append("\" font-size=\"").append(n(size))
                .append("\" font-weight=\"500\"").append(color("fill", color)).append('>').append(s.replace("&", "&amp;").replace("<", "&lt;"))
                .append("</text>\n");
    }

    @Override
    public float textWidth(String s, float size) {
        return (float) letters.applyAsDouble(s) * size;
    }

    /** Symbols are drawables of Android: a plate stands for them. */
    @Override
    public void symbol(int symbol, float left, float top, float size) {
        box(left, top, left + size, top + size, size * 0.16f, 0xFF8A8A90, 0);
    }

    @Override
    public void picture(Picture p, float left, float top, float tone, int ground, float strength) {
        Part part = (Part) p;
        String filter = "";
        if (tone < 1) {
            String id = "q" + ids++;
            out.append("<filter id=\"").append(id).append("\" x=\"-1\" y=\"-1\" width=\"3\" height=\"3\" color-interpolation-filters=\"sRGB\"><feComponentTransfer>");
            for (int i = 0; i < 3; i++) {
                out.append("<feFunc").append("RGB".charAt(i)).append(" type=\"linear\" slope=\"").append(n(tone)).append("\" intercept=\"")
                        .append(n((ground >> 16 - 8 * i & 255) / 255.0 * (1 - tone))).append("\"/>");
            }
            out.append("</feComponentTransfer></filter>");
            filter = " filter=\"url(#" + id + ")\"";
        }
        out.append("<g opacity=\"").append(n(strength)).append('"').append(filter).append("><svg x=\"").append(n(left)).append("\" y=\"").append(n(top))
                .append("\" width=\"").append(part.width).append("\" height=\"").append(part.height).append("\">").append(part.drawn).append("</svg></g>\n");
    }
}
