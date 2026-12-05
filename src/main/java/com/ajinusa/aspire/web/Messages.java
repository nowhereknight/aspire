package com.ajinusa.aspire.web;

import java.util.AbstractMap;
import java.util.Collections;
import java.util.Map;
import java.util.Set;

import com.ajinusa.aspire.util.I18n;

/**
 * The screen text for one request, in that visitor's language. (Copied from the uniform app.)
 * RequestSetupFilter puts it on every request as "t", so a JSP writes
 *     <c:out value="${t['nav.home']}"/>
 * and gets "Home", "Inicio" or "홈".
 */
public class Messages extends AbstractMap<String, String> {

    private final String lang;

    /** English (used by the error page if the filter did not run). */
    public Messages() {
        this(I18n.EN);
    }

    public Messages(String lang) {
        this.lang = I18n.supported(lang);
    }

    public String getLang() {
        return lang;
    }

    @Override
    public String get(Object key) {
        return I18n.text(lang, String.valueOf(key));
    }

    @Override
    public boolean containsKey(Object key) {
        return true;
    }

    @Override
    public Set<Map.Entry<String, String>> entrySet() {
        return Collections.emptySet();
    }
}
