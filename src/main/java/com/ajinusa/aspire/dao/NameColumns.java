package com.ajinusa.aspire.dao;

/**
 * Which spelling of employee names the SQL reads (owner, 2026-11-30).
 *
 * employee.last_name / first_name are always in English letters (shown on English
 * and Spanish screens). When ADP gives a name in Korean letters, that original is
 * kept in last_name_ko / first_name_ko and shown on Korean screens instead.
 *
 * RequestSetupFilter turns Korean on for each request made in Korean and off again
 * at the end; everything else (tests, imports, the command-line tool) reads the
 * English spelling.
 *
 * The pieces returned are fixed SQL text built only from a table alias written in
 * the DAO code (letters only, checked); never from anything a person typed.
 */
public final class NameColumns {

    private static final ThreadLocal<Boolean> KOREAN = new ThreadLocal<Boolean>();

    private NameColumns() {
    }

    /** Korean screens: read the Korean spelling where there is one. */
    public static void useKorean(boolean korean) {
        if (korean) {
            KOREAN.set(Boolean.TRUE);
        } else {
            KOREAN.remove();
        }
    }

    static boolean korean() {
        return Boolean.TRUE.equals(KOREAN.get());
    }

    /** The last name of table alias a, e.g. "e.last_name". */
    static String last(String a) {
        check(a);
        return korean() ? "COALESCE(" + a + ".last_name_ko, " + a + ".last_name)" : a + ".last_name";
    }

    /** The first name of table alias a. */
    static String first(String a) {
        check(a);
        return korean() ? "COALESCE(" + a + ".first_name_ko, " + a + ".first_name)" : a + ".first_name";
    }

    /** "First Last" (Korean names in Korean order: "Last First"). */
    static String firstLast(String a) {
        check(a);
        String english = "CONCAT(" + a + ".first_name, ' ', " + a + ".last_name)";
        return korean() ? "CASE WHEN " + a + ".last_name_ko IS NULL THEN " + english + " ELSE "
                + "CONCAT(" + a + ".last_name_ko, ' ', " + a + ".first_name_ko) END" : english;
    }

    /** "Last, First". */
    static String lastFirst(String a) {
        return "CONCAT(" + last(a) + ", ', ', " + first(a) + ")";
    }

    private static void check(String alias) {
        if (alias == null || !alias.matches("[a-z]{1,3}")) {
            throw new IllegalArgumentException("Bad table alias");
        }
    }
}
