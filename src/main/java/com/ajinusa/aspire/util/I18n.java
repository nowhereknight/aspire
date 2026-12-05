package com.ajinusa.aspire.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/**
 * English / Spanish / Korean text for everything shown on screen.
 * (Adapted from the uniform app.)
 *
 * The words live in one file per language (UTF-8, so accents and Hangul
 * can be typed directly):
 *   src/main/resources/messages.properties      English
 *   src/main/resources/messages_es.properties   Spanish
 *   src/main/resources/messages_ko.properties   Korean
 * Each line is   key = text   and {0}, {1} ... are filled in with values.
 * To fix a translation, edit that language's file; no code changes needed.
 *
 * Files are read as UTF-8 here on purpose: Java 8's own ResourceBundle
 * would read them as ISO-8859-1 and break Korean.
 * If a text is missing in a language, the English one is used.
 */
public final class I18n {

    public static final String EN = "en";
    public static final String ES = "es";
    public static final String KO = "ko";

    /** Every language on offer, in the order the language switch shows them. */
    public static final List<String> LANGUAGES = Collections.unmodifiableList(Arrays.asList(EN, ES, KO));

    private static final Map<String, Properties> BUNDLES = new HashMap<String, Properties>();

    static {
        BUNDLES.put(EN, load("/messages.properties"));
        BUNDLES.put(ES, load("/messages_es.properties"));
        BUNDLES.put(KO, load("/messages_ko.properties"));
    }

    private I18n() {
    }

    /** True for "en", "es" and "ko". */
    public static boolean isSupported(String lang) {
        return LANGUAGES.contains(lang);
    }

    /** A supported language stays as it is; anything else becomes "en". */
    public static String supported(String lang) {
        return isSupported(lang) ? lang : EN;
    }

    /** True if the English file has this key. */
    public static boolean has(String key) {
        return BUNDLES.get(EN).containsKey(key);
    }

    /** The text for a key, in the given language (English if missing; ??key?? if unknown). */
    public static String text(String lang, String key) {
        String value = BUNDLES.get(supported(lang)).getProperty(key);
        if (value == null) {
            value = BUNDLES.get(EN).getProperty(key);
        }
        return value == null ? "??" + key + "??" : value;
    }

    /** A message in the given language, with its {0}, {1} ... filled in. */
    public static String format(String lang, Msg msg) {
        if (msg == null) {
            return "";
        }
        return fill(text(lang, msg.getKey()), msg.getArgs(), lang);
    }

    /** A message in English (logs, audit trail, tests). */
    public static String english(Msg msg) {
        return format(EN, msg);
    }

    /** Text for a key with values filled in. */
    public static String format(String lang, String key, Object... args) {
        return fill(text(lang, key), args, lang);
    }

    /** All keys in one language's file (for the tests that keep the files in step). */
    public static Set<String> keys(String lang) {
        Set<String> keys = new TreeSet<String>();
        for (Object k : BUNDLES.get(supported(lang)).keySet()) {
            keys.add((String) k);
        }
        return Collections.unmodifiableSet(keys);
    }

    /** Replaces {0}, {1} ... with the values (no other special characters). */
    private static String fill(String pattern, Object[] args, String lang) {
        StringBuilder out = new StringBuilder(pattern.length() + 32);
        int i = 0;
        while (i < pattern.length()) {
            char ch = pattern.charAt(i);
            if (ch == '{') {
                int close = pattern.indexOf('}', i);
                if (close > i + 1) {
                    String inside = pattern.substring(i + 1, close);
                    if (inside.matches("\\d+")) {
                        int n = Integer.parseInt(inside);
                        out.append(n < args.length ? render(args[n], lang) : "");
                        i = close + 1;
                        continue;
                    }
                }
            }
            out.append(ch);
            i++;
        }
        return out.toString();
    }

    private static String render(Object value, String lang) {
        if (value == null) {
            return "";
        }
        if (value instanceof Msg) {
            return format(lang, (Msg) value);
        }
        if (value instanceof LocalText) {
            return ((LocalText) value).get(lang);
        }
        return String.valueOf(value);
    }

    private static Properties load(String resource) {
        Properties p = new Properties();
        try (InputStream in = I18n.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing " + resource);
            }
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                p.load(reader);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + resource, e);
        }
        return p;
    }
}
