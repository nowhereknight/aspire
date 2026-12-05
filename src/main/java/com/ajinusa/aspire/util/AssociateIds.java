package com.ajinusa.aspire.util;

import java.util.Locale;

/**
 * One way of writing an ADP Associate ID everywhere (import, sign-in, tools).
 *
 *  - spaces around it are removed and letters made upper case;
 *  - an all-digit ID shorter than 4 digits gets its leading zeros back
 *    ("123" -> "0123"), because spreadsheets drop them (same rule as the uniform app).
 *
 * Valid IDs are 1-20 letters or digits (the column holds 20).
 */
public final class AssociateIds {

    public static final int MAX_LENGTH = 20;

    private AssociateIds() {
    }

    /** The ID in its stored form, or "" for null/blank input. */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String id = raw.trim().toUpperCase(Locale.ROOT);
        if (id.matches("\\d{1,3}")) {
            StringBuilder sb = new StringBuilder(id);
            while (sb.length() < 4) {
                sb.insert(0, '0');
            }
            id = sb.toString();
        }
        return id;
    }

    /** True if the (normalized) ID has an acceptable form. */
    public static boolean isValid(String id) {
        return id != null && id.matches("[A-Z0-9]{1," + MAX_LENGTH + "}");
    }
}
