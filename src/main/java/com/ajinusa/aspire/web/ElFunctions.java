package com.ajinusa.aspire.web;

import com.ajinusa.aspire.util.I18n;
import com.ajinusa.aspire.util.LocalText;
import com.ajinusa.aspire.util.Msg;

/**
 * Small helpers callable from JSP pages (declared in WEB-INF/ui.tld).
 * (Adapted from the uniform app.)
 *   ${ui:msg(t, someMsg)}              a Msg in the page's language
 *   ${ui:local(t, localText)}          reference data (e.g. shift name) in the page's language
 *   ${ui:fmt1(t, 'key', value)}        text with {0} filled in
 *   ${ui:fmt2(t, 'key', v0, v1)}       ... {0} and {1}
 *   ${ui:fmt3(t, 'key', v0, v1, v2)}   ... {0}, {1} and {2}
 *   ${ui:ampm(t, '16:52')}             a clock time with AM/PM ("4:52 PM")
 * Always wrap the result in <c:out> so it is escaped.
 */
public final class ElFunctions {

    private ElFunctions() {
    }

    /** A Msg (or plain text) in the page's language; "" for null. */
    public static String msg(Messages t, Object message) {
        if (message == null) {
            return "";
        }
        if (message instanceof Msg) {
            return I18n.format(lang(t), (Msg) message);
        }
        return String.valueOf(message);
    }

    /**
     * Bold title of a one-time message (owner, 2026-12-04): the text of "&lt;key&gt;.title" when
     * the message files have one (e.g. "Assessment saved" over "Pending supervisor approval."),
     * else "" (the message shows on its own).
     */
    public static String msgTitle(Messages t, Object message) {
        if (message instanceof Msg) {
            String key = ((Msg) message).getKey() + ".title";
            if (I18n.has(key)) {
                return I18n.text(lang(t), key);
            }
        }
        return "";
    }

    /** The message key of a one-time message ("" if it is plain text); picks its icon. */
    public static String msgKey(Object message) {
        return message instanceof Msg ? ((Msg) message).getKey() : "";
    }

    public static String local(Messages t, LocalText text) {
        return text == null ? "" : text.get(lang(t));
    }

    public static String fmt1(Messages t, String key, Object a0) {
        return I18n.format(lang(t), key, a0);
    }

    public static String fmt2(Messages t, String key, Object a0, Object a1) {
        return I18n.format(lang(t), key, a0, a1);
    }

    public static String fmt3(Messages t, String key, Object a0, Object a1, Object a2) {
        return I18n.format(lang(t), key, a0, a1, a2);
    }

    /**
     * A 24-hour "HH:mm" clock time shown with AM/PM (owner, 2026-11-30) in the page's
     * language: "4:52 PM", "4:52 p. m.", "오후 4:52" (pattern time.clock, words time.am /
     * time.pm). Anything that is not a time is returned as it is. Display only: forms
     * still read and write 24-hour "HH:mm".
     */
    public static String ampm(Messages t, String hhmm) {
        if (hhmm == null) {
            return "";
        }
        // "2026-12-01 07:05" (a date and a time): only the time part changes.
        int space = hhmm.lastIndexOf(' ');
        if (space > 0 && com.ajinusa.aspire.util.ShiftClock.parse(hhmm.substring(space + 1)) >= 0) {
            return hhmm.substring(0, space) + " " + ampm(t, hhmm.substring(space + 1));
        }
        int m = com.ajinusa.aspire.util.ShiftClock.parse(hhmm);
        if (m < 0) {
            return hhmm;
        }
        int h = m / 60;
        int hour12 = h % 12 == 0 ? 12 : h % 12;
        String minutes = String.format("%02d", m % 60);
        String half = I18n.format(lang(t), h < 12 ? "time.am" : "time.pm");
        return I18n.format(lang(t), "time.clock", String.valueOf(hour12), minutes, half);
    }

    /**
     * A "yyyy-MM-dd" date written out in the page's language (owner's time bar, 2026-12-04):
     * "Fri, Dec 4, 2026", "vie, 4 dic 2026", "2026년 12월 4일 (금)" (pattern time.dateLong).
     * Anything that is not such a date is returned as it is.
     */
    public static String longDate(Messages t, String isoDate) {
        if (isoDate == null) {
            return "";
        }
        try {
            java.time.LocalDate d = java.time.LocalDate.parse(isoDate);
            String lang = lang(t);
            java.util.Locale locale = I18n.ES.equals(lang) ? java.util.Locale.forLanguageTag("es")
                    : I18n.KO.equals(lang) ? java.util.Locale.KOREAN : java.util.Locale.US;
            return d.format(java.time.format.DateTimeFormatter.ofPattern(I18n.format(lang, "time.dateLong"), locale));
        } catch (java.time.format.DateTimeParseException | IllegalArgumentException e) {
            return isoDate;
        }
    }

    /**
     * An ISO date "yyyy-MM-dd" in the page's language with the date pattern of a message key
     * (e.g. plan.cal.monthTitle = "MMMM yyyy" -> "December 2026", plan.cal.dow = "EEE" -> "Sun").
     */
    public static String datePattern(Messages t, String isoDate, String patternKey) {
        if (isoDate == null) {
            return "";
        }
        try {
            java.time.LocalDate d = java.time.LocalDate.parse(isoDate);
            String lang = lang(t);
            java.util.Locale locale = I18n.ES.equals(lang) ? java.util.Locale.forLanguageTag("es")
                    : I18n.KO.equals(lang) ? java.util.Locale.KOREAN : java.util.Locale.US;
            return d.format(java.time.format.DateTimeFormatter.ofPattern(I18n.format(lang, patternKey), locale));
        } catch (java.time.format.DateTimeParseException | IllegalArgumentException e) {
            return isoDate;
        }
    }

    private static String lang(Messages t) {
        return t == null ? I18n.EN : t.getLang();
    }
}
