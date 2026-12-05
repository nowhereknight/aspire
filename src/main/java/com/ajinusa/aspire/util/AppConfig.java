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
 */
public final class AppConfig {

    public static final String ADP_IMPORT_DIR = "java:comp/env/aspire/adpImportDir";
    public static final String DEV_CLOCK = "java:comp/env/aspire/devClock";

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
