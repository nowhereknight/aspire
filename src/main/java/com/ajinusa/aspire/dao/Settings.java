package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * The one place that reads app_setting (seeded in db/01; ADMIN will edit
 * them on screen). Values are read fresh each time, so a change takes
 * effect immediately without restarting Tomcat.
 */
public final class Settings {

    public static final String RECERT_MONTHS = "RECERT_MONTHS";
    public static final String EXPIRY_WARNING_DAYS = "EXPIRY_WARNING_DAYS";
    public static final String ALLOW_SELF_APPROVAL = "ALLOW_SELF_APPROVAL";
    public static final String NEW_EMPLOYEE_DAYS = "NEW_EMPLOYEE_DAYS";
    /** Rosters must be confirmed within this many minutes of the shift start (owner, 2026-11-30). */
    public static final String ROSTER_CONFIRM_MINUTES = "ROSTER_CONFIRM_MINUTES";
    /**
     * A line may be marked started ("Confirm roster · Start line") once at least this percent of
     * its spots (sections of the line + sublines that must be staffed) have someone present
     * (owner, 2026-12-10: 50 %, "we can change that later").
     */
    public static final String ROSTER_MIN_START_PERCENT = "ROSTER_MIN_START_PERCENT";
    /**
     * Minutes after the shift start when people still "Attendance pending" on a roster are marked
     * absent by ASPIRE (owner, 2026-12-21: 15, i.e. 6:45 AM / 6:45 PM).
     */
    public static final String ATTENDANCE_ABSENT_MINUTES = "ATTENDANCE_ABSENT_MINUTES";
    public static final String LOGIN_MAX_FAILED_ATTEMPTS = "LOGIN_MAX_FAILED_ATTEMPTS";
    public static final String LOGIN_COOLDOWN_MINUTES = "LOGIN_COOLDOWN_MINUTES";
    public static final String IDLE_TIMEOUT_MINUTES = "IDLE_TIMEOUT_MINUTES";
    public static final String IMPORT_POLL_MINUTES = "IMPORT_POLL_MINUTES";
    public static final String PUNCH_EARLY_MINUTES = "PUNCH_EARLY_MINUTES";
    public static final String PUNCH_LATE_MINUTES = "PUNCH_LATE_MINUTES";
    /** Versatility ranking (Phase 10, owner 2026-12-03): an O counts this percent of a U (150 = 1.5). */
    public static final String VERSATILITY_O_PERCENT = "VERSATILITY_O_PERCENT";
    public static final String VERSATILITY_L_PERCENT = "VERSATILITY_L_PERCENT";
    public static final String VERSATILITY_I_PERCENT = "VERSATILITY_I_PERCENT";
    /** Planned absences (owner, 2026-12-05): arrive / leave only every this many hours from the shift start (4). */
    public static final String ABSENCE_SLOT_HOURS = "ABSENCE_SLOT_HOURS";
    /** Warnings count toward the next step for this many months (owner, 2026-12-05). */
    public static final String WARNING_COUNT_MONTHS = "WARNING_COUNT_MONTHS";

    private Settings() {
    }

    /** The text value of a setting. Throws if the setting is missing (db/01 not run correctly). */
    public static String get(Connection conn, String key) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT setting_value FROM app_setting WHERE setting_key = ?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalStateException("Missing app_setting " + key);
                }
                return rs.getString(1).trim();
            }
        }
    }

    /** A whole-number setting. */
    public static int getInt(Connection conn, String key) throws SQLException {
        String value = get(conn, key);
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalStateException("app_setting " + key + " is not a number: " + value);
        }
    }

    /** A Y/N setting. */
    public static boolean getYes(Connection conn, String key) throws SQLException {
        return "Y".equalsIgnoreCase(get(conn, key));
    }

    /** Every setting's current value, by key (the ADMIN settings screen). */
    public static java.util.Map<String, String> all(Connection conn) throws SQLException {
        java.util.Map<String, String> out = new java.util.HashMap<String, String>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT setting_key, setting_value FROM app_setting");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.put(rs.getString(1), rs.getString(2).trim());
            }
        }
        return out;
    }

    /** Changes one setting's value (the caller checks it and audits it). */
    public static void set(Connection conn, String key, String value) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE app_setting SET setting_value = ?, updated_at = CURRENT_TIMESTAMP WHERE setting_key = ?")) {
            ps.setString(1, value);
            ps.setString(2, key);
            if (ps.executeUpdate() != 1) {
                throw new IllegalStateException("Missing app_setting " + key);
            }
        }
    }
}
