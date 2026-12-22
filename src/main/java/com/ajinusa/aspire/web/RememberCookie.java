package com.ajinusa.aspire.web;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * The "Remember me" cookie (owner, 2026-12-21; lasts one day). It holds only a random token;
 * the database keeps its hash (AuthService.remember). HttpOnly (scripts cannot read it),
 * Secure (HTTPS only), SameSite=Lax (not sent by forms on other sites), and only for
 * ASPIRE's own address, never for other apps on the same Tomcat.
 */
final class RememberCookie {

    static final String NAME = "ASPIRE_REMEMBER";

    private RememberCookie() {
    }

    /** The token the browser sent, or null. */
    static String read(HttpServletRequest req) {
        Cookie[] cookies = req.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie c : cookies) {
            if (NAME.equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }

    /** Tells the browser to keep the token for {@code seconds}. */
    static void set(HttpServletRequest req, HttpServletResponse resp, String token, int seconds) {
        // Written by hand: the Servlet 3.1 Cookie class cannot say SameSite.
        resp.addHeader("Set-Cookie", NAME + "=" + token + "; Max-Age=" + seconds + "; Path=" + path(req)
                + "; Secure; HttpOnly; SameSite=Lax");
    }

    /** Tells the browser to throw the cookie away. */
    static void clear(HttpServletRequest req, HttpServletResponse resp) {
        resp.addHeader("Set-Cookie", NAME + "=; Max-Age=0; Path=" + path(req) + "; Secure; HttpOnly; SameSite=Lax");
    }

    private static String path(HttpServletRequest req) {
        String p = req.getContextPath();
        return p == null || p.isEmpty() ? "/" : p;
    }
}
