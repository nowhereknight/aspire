package com.ajinusa.aspire.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

/**
 * CSRF protection ("cross-site request forgery"). (Copied from the uniform app.)
 *
 * Each session gets a long random secret. Every form we show includes it
 * as a hidden field named "csrf", and CsrfFilter refuses any POST that does
 * not send it back. Another website cannot read this secret, so it cannot
 * trick a signed-in user's browser into submitting our forms.
 */
public final class Csrf {

    /** Name of the hidden form field. */
    public static final String PARAM = "csrf";

    /** Name of the request attribute JSPs read the token from. */
    public static final String REQUEST_ATTR = "csrfToken";

    private static final String SESSION_KEY = "csrfToken";
    private static final SecureRandom RANDOM = new SecureRandom();

    private Csrf() {
    }

    /**
     * Returns this session's token (creating the session and token if
     * needed) and also puts it in the request for the JSP to use.
     */
    public static String prepare(HttpServletRequest req) {
        HttpSession session = req.getSession(true);
        String token = (String) session.getAttribute(SESSION_KEY);
        if (token == null) {
            token = newToken();
            session.setAttribute(SESSION_KEY, token);
        }
        req.setAttribute(REQUEST_ATTR, token);
        return token;
    }

    /** Replaces the token (done at sign-in). */
    public static void rotate(HttpSession session) {
        session.setAttribute(SESSION_KEY, newToken());
    }

    /** True if the request carries this session's token. */
    public static boolean isValid(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session == null) {
            return false;
        }
        return matches((String) session.getAttribute(SESSION_KEY), req.getParameter(PARAM));
    }

    /** Constant-time comparison, so timing reveals nothing about the token. */
    static boolean matches(String expected, String given) {
        if (expected == null || given == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                given.getBytes(StandardCharsets.UTF_8));
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
