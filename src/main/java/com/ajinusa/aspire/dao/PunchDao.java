package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Clock-in punches (Phase 5): table clock_punch. One row per employee + clock-in
 * moment; each punch belongs to a work date + shift (worked out by PunchImportService
 * from the shift start times). Re-importing the same punch changes nothing.
 */
public class PunchDao {

    /** True once any clock-in was ever imported (settings screen: the clock-in windows are "In use"). */
    public boolean any(Connection conn) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM clock_punch");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1) > 0;
        }
    }

    /** True if this exact punch is already stored. */
    public boolean exists(Connection conn, long employeeId, LocalDateTime at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM clock_punch WHERE employee_id = ? AND punch_at = ?")) {
            ps.setLong(1, employeeId);
            ps.setTimestamp(2, Timestamp.valueOf(at));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    public void insert(Connection conn, long employeeId, LocalDateTime at, LocalDate workDate, String shift,
                       long importId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO clock_punch (employee_id, punch_at, work_date, shift_code, import_id) "
                + "VALUES (?, ?, ?, ?, ?)")) {
            ps.setLong(1, employeeId);
            ps.setTimestamp(2, Timestamp.valueOf(at));
            ps.setDate(3, Date.valueOf(workDate));
            ps.setString(4, shift);
            ps.setLong(5, importId);
            ps.executeUpdate();
        }
    }

    /** True if the employee clocked in for this work date + shift. */
    public boolean clockedIn(Connection conn, long employeeId, LocalDate workDate, String shift) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM clock_punch WHERE employee_id = ? AND work_date = ? AND shift_code = ?")) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(workDate));
            ps.setString(3, shift);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    /** Employee id -> first clock-in time ("HH:mm") for this work date + shift. */
    public Map<Long, String> firstPunches(Connection conn, LocalDate workDate, String shift) throws SQLException {
        Map<Long, String> out = new HashMap<Long, String>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT employee_id, MIN(punch_at) FROM clock_punch WHERE work_date = ? AND shift_code = ? "
                + "GROUP BY employee_id")) {
            ps.setDate(1, Date.valueOf(workDate));
            ps.setString(2, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    LocalDateTime t = rs.getTimestamp(2).toLocalDateTime();
                    out.put(rs.getLong(1), String.format("%02d:%02d", t.getHour(), t.getMinute()));
                }
            }
        }
        return out;
    }

    /** How many people clocked in for this work date + shift (0 = no report imported for it yet). */
    public int count(Connection conn, LocalDate workDate, String shift) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(DISTINCT employee_id) FROM clock_punch WHERE work_date = ? AND shift_code = ?")) {
            ps.setDate(1, Date.valueOf(workDate));
            ps.setString(2, shift);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** Someone who clocked in but is on no roster that work date + shift (GREY flag). */
    public static final class NotPlaced {
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final String department;
        private final String clockIn;

        NotPlaced(long employeeId, String associateId, String name, String department, String clockIn) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.department = department;
            this.clockIn = clockIn;
        }

        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        public String getDepartment() { return department; }
        /** First clock-in, "HH:mm". */
        public String getClockIn() { return clockIn; }
    }

    /**
     * GREY flag: ACTIVE operators who clocked in for this work date + shift and are on
     * no roster (any line) that date + shift, earliest clock-in first.
     */
    public List<NotPlaced> notPlaced(Connection conn, LocalDate workDate, String shift) throws SQLException {
        List<NotPlaced> out = new ArrayList<NotPlaced>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT e.employee_id, e.associate_id, " + NameColumns.lastFirst("e") + ", e.department, "
                + "MIN(p.punch_at) FROM clock_punch p JOIN employee e ON e.employee_id = p.employee_id "
                + "WHERE p.work_date = ? AND p.shift_code = ? AND e.status = 'ACTIVE' AND e.role_code = 'OPERATOR' "
                + "AND NOT EXISTS (SELECT 1 FROM roster_assignment a WHERE a.employee_id = e.employee_id "
                + "AND a.work_date = p.work_date AND a.shift_code = p.shift_code) "
                // Forklift drivers on a roster that day are placed too (owner, 2026-12-04).
                + "AND NOT EXISTS (SELECT 1 FROM roster_driver d WHERE d.employee_id = e.employee_id "
                + "AND d.work_date = p.work_date AND d.shift_code = p.shift_code) "
                + "GROUP BY e.employee_id, e.associate_id, " + NameColumns.last("e") + ", " + NameColumns.first("e")
                + ", e.department ORDER BY MIN(p.punch_at), e.associate_id")) {
            ps.setDate(1, Date.valueOf(workDate));
            ps.setString(2, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    LocalDateTime t = rs.getTimestamp(5).toLocalDateTime();
                    out.add(new NotPlaced(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            String.format("%02d:%02d", t.getHour(), t.getMinute())));
                }
            }
        }
        return out;
    }

    /**
     * After an import: everyone on a roster of this work date + shift whose attendance
     * nobody marked by hand (source NONE) or that came from punches before is set from
     * the punches: clocked in = PRESENT, not clocked in = ABSENT ("No clock-in"); source
     * PUNCH. Marks a TL made by hand (MANUAL) are left alone. Regular slots only (cover
     * slots are lunch relief, always present). Returns {present, absent} rows changed.
     */
    public int[] applyToRosters(Connection conn, LocalDate workDate, String shift, Timestamp at) throws SQLException {
        int present;
        int absent;
        String punched = "EXISTS (SELECT 1 FROM clock_punch p WHERE p.employee_id = roster_assignment.employee_id "
                + "AND p.work_date = roster_assignment.work_date AND p.shift_code = roster_assignment.shift_code)";
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_assignment SET attendance = 'PRESENT', attendance_src = 'PUNCH', updated_at = ? "
                + "WHERE work_date = ? AND shift_code = ? AND kind = 'REGULAR' AND attendance_src IN ('NONE', 'PUNCH') "
                + "AND attendance <> 'PRESENT' AND " + punched)) {
            ps.setTimestamp(1, at);
            ps.setDate(2, Date.valueOf(workDate));
            ps.setString(3, shift);
            present = ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_assignment SET attendance = 'ABSENT', attendance_src = 'PUNCH', updated_at = ? "
                + "WHERE work_date = ? AND shift_code = ? AND kind = 'REGULAR' "
                + "AND (attendance_src = 'NONE' OR (attendance_src = 'PUNCH' AND attendance <> 'ABSENT')) "
                + "AND NOT " + punched)) {
            ps.setTimestamp(1, at);
            ps.setDate(2, Date.valueOf(workDate));
            ps.setString(3, shift);
            absent = ps.executeUpdate();
        }
        return new int[] {present, absent};
    }
}
