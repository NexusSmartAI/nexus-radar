package com.hadesvault.radar.core.detect;

import java.util.Locale;

/**
 * Translates the class numbers of a model. COCO models count in different ways (80 or 90 classes, from 0 or 1), so
 * the numbers come from the label file that belongs to the model: line n, counted from 0, names class n.
 */
public final class LabelMap {
    public static final int MAX_LABELS = 1000;
    private final Kind[] kinds;

    private LabelMap(Kind[] kinds) {
        this.kinds = kinds;
    }

    /** @return null if the text is not a usable label list; without "person" it is surely the wrong file */
    public static LabelMap parse(String text) {
        String[] lines = text.split("\r?\n", -1);
        if (lines.length > MAX_LABELS) return null;
        Kind[] kinds = new Kind[lines.length];
        boolean person = false;
        for (int i = 0; i < lines.length; i++) {
            kinds[i] = Kind.byName(lines[i].trim().toLowerCase(Locale.ROOT));
            person |= kinds[i] == Kind.PERSON;
        }
        return person ? new LabelMap(kinds) : null;
    }

    public Kind kind(int label) {
        return label >= 0 && label < kinds.length ? kinds[label] : null;
    }
}
