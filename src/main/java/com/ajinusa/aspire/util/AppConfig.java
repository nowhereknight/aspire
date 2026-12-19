package com.ajinusa.aspire.util;

import javax.naming.InitialContext;
import javax.naming.NamingException;

/**
 * Settings that IT provides in Tomcat's configuration (never in our code,
 * repository or database). (Adapted from the uniform app.)
 *
 *  aspire/adpImportDir  OPTIONAL: folder the scheduled ADP reports are dropped into.
 *                       If not set, imports are done by upload only.
 *  aspire/devClock      DEVELOPMENT ONLY: "true" lets testers move the time with the
 *                       slider in the time bar (AppClock). Never set in production;
 *                       there the time bar only shows the real time.
 *  aspire/weatherPoint  OPTIONAL: the plant's "latitude,longitude" (e.g. "32.7426,-85.2875"). When
 *                       set, the server reads the weather there from the National Weather Service
 *                       (api.weather.gov, free) every 15 minutes for the side bar time card. Not set =
 *                       no weather, no outside calls. The server must be allowed to reach that site.
 *  aspire/weatherContact OPTIONAL: who to contact about these calls (an e-mail address or web page);
 *                       added to the User-Agent, as the weather service asks.
 */
public final class AppConfig {

    public static final String ADP_IMPORT_DIR = "java:comp/env/aspire/adpImportDir";
    public static final String DEV_CLOCK = "java:comp/env/aspire/devClock";
    public static final String WEATHER_POINT = "java:comp/env/aspire/weatherPoint";
    public static final String WEATHER_CONTACT = "java:comp/env/aspire/weatherContact";

    /** "lat,lon" with at most 4 decimals each (the weather service's rule), or null if not set or wrong. */
    public static String weatherPoint() {
        String v = lookup(WEATHER_POINT);
        if (v == null) {
            return null;
        }
        v = v.replace(" ", "");
        return v.matches("-?\\d{1,2}(\\.\\d{1,4})?,-?\\d{1,3}(\\.\\d{1,4})?") ? v : null;
    }

    /** The contact text for the weather calls, or null. */
    public static String weatherContact() {
        return lookup(WEATHER_CONTACT);
    }

    private static String lookup(String name) {
        try {
            Object value = new InitialContext().lookup(name);
            String v = value == null ? null : value.toString().trim();
            return v == null || v.isEmpty() ? null : v;
        } catch (NamingException e) {
            return null;
        }
    }

    /** True only if Tomcat says aspire/devClock = true (development servers). */
    public static boolean devClock() {
        try {
            Object value = new InitialContext().lookup(DEV_CLOCK);
            return value != null && "true".equalsIgnoreCase(value.toString().trim());
        } catch (NamingException e) {
            return false;
        }
    }

    private AppConfig() {
    }

    /** The ADP drop folder, or null if folder imports are not set up. */
    public static String adpImportDir() {
        try {
            Object value = new InitialContext().lookup(ADP_IMPORT_DIR);
            String dir = value == null ? null : value.toString().trim();
            return dir == null || dir.isEmpty() ? null : dir;
        } catch (NamingException e) {
            return null;
        }
    }
}
