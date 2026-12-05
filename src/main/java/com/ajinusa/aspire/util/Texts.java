package com.ajinusa.aspire.util;

import java.nio.charset.StandardCharsets;

/** Small text helpers. */
public final class Texts {

    private Texts() {
    }

    /** Trimmed text, or null if blank. */
    public static String clean(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    /**
     * Cuts text so its UTF-8 form fits in maxBytes (for byte-sized columns such
     * as audit_log.details), without splitting a character in half.
     */
    public static String fitBytes(String s, int maxBytes) {
        if (s == null || s.getBytes(StandardCharsets.UTF_8).length <= maxBytes) {
            return s;
        }
        StringBuilder out = new StringBuilder();
        int used = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            int len = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
            if (used + len > maxBytes) {
                break;
            }
            out.appendCodePoint(cp);
            used += len;
            i += Character.charCount(cp);
        }
        return out.toString();
    }

    /** Cuts text to at most maxChars characters. */
    public static String fitChars(String s, int maxChars) {
        return s == null || s.length() <= maxChars ? s : s.substring(0, maxChars);
    }
}
