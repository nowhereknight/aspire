package com.ajinusa.aspire.web;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

import com.ajinusa.aspire.util.Msg;

/**
 * A one-time message shown on the NEXT page, e.g. "Saved." after a form is
 * saved and the browser is sent back to the page. (Copied from the uniform app.)
 * Stored as a Msg, so it appears in the language of the page that shows it.
 */
public final class Flash {

    private static final String SESSION_KEY = "flashMessage";
    private static final String SESSION_ERROR_KEY = "flashError";

    /** Request attribute the JSP reads for a normal message (a Msg). */
    public static final String REQUEST_ATTR = "flash";

    /** Request attribute the JSP reads for an error message (a Msg). */
    public static final String REQUEST_ERROR_ATTR = "flashError";

    private Flash() {
    }

    public static void set(HttpServletRequest req, Msg message) {
        req.getSession().setAttribute(SESSION_KEY, message);
    }

    /** An error message. Any pending normal message is dropped so the two never show together. */
    public static void setError(HttpServletRequest req, Msg message) {
        req.getSession().removeAttribute(SESSION_KEY);
        req.getSession().setAttribute(SESSION_ERROR_KEY, message);
    }

    /** Moves any messages from the session to this request, so each shows once. */
    public static void moveToRequest(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session == null) {
            return;
        }
        move(session, SESSION_KEY, req, REQUEST_ATTR);
        move(session, SESSION_ERROR_KEY, req, REQUEST_ERROR_ATTR);
    }

    private static void move(HttpSession session, String key, HttpServletRequest req, String attr) {
        Object message = session.getAttribute(key);
        if (message != null) {
            session.removeAttribute(key);
            req.setAttribute(attr, message);
        }
    }
}
