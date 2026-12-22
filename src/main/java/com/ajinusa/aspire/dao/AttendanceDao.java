package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Attendance (owner, 2026-12-10): table attendance_mark holds ONE mark per person per work
 * date + shift, present or absent in the plant, whoever they are placed with (one roster,
 * several, a forklift, or none yet). Marked by hand (source MANUAL) or from the clock-in
 * report (PUNCH). Where a present person works is the roster's business: their slot is
 * "allocated" (RosterService.markPlant / allocate).
 */
public class AttendanceDao {

    /** An active operator of the shift (or with no shift) on no roster that date + shift. */
    public static final class Unplaced {
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final String department;
        private final String mark;
        private final String clockIn;

        Unplaced(long employeeId, String associateId, String name, String department, String mark, String clockIn) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.department = department;
            this.mark = mark;
            this.clockIn = clockIn;
        }

        public long getEmployeeId() { return employeeId; }
        /** ADP Associate ID: for the search box only (no IDs shown on floor screens). */
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        public String getDepartment() { return department; }
        /** PRESENT, ABSENT, or null = not marked yet. */
        public String getMark() { return mark; }
        public boolean isPresent() { return "PRESENT".equals(mark); }
        public boolean isAbsent() { return "ABSENT".equals(mark); }
        /** First clock-in "HH:mm" (punch import), or null. */
        public String getClockIn() { return clockIn; }
    }

    /**
     * ACTIVE operators of this shift or with no shift on record (as the person look-ups),
     * who are on no roster and drive on no roster this date + shift; by name.
     */
    public List<Unplaced> unplaced(Connection conn, LocalDate workDate, String shift) throws SQLException {
        Map<Long, String> punches = new PunchDao().firstPunches(conn, workDate, shift);
        List<Unplaced> out = new ArrayList<Unplaced>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT e.employee_id, e.associate_id, " + NameColumns.lastFirst("e") + ", e.department, m.attendance "
                + "FROM employee e LEFT JOIN attendance_mark m ON m.employee_id = e.employee_id "
                + "AND m.work_date = ? AND m.shift_code = ? "
                + "WHERE e.status = 'ACTIVE' AND e.role_code = 'OPERATOR' "
                + "AND (e.shift_code = ? OR e.shift_code IS NULL) "
                + "AND NOT EXISTS (SELECT 1 FROM roster_assignment a WHERE a.employee_id = e.employee_id "
                + "AND a.work_date = ? AND a.shift_code = ? AND " + RUNNING.replace("#", "a") + ") "
                + "AND NOT EXISTS (SELECT 1 FROM roster_driver d WHERE d.employee_id = e.employee_id "
                + "AND d.work_date = ? AND d.shift_code = ? AND " + RUNNING.replace("#", "d") + ") "
                + "ORDER BY " + NameColumns.last("e") + ", " + NameColumns.first("e") + ", e.employee_id")) {
            Date d = Date.valueOf(workDate);
            ps.setDate(1, d);
            ps.setString(2, shift);
            ps.setString(3, shift);
            ps.setDate(4, d);
            ps.setString(5, shift);
            ps.setDate(6, d);
            ps.setString(7, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong(1);
                    out.add(new Unplaced(id, rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), punches.get(id)));
                }
            }
        }
        return out;
    }

    /**
     * People still "Attendance pending" (owner, 2026-12-21): placed on a section (regular crew,
     * not overtime / swap) or as forklift driver on a roster of this date + shift that runs, and
     * with no mark yet. Each person once.
     */
    public List<Long> pendingPlaced(Connection conn, LocalDate workDate, String shift) throws SQLException {
        List<Long> out = new ArrayList<Long>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT a.employee_id FROM roster_assignment a WHERE a.work_date = ? AND a.shift_code = ? "
                + "AND a.kind = 'REGULAR' AND a.source NOT IN ('OVERTIME', 'SWAP') AND " + RUNNING.replace("#", "a") + " "
                + "AND NOT EXISTS (SELECT 1 FROM attendance_mark m WHERE m.employee_id = a.employee_id "
                + "AND m.work_date = a.work_date AND m.shift_code = a.shift_code) "
                + "UNION "
                + "SELECT d.employee_id FROM roster_driver d WHERE d.work_date = ? AND d.shift_code = ? AND "
                + RUNNING.replace("#", "d") + " "
                + "AND NOT EXISTS (SELECT 1 FROM attendance_mark m WHERE m.employee_id = d.employee_id "
                + "AND m.work_date = d.work_date AND m.shift_code = d.shift_code)")) {
            Date d = Date.valueOf(workDate);
            ps.setDate(1, d);
            ps.setString(2, shift);
            ps.setDate(3, d);
            ps.setString(4, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1));
                }
            }
        }
        return out;
    }

    /** The mark of one person for this date + shift: PRESENT, ABSENT or null. */
    public String mark(Connection conn, long employeeId, LocalDate workDate, String shift) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT attendance FROM attendance_mark WHERE employee_id = ? AND work_date = ? AND shift_code = ?")) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(workDate));
            ps.setString(3, shift);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /** The mark of one person for this date + shift as {attendance, source}, or null = not marked. */
    public String[] markRow(Connection conn, long employeeId, LocalDate workDate, String shift) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT attendance, source FROM attendance_mark "
                + "WHERE employee_id = ? AND work_date = ? AND shift_code = ?")) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(workDate));
            ps.setString(3, shift);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new String[] {rs.getString(1), rs.getString(2)} : null;
            }
        }
    }

    /** Every mark of a date + shift: employee id -> {attendance, source}. */
    public Map<Long, String[]> marks(Connection conn, LocalDate workDate, String shift) throws SQLException {
        Map<Long, String[]> out = new java.util.HashMap<Long, String[]>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT employee_id, attendance, source FROM attendance_mark "
                + "WHERE work_date = ? AND shift_code = ?")) {
            ps.setDate(1, Date.valueOf(workDate));
            ps.setString(2, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.put(rs.getLong(1), new String[] {rs.getString(2), rs.getString(3)});
                }
            }
        }
        return out;
    }

    /** Sets (or replaces) the mark of one person for this date + shift, marked by hand. */
    public void setMark(Connection conn, long employeeId, LocalDate workDate, String shift, String attendance,
                        Long by, Timestamp at) throws SQLException {
        setMark(conn, employeeId, workDate, shift, attendance, "MANUAL", by, at);
    }

    /**
     * Sets (or replaces) the mark of one person for this date + shift.
     *
     * @param source MANUAL (marked by a TL / SV) or PUNCH (from the clock-in report; by = null)
     */
    public void setMark(Connection conn, long employeeId, LocalDate workDate, String shift, String attendance,
                        String source, Long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE attendance_mark SET attendance = ?, source = ?, marked_by = ?, marked_at = ? "
                + "WHERE employee_id = ? AND work_date = ? AND shift_code = ?")) {
            ps.setString(1, attendance);
            ps.setString(2, source);
            setLongOrNull(ps, 3, by);
            ps.setTimestamp(4, at);
            ps.setLong(5, employeeId);
            ps.setDate(6, Date.valueOf(workDate));
            ps.setString(7, shift);
            if (ps.executeUpdate() > 0) {
                return;
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO attendance_mark (work_date, shift_code, employee_id, attendance, source, marked_by, "
                + "marked_at) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            ps.setDate(1, Date.valueOf(workDate));
            ps.setString(2, shift);
            ps.setLong(3, employeeId);
            ps.setString(4, attendance);
            ps.setString(5, source);
            setLongOrNull(ps, 6, by);
            ps.setTimestamp(7, at);
            ps.executeUpdate();
        }
    }

    /** Takes a person's mark away (back to "Attendance pending"). */
    public void clearMark(Connection conn, long employeeId, LocalDate workDate, String shift) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM attendance_mark WHERE employee_id = ? AND work_date = ? AND shift_code = ?")) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(workDate));
            ps.setString(3, shift);
            ps.executeUpdate();
        }
    }

    /**
     * SQL condition "the roster of row # runs" (owner, 2026-12-10: a roster marked "won’t start
     * now" keeps its people, but they are not expected at work, so they count as on no roster).
     * Replace # with the row's alias.
     */
    public static final String RUNNING =
            "NOT EXISTS (SELECT 1 FROM roster_day nr WHERE nr.roster_id = #.roster_id AND nr.status = 'NOT_RUN')";

    /** People on a running roster (sections or forklift) this date + shift. */
    public java.util.Set<Long> onAnyRoster(Connection conn, LocalDate workDate, String shift) throws SQLException {
        java.util.Set<Long> out = new java.util.HashSet<Long>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT a.employee_id FROM roster_assignment a WHERE a.work_date = ? AND a.shift_code = ? "
                + "AND a.kind = 'REGULAR' AND " + RUNNING.replace("#", "a") + " "
                + "UNION SELECT d.employee_id FROM roster_driver d WHERE d.work_date = ? AND d.shift_code = ? AND "
                + RUNNING.replace("#", "d"))) {
            Date d = Date.valueOf(workDate);
            ps.setDate(1, d);
            ps.setString(2, shift);
            ps.setDate(3, d);
            ps.setString(4, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1));
                }
            }
        }
        return out;
    }

    /** True if the person is an ACTIVE operator. */
    public boolean isActiveOperator(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM employee WHERE employee_id = ? AND status = 'ACTIVE' AND role_code = 'OPERATOR'")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    /** True if the person is on any running roster (or drives on one) this date + shift. */
    public boolean onRoster(Connection conn, long employeeId, LocalDate workDate, String shift) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT (SELECT COUNT(*) FROM roster_assignment a WHERE a.employee_id = ? AND a.work_date = ? "
                + "AND a.shift_code = ? AND " + RUNNING.replace("#", "a") + ") "
                + "+ (SELECT COUNT(*) FROM roster_driver d WHERE d.employee_id = ? AND d.work_date = ? "
                + "AND d.shift_code = ? AND " + RUNNING.replace("#", "d") + ") FROM dual")) {
            Date d = Date.valueOf(workDate);
            ps.setLong(1, employeeId);
            ps.setDate(2, d);
            ps.setString(3, shift);
            ps.setLong(4, employeeId);
            ps.setDate(5, d);
            ps.setString(6, shift);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    private static void setLongOrNull(PreparedStatement ps, int i, Long v) throws SQLException {
        if (v == null) {
            ps.setNull(i, java.sql.Types.NUMERIC);
        } else {
            ps.setLong(i, v);
        }
    }

    /** The employee's department as ADP gives it (Home Department Description), or null. */
    public String department(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT department FROM employee WHERE employee_id = ?")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }
}