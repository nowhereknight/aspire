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
 * Attendance list (owner, 2026-12-05; no ADP API): table attendance_mark holds the marks of
 * people of a shift who are on NO roster yet. Marks of people on a roster stay on
 * roster_assignment (RosterService.setAttendance).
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
                + "AND a.work_date = ? AND a.shift_code = ?) "
                + "AND NOT EXISTS (SELECT 1 FROM roster_driver d WHERE d.employee_id = e.employee_id "
                + "AND d.work_date = ? AND d.shift_code = ?) "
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

    /** Sets (or replaces) the mark of one person for this date + shift. */
    public void setMark(Connection conn, long employeeId, LocalDate workDate, String shift, String attendance,
                        Long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE attendance_mark SET attendance = ?, marked_by = ?, marked_at = ? "
                + "WHERE employee_id = ? AND work_date = ? AND shift_code = ?")) {
            ps.setString(1, attendance);
            setLongOrNull(ps, 2, by);
            ps.setTimestamp(3, at);
            ps.setLong(4, employeeId);
            ps.setDate(5, Date.valueOf(workDate));
            ps.setString(6, shift);
            if (ps.executeUpdate() > 0) {
                return;
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO attendance_mark (work_date, shift_code, employee_id, attendance, marked_by, marked_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setDate(1, Date.valueOf(workDate));
            ps.setString(2, shift);
            ps.setLong(3, employeeId);
            ps.setString(4, attendance);
            setLongOrNull(ps, 5, by);
            ps.setTimestamp(6, at);
            ps.executeUpdate();
        }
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

    /** True if the person is on any roster (or drives on one) this date + shift. */
    public boolean onRoster(Connection conn, long employeeId, LocalDate workDate, String shift) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT (SELECT COUNT(*) FROM roster_assignment WHERE employee_id = ? AND work_date = ? AND shift_code = ?) "
                + "+ (SELECT COUNT(*) FROM roster_driver WHERE employee_id = ? AND work_date = ? AND shift_code = ?) FROM dual")) {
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