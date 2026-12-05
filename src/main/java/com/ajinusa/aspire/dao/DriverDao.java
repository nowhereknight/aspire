package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.ajinusa.aspire.model.DriverSpot;
import com.ajinusa.aspire.model.RosterDay;

/**
 * SQL for forklift drivers (owner, 2026-12-04): the pool (forklift_driver), the driver of
 * each main line per shift (line_driver) and who drove on each roster (roster_driver).
 */
public class DriverDao {

    /** A driver of the pool. */
    public static final class Driver {
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final String shiftCode;
        private final boolean active;

        Driver(long employeeId, String associateId, String name, String shiftCode, boolean active) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.shiftCode = shiftCode;
            this.active = active;
        }

        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        /** "Last, First". */
        public String getName() { return name; }
        /** null = no shift on record. */
        public String getShiftCode() { return shiftCode; }
        public boolean isActive() { return active; }
    }

    private static final String DRIVER_COLUMNS = "e.employee_id, e.associate_id, " + "%s, e.shift_code, e.status";

    private static String driverColumns() {
        return String.format(DRIVER_COLUMNS, NameColumns.lastFirst("e"));
    }

    private static Driver driver(ResultSet rs) throws SQLException {
        return new Driver(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                "ACTIVE".equals(rs.getString(5)));
    }

    /** The whole pool (terminated people included, so ADMIN can see and remove them), by name. */
    public List<Driver> pool(Connection conn) throws SQLException {
        List<Driver> out = new ArrayList<Driver>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT " + driverColumns()
                + " FROM forklift_driver f JOIN employee e ON e.employee_id = f.employee_id "
                + "ORDER BY " + NameColumns.last("e") + ", " + NameColumns.first("e") + ", e.associate_id");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(driver(rs));
            }
        }
        return out;
    }

    public boolean inPool(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM forklift_driver WHERE employee_id = ?")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    public void addToPool(Connection conn, long employeeId, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO forklift_driver (employee_id, added_by, added_at) VALUES (?, ?, ?)")) {
            ps.setLong(1, employeeId);
            ps.setLong(2, by);
            ps.setTimestamp(3, at);
            ps.executeUpdate();
        }
    }

    /** Takes someone out of the pool, with the lines they drove for. Rosters keep their record. */
    public void removeFromPool(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM line_driver WHERE employee_id = ?")) {
            ps.setLong(1, employeeId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM forklift_driver WHERE employee_id = ?")) {
            ps.setLong(1, employeeId);
            ps.executeUpdate();
        }
    }

    /** "lineId:shift" -> employee_id of every line driver, as stored. */
    public Map<String, Long> assignments(Connection conn) throws SQLException {
        Map<String, Long> out = new LinkedHashMap<String, Long>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT line_id, shift_code, employee_id FROM line_driver");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.put(rs.getLong(1) + ":" + rs.getString(2), rs.getLong(3));
            }
        }
        return out;
    }

    /** Sets (or with null clears) the driver of a line on a shift. */
    public void setAssignment(Connection conn, long lineId, String shift, Long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM line_driver WHERE line_id = ? AND shift_code = ?")) {
            ps.setLong(1, lineId);
            ps.setString(2, shift);
            ps.executeUpdate();
        }
        if (employeeId != null) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO line_driver (line_id, shift_code, employee_id) VALUES (?, ?, ?)")) {
                ps.setLong(1, lineId);
                ps.setString(2, shift);
                ps.setLong(3, employeeId);
                ps.executeUpdate();
            }
        }
    }

    /**
     * The line's driver on this shift, only while still valid: ACTIVE and working that shift
     * (the ADP import can move someone to the other shift). null = none.
     */
    public Driver assigned(Connection conn, long lineId, String shift) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT " + driverColumns()
                + " FROM line_driver d JOIN employee e ON e.employee_id = d.employee_id "
                + "WHERE d.line_id = ? AND d.shift_code = ? AND e.status = 'ACTIVE' AND e.shift_code = d.shift_code")) {
            ps.setLong(1, lineId);
            ps.setString(2, shift);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? driver(rs) : null;
            }
        }
    }

    /**
     * Spares for a date + shift: ACTIVE drivers of the pool working that shift (or with no
     * shift on record) who drive for no line on that shift, and are not marked absent on
     * a roster that date + shift. By name.
     */
    public List<Driver> spares(Connection conn, LocalDate date, String shift) throws SQLException {
        List<Driver> out = new ArrayList<Driver>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT " + driverColumns()
                + " FROM forklift_driver f JOIN employee e ON e.employee_id = f.employee_id "
                + "WHERE e.status = 'ACTIVE' AND (e.shift_code IS NULL OR e.shift_code = ?) "
                + "AND NOT EXISTS (SELECT 1 FROM line_driver d JOIN line l ON l.line_id = d.line_id "
                + "    WHERE d.employee_id = e.employee_id AND d.shift_code = ? AND l.active_yn = 'Y') "
                + "AND NOT EXISTS (SELECT 1 FROM roster_driver r WHERE r.employee_id = e.employee_id "
                + "    AND r.work_date = ? AND r.shift_code = ? AND r.attendance = 'ABSENT' "
                + "    AND r.attendance_src <> 'NONE') "
                + "ORDER BY " + NameColumns.last("e") + ", " + NameColumns.first("e") + ", e.associate_id")) {
            ps.setString(1, shift);
            ps.setString(2, shift);
            ps.setDate(3, Date.valueOf(date));
            ps.setString(4, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(driver(rs));
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ roster rows

    private static final String ROW_SELECT = "SELECT r.driver_row_id, r.employee_id, e.associate_id, %s, "
            + "r.slot_start, r.slot_end, r.kind, r.attendance, r.attendance_src, r.line_id, r.roster_id "
            + "FROM roster_driver r JOIN employee e ON e.employee_id = r.employee_id ";

    private static String rowSelect() {
        return String.format(ROW_SELECT, NameColumns.lastFirst("e"));
    }

    /** A roster row with the line it serves and its roster. */
    public static final class RowAt {
        public final DriverSpot.Row row;
        public final long lineId;
        public final long rosterId;

        RowAt(DriverSpot.Row row, long lineId, long rosterId) {
            this.row = row;
            this.lineId = lineId;
            this.rosterId = rosterId;
        }
    }

    private static RowAt rowAt(ResultSet rs) throws SQLException {
        return new RowAt(new DriverSpot.Row(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                rs.getInt(5), rs.getInt(6), rs.getString(7), rs.getString(8), rs.getString(9)),
                rs.getLong(10), rs.getLong(11));
    }

    /** Every driver row of a roster, by start time. */
    public List<RowAt> rows(Connection conn, long rosterId) throws SQLException {
        List<RowAt> out = new ArrayList<RowAt>();
        try (PreparedStatement ps = conn.prepareStatement(rowSelect()
                + "WHERE r.roster_id = ? ORDER BY r.line_id, r.slot_start, r.driver_row_id")) {
            ps.setLong(1, rosterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rowAt(rs));
                }
            }
        }
        return out;
    }

    /** The rows of one driver on every roster of a date + shift. */
    public List<RowAt> rowsOfDriver(Connection conn, LocalDate date, String shift, long employeeId)
            throws SQLException {
        List<RowAt> out = new ArrayList<RowAt>();
        try (PreparedStatement ps = conn.prepareStatement(rowSelect()
                + "WHERE r.work_date = ? AND r.shift_code = ? AND r.employee_id = ? "
                + "ORDER BY r.roster_id, r.line_id, r.slot_start")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            ps.setLong(3, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rowAt(rs));
                }
            }
        }
        return out;
    }

    public RowAt row(Connection conn, long rowId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(rowSelect() + "WHERE r.driver_row_id = ?")) {
            ps.setLong(1, rowId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rowAt(rs) : null;
            }
        }
    }

    /**
     * Puts a driver on a roster for a line. Not marked yet = ABSENT "attendance pending";
     * someone who already clocked in for the shift is PRESENT at once (as on the roster).
     */
    public long insertRow(Connection conn, RosterDay day, long lineId, long employeeId, int slotStart, int slotEnd,
                          String kind, boolean present, Long by, Timestamp at) throws SQLException {
        String attendance = present ? "PRESENT" : "ABSENT";
        String src = present ? "MANUAL" : "NONE";
        // One person, one fact (owner, 2026-12-04: shared-crew lines share their driver, and the
        // second line's row came in "attendance pending" although the driver was marked present
        // on the first): a mark the driver already has on another row of this date + shift
        // (by hand or from the clock-in report) is taken over.
        String[] known = present ? null : markedAttendance(conn, day, employeeId);
        if (known != null) {
            attendance = known[0];
            src = known[1];
        } else if (!present && new PunchDao().clockedIn(conn, employeeId, day.getWorkDate(), day.getShiftCode())) {
            attendance = "PRESENT";
            src = "PUNCH";
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO roster_driver (roster_id, work_date, shift_code, line_id, employee_id, slot_start, "
                + "slot_end, kind, attendance, attendance_src, updated_by, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", new String[] {"DRIVER_ROW_ID"})) {
            ps.setLong(1, day.getRosterId());
            ps.setDate(2, Date.valueOf(day.getWorkDate()));
            ps.setString(3, day.getShiftCode());
            ps.setLong(4, lineId);
            ps.setLong(5, employeeId);
            ps.setInt(6, slotStart);
            ps.setInt(7, slotEnd);
            ps.setString(8, kind);
            ps.setString(9, attendance);
            ps.setString(10, src);
            if (by == null) {
                ps.setNull(11, java.sql.Types.NUMERIC);
            } else {
                ps.setLong(11, by);
            }
            ps.setTimestamp(12, at);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    /** Moves a line's driver rows from one roster to another of the same date + shift (shared roster split). */
    public int moveRows(Connection conn, long fromRosterId, long toRosterId, long lineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_driver SET roster_id = ? WHERE roster_id = ? AND line_id = ?")) {
            ps.setLong(1, toRosterId);
            ps.setLong(2, fromRosterId);
            ps.setLong(3, lineId);
            return ps.executeUpdate();
        }
    }

    /**
     * The attendance a driver is already marked with on any row of this date + shift, as
     * {attendance, source}; null = not marked anywhere yet (only "attendance pending" rows).
     */
    private String[] markedAttendance(Connection conn, RosterDay day, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT attendance, attendance_src FROM roster_driver "
                + "WHERE work_date = ? AND shift_code = ? AND employee_id = ? AND attendance_src <> 'NONE' "
                + "ORDER BY updated_at DESC")) {
            ps.setDate(1, Date.valueOf(day.getWorkDate()));
            ps.setString(2, day.getShiftCode());
            ps.setLong(3, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new String[] {rs.getString(1), rs.getString(2)} : null;
            }
        }
    }

    /** A driver's attendance on every roster of a date + shift (one person, one fact). */
    public int updateAttendance(Connection conn, LocalDate date, String shift, long employeeId, String attendance,
                                String src, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_driver SET attendance = ?, attendance_src = ?, updated_by = ?, updated_at = ? "
                + "WHERE work_date = ? AND shift_code = ? AND employee_id = ?")) {
            ps.setString(1, attendance);
            ps.setString(2, src);
            ps.setLong(3, by);
            ps.setTimestamp(4, at);
            ps.setDate(5, Date.valueOf(date));
            ps.setString(6, shift);
            ps.setLong(7, employeeId);
            return ps.executeUpdate();
        }
    }

    public void setSlotEnd(Connection conn, long rowId, int slotEnd, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_driver SET slot_end = ?, updated_by = ?, updated_at = ? WHERE driver_row_id = ?")) {
            ps.setInt(1, slotEnd);
            ps.setLong(2, by);
            ps.setTimestamp(3, at);
            ps.setLong(4, rowId);
            ps.executeUpdate();
        }
    }

    public void deleteRow(Connection conn, long rowId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM roster_driver WHERE driver_row_id = ?")) {
            ps.setLong(1, rowId);
            ps.executeUpdate();
        }
    }

    /** Every driver row of a roster (line not running that day). Returns how many. */
    public int deleteRows(Connection conn, long rosterId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM roster_driver WHERE roster_id = ?")) {
            ps.setLong(1, rosterId);
            return ps.executeUpdate();
        }
    }

    /**
     * After a clock-in import (as PunchDao.applyToRosters): driver rows nobody marked by hand
     * become PRESENT (clocked in) or ABSENT "No clock-in"; MANUAL marks are left alone.
     */
    public void applyPunches(Connection conn, LocalDate workDate, String shift, Timestamp at) throws SQLException {
        String punched = "EXISTS (SELECT 1 FROM clock_punch p WHERE p.employee_id = roster_driver.employee_id "
                + "AND p.work_date = roster_driver.work_date AND p.shift_code = roster_driver.shift_code)";
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_driver SET attendance = 'PRESENT', attendance_src = 'PUNCH', updated_at = ? "
                + "WHERE work_date = ? AND shift_code = ? AND attendance_src IN ('NONE', 'PUNCH') "
                + "AND attendance <> 'PRESENT' AND " + punched)) {
            ps.setTimestamp(1, at);
            ps.setDate(2, Date.valueOf(workDate));
            ps.setString(3, shift);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_driver SET attendance = 'ABSENT', attendance_src = 'PUNCH', updated_at = ? "
                + "WHERE work_date = ? AND shift_code = ? "
                + "AND (attendance_src = 'NONE' OR (attendance_src = 'PUNCH' AND attendance <> 'ABSENT')) "
                + "AND NOT " + punched)) {
            ps.setTimestamp(1, at);
            ps.setDate(2, Date.valueOf(workDate));
            ps.setString(3, shift);
            ps.executeUpdate();
        }
    }
}
