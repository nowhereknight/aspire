package com.ajinusa.aspire.web;

/** Names of values kept in the server-side session and request. */
public final class SessionKeys {

    /** employee_id of the signed-in person (only the ID; everything else is re-read each request). */
    public static final String USER_ID = "aspireUserId";

    /** Request attribute holding the current CurrentUser, set by AuthFilter. */
    public static final String USER_ATTR = "user";

    /** Language chosen with the language switch ("en", "es" or "ko"). */
    public static final String LANG = "lang";

    /** Development only: the tester's moved time, as a java.time.Duration from the real time (AppClock). */
    public static final String DEV_CLOCK_OFFSET = "aspireDevClockOffset";

    private SessionKeys() {
    }
}
