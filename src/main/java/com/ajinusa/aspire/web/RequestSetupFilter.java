package com.ajinusa.aspire.web;

import com.ajinusa.aspire.dao.NameColumns;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.AppConfig;
import com.ajinusa.aspire.util.I18n;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

/**
 * (Copied from the uniform app.)
 * Runs first on every request:
 *  1. reads form input as UTF-8
 *  2. picks the language (English, Spanish or Korean) and puts the screen
 *     text on the request as "t" (see Messages)
 *  3. adds browser security headers
 *
 * Language: what the person chose with the language switch (kept in their
 * session), otherwise the browser's language, otherwise English.
 * The switch links add ?lang=xx; this filter remembers the choice and
 * reloads the same page without it.
 */
public class RequestSetupFilter implements Filter {

    private static final String LANG_PARAM = "lang";

    /** One entry of the language switch: code, address, and whether it is the current language. */
    public static class LangLink {
        private final String code;
        private final String url;
        private final boolean current;

        LangLink(String code, String url, boolean current) {
            this.code = code;
            this.url = url;
            this.current = current;
        }

        public String getCode() { return code; }
        public String getUrl() { return url; }
        public boolean isCurrent() { return current; }
    }

    /** When this filter started: the style sheet version when the file's time cannot be read (packed WAR). */
    private static final long STARTED = System.currentTimeMillis();

    /** css/app.css's last change time (milliseconds), else the start time. Cheap: one file look-up. */
    static long cssVersion(HttpServletRequest request) {
        String path = request.getServletContext().getRealPath("/css/app.css");
        long changed = path == null ? 0L : new java.io.File(path).lastModified();
        return changed > 0L ? changed : STARTED;
    }

    @Override
    public void init(FilterConfig config) {
        // Development servers only: testers may move the time (see AppClock).
        AppClock.allowDev(AppConfig.devClock());
    }

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) req;
        HttpServletResponse response = (HttpServletResponse) res;
        if (request.getCharacterEncoding() == null) {
            request.setCharacterEncoding("UTF-8");
        }

        // A language switch link was clicked: remember it, reload the page without ?lang=.
        if ("GET".equals(request.getMethod())) {
            String chosen = request.getParameter(LANG_PARAM);
            if (I18n.isSupported(chosen)) {
                request.getSession(true).setAttribute(SessionKeys.LANG, chosen);
                String rest = queryWithout(request.getQueryString());
                response.sendRedirect(request.getRequestURI() + (rest.isEmpty() ? "" : "?" + rest));
                return;
            }
        }

        String lang = currentLanguage(request);
        request.setAttribute("lang", lang);
        request.setAttribute("t", new Messages(lang));
        request.setAttribute("langLinks", langLinks(request, lang));
        // Style sheet version (2026-12-11: Chrome kept an old css/app.css and drew the ILUO pie black): the
        // file's last change time goes in its address (?v=), so a browser fetches it again after each change.
        request.setAttribute("cssVersion", cssVersion(request));

        // Only load scripts/styles/images from this app; no other site may frame our pages.
        response.setHeader("Content-Security-Policy",
                "default-src 'self'; frame-ancestors 'none'; form-action 'self'; base-uri 'self'");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Referrer-Policy", "same-origin");
        response.setHeader("Content-Language", lang);

        // Employee names: Korean letters on Korean screens, English letters otherwise.
        NameColumns.useKorean(I18n.KO.equals(lang));
        // Development only: this tester's moved time (ignored in production, see AppClock).
        HttpSession session = request.getSession(false);
        Object offset = session == null ? null : session.getAttribute(SessionKeys.DEV_CLOCK_OFFSET);
        AppClock.useOffset(offset instanceof Duration ? (Duration) offset : null);
        try {
            chain.doFilter(req, res);
        } finally {
            NameColumns.useKorean(false); // the thread serves other people next
            AppClock.clearOffset();
        }
    }

    /** The visitor's language: their choice this session, else the browser's, else English. */
    static String currentLanguage(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        Object chosen = session == null ? null : session.getAttribute(SessionKeys.LANG);
        if (chosen != null) {
            return I18n.supported(chosen.toString());
        }
        Enumeration<Locale> locales = request.getLocales(); // browser preference order
        while (locales.hasMoreElements()) {
            String language = locales.nextElement().getLanguage();
            if (I18n.isSupported(language)) {
                return language;
            }
        }
        return I18n.EN;
    }

    /** One link per language, pointing at the current page with ?lang= set. */
    private static List<LangLink> langLinks(HttpServletRequest request, String currentLang) {
        String rest = "GET".equals(request.getMethod()) ? queryWithout(request.getQueryString()) : "";
        String base = request.getRequestURI() + "?" + (rest.isEmpty() ? "" : rest + "&") + LANG_PARAM + "=";
        List<LangLink> links = new ArrayList<>();
        for (String code : I18n.LANGUAGES) {
            links.add(new LangLink(code, base + code, code.equals(currentLang)));
        }
        return links;
    }

    /** The query string with any lang=... parameter removed ("" if nothing is left). */
    static String queryWithout(String query) {
        if (query == null || query.isEmpty()) {
            return "";
        }
        StringBuilder kept = new StringBuilder();
        for (String part : query.split("&")) {
            if (part.isEmpty() || part.equals(LANG_PARAM) || part.startsWith(LANG_PARAM + "=")) {
                continue;
            }
            if (kept.length() > 0) {
                kept.append('&');
            }
            kept.append(part);
        }
        return kept.toString();
    }

    @Override
    public void destroy() {
    }
}
