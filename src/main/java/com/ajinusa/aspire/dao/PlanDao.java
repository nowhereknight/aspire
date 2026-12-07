package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Phase 11 (owner, 2026-12-05): the plant calendar (plant_day_off: holidays and shutdowns;
 * Saturdays and Sundays are always days off) and the lines planned to run on a day off
 * (line_run_plan).
 */
public class PlanDao {

    /** Why a shift does not produce (owner, 2026-12-07); OTHER needs a note. */
    public static final List<String> REASONS = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList("HOLIDAY", "SHUTDOWN", "WEATHER", "OUTAGE", "OTHER"));

    /** A holiday, shutdown or cancelled production of one shift on one work date. */
    public static final class DayOff {
        private final LocalDate date;
        private final String shiftCode;
        private final String reasonCode;
        private final String reason;
        private final String createdByName;

        DayOff(LocalDate date, String shiftCode, String reasonCode, String reason, String createdByName) {
            this.date = date;
            this.shiftCode = shiftCode;
            this.reasonCode = reasonCode;
            this.reason = reason;
            this.createdByName = createdByName;
        }

        public LocalDate getDate() { return date; }
        public String getDateText() { return date.toString(); }
        public String getShiftCode() { return shiftCode; }
        /** HOLIDAY, SHUTDOWN, WEATHER, OUTAGE or OTHER (screen text plan.off.CODE). */
        public String getReasonCode() { return reasonCode; }
        /** The note (holiday name, what happened), or null. */
        public String getReason() { return reason; }
        public String getCreatedByName() { return createdByName; }
        /** 1 = Monday ... 7 = Sunday (for the day name on screen). */
        public int getDayOfWeek() { return date.getDayOfWeek().getValue(); }
    }

    /**
     * The weekend of a shift (owner, 2026-12-05): a day shift's weekend = the Saturday and Sunday
     * day shifts; a night shift's (one that runs past midnight) = the Friday and Saturday night
     * shifts (work date = the evening it starts), so the Sunday night shift is a working one.
     */
    public static boolean isWeekend(LocalDate date, boolean nightShift) {
        DayOfWeek d = date.getDayOfWeek();
        return nightShift ? d == DayOfWeek.FRIDAY || d == DayOfWeek.SATURDAY
                : d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY;
    }

    /** True when the shift runs past midnight (a night shift). */
    public static boolean isNight(com.ajinusa.aspire.util.ShiftClock sc) {
        return sc.startOfDay() + sc.length() > 24 * 60;
    }

    /** True when the shift runs past midnight (read from the shift table). */
    public boolean isNight(Connection conn, String shift) throws SQLException {
        return isNight(new ShiftDao().clock(conn, shift));
    }

    /** A day off for that shift: its weekend, or that shift marked off on the plant calendar. */
    public boolean isDayOff(Connection conn, LocalDate date, String shift) throws SQLException {
        return isWeekend(date, isNight(conn, shift)) || holiday(conn, date, shift) != null;
    }

    /** Planned runs from..to, by "date|shift" -> main line ids (the calendar views). */
    public java.util.Map<String, Set<Long>> plannedRuns(Connection conn, LocalDate from, LocalDate to) throws SQLException {
        java.util.Map<String, Set<Long>> out = new java.util.HashMap<String, Set<Long>>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT work_date, shift_code, line_id FROM line_run_plan WHERE work_date >= ? AND work_date <= ?")) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.computeIfAbsent(rs.getDate(1).toLocalDate() + "|" + rs.getString(2), k -> new HashSet<Long>())
                            .add(rs.getLong(3));
                }
            }
        }
        return out;
    }

    /** Roster statuses from..to, by "date|shift" -> main line id -> status (DRAFT / CONFIRMED / NOT_RUN). */
    public java.util.Map<String, java.util.Map<Long, String>> rosterStatuses(Connection conn, LocalDate from, LocalDate to)
            throws SQLException {
        java.util.Map<String, java.util.Map<Long, String>> out = new java.util.HashMap<String, java.util.Map<Long, String>>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT work_date, shift_code, line_id, status FROM roster_day WHERE work_date >= ? AND work_date <= ?")) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.computeIfAbsent(rs.getDate(1).toLocalDate() + "|" + rs.getString(2),
                            k -> new java.util.HashMap<Long, String>()).put(rs.getLong(3), rs.getString(4));
                }
            }
        }
        return out;
    }

    /** The plant calendar entry of that date + shift, or null. */
    public DayOff holiday(Connection conn, LocalDate date, String shift) throws SQLException {
        for (DayOff d : holidays(conn, date, date)) {
            if (d.getShiftCode().equals(shift)) {
                return d;
            }
        }
        return null;
    }

    /** Plant calendar entries from..to (inclusive), by date, then shift. */
    public List<DayOff> holidays(Connection conn, LocalDate from, LocalDate to) throws SQLException {
        List<DayOff> out = new ArrayList<DayOff>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT d.work_date, d.shift_code, d.reason_code, d.reason, " + NameColumns.lastFirst("e")
                + " FROM plant_day_off d LEFT JOIN employee e ON e.employee_id = d.created_by "
                + "WHERE d.work_date >= ? AND d.work_date <= ? ORDER BY d.work_date, d.shift_code")) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new DayOff(rs.getDate(1).toLocalDate(), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5)));
                }
            }
        }
        return out;
    }

    public void addHoliday(Connection conn, LocalDate date, String shift, String reasonCode, String note, long by,
                           Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO plant_day_off "
                + "(work_date, shift_code, reason_code, reason, created_by, created_at) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            ps.setString(3, reasonCode);
            ps.setString(4, note);
            ps.setLong(5, by);
            ps.setTimestamp(6, at);
            ps.executeUpdate();
        }
    }

    /** Returns rows removed (0 = it was not there). */
    public int removeHoliday(Connection conn, LocalDate date, String shift) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM plant_day_off WHERE work_date = ? AND shift_code = ?")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            return ps.executeUpdate();
        }
    }

    /** The main lines planned to run on this date + shift. */
    public Set<Long> plannedRuns(Connection conn, LocalDate date, String shift) throws SQLException {
        Set<Long> out = new HashSet<Long>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT line_id FROM line_run_plan WHERE work_date = ? AND shift_code = ?")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1));
                }
            }
        }
        return out;
    }

    public void addRun(Connection conn, long lineId, LocalDate date, String shift, long by, Timestamp at)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO line_run_plan (line_id, work_date, shift_code, planned_by, planned_at) VALUES (?, ?, ?, ?, ?)")) {
            ps.setLong(1, lineId);
            ps.setDate(2, Date.valueOf(date));
            ps.setString(3, shift);
            ps.setLong(4, by);
            ps.setTimestamp(5, at);
            ps.executeUpdate();
        }
    }

    public void removeRun(Connection conn, long lineId, LocalDate date, String shift) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM line_run_plan WHERE line_id = ? AND work_date = ? AND shift_code = ?")) {
            ps.setLong(1, lineId);
            ps.setDate(2, Date.valueOf(date));
            ps.setString(3, shift);
            ps.executeUpdate();
        }
    }
}
