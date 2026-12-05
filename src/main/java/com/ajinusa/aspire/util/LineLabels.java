package com.ajinusa.aspire.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Model and Part type text for lines, read the same way by the structure
 * import and the line screen.
 *
 * Models are written as a list separated by "/", e.g. "MQ4a / MVa" or
 * "NX4a/NX4a OB/NQ5a". Spaces around each model are ignored; the same model
 * twice (ignoring upper/lower case) counts once.
 */
public final class LineLabels {

    /** Longest model or part type (line_model.model, line.part_type). */
    public static final int MAX_LENGTH = 30;
    /** Most models one line can list. */
    public static final int MAX_MODELS = 20;

    private LineLabels() {
    }

    /** The models in the text, in the order written (empty list if blank). */
    public static List<String> parseModels(String text) {
        List<String> out = new ArrayList<String>();
        if (text == null) {
            return out;
        }
        Set<String> seen = new TreeSet<String>();
        for (String part : text.split("/")) {
            String m = clean(part);
            if (m != null && seen.add(m.toLowerCase(Locale.ROOT))) {
                out.add(m);
            }
        }
        return out;
    }

    /** First problem with a list of models (English, for the import report), or null. */
    public static String modelsProblem(List<String> models) {
        if (models.size() > MAX_MODELS) {
            return "more than " + MAX_MODELS + " models";
        }
        for (String m : models) {
            if (m.length() > MAX_LENGTH) {
                return "model \"" + m + "\" is longer than " + MAX_LENGTH + " characters";
            }
        }
        return null;
    }

    /** Trimmed text with single spaces, or null if blank. */
    public static String clean(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }
}
