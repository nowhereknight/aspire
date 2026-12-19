package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import com.ajinusa.aspire.model.AreaRow;

/** SQL for areas, the lines in them and their supervisor per shift. */
public class AreaDao {

    private static final String SELECT = "SELECT a.area_id, a.name, a.active_yn, "
            + "(SELECT COUNT(*) FROM line l WHERE l.area_id = a.area_id AND l.active_yn = 'Y') FROM area a ";

    /** Every area, active first, by name. */
    public List<AreaRow> all(Connection conn) throws SQLException {
        List<AreaRow> out = new ArrayList<AreaRow>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT + "ORDER BY a.active_yn DESC, UPPER(a.name)");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(row(rs));
            }
        }
        return out;
    }

    public AreaRow find(Connection conn, long areaId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SELECT + "WHERE a.area_id = ?")) {
            ps.setLong(1, areaId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? row(rs) : null;
            }
        }
    }

    /** Another area with this name, ignoring case (null = none). */
    public AreaRow findByName(Connection conn, String name, long notAreaId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SELECT + "WHERE UPPER(a.name) = UPPER(?) AND a.area_id <> ?")) {
            ps.setString(1, name);
            ps.setLong(2, notAreaId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? row(rs) : null;
            }
        }
    }

    public long insert(Connection conn, String name) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO area (name) VALUES (?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    public void update(Connection conn, long areaId, String name, boolean active) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE area SET name = ?, active_yn = ? WHERE area_id = ?")) {
            ps.setString(1, name);
            ps.setString(2, active ? "Y" : "N");
            ps.setLong(3, areaId);
            ps.executeUpdate();
        }
    }

    /** Sets (employeeId) or clears (null) the supervisor of an area on a shift. */
    public void setSupervisor(Connection conn, long areaId, String shift, Long employeeId) throws SQLException {
        try (PreparedStatement del = conn.prepareStatement(
                "DELETE FROM area_supervisor WHERE area_id = ? AND shift_code = ?")) {
            del.setLong(1, areaId);
            del.setString(2, shift);
            del.executeUpdate();
        }
        if (employeeId != null) {
            try (PreparedStatement ins = conn.prepareStatement(
                    "INSERT INTO area_supervisor (area_id, shift_code, employee_id) VALUES (?, ?, ?)")) {
                ins.setLong(1, areaId);
                ins.setString(2, shift);
                ins.setLong(3, employeeId);
                ins.executeUpdate();
            }
        }
    }

    /** How many areas this employee supervises (on any shift). */
    public int areasOf(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM area_supervisor WHERE employee_id = ?")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** Puts a line in an area (null = none: a subline then follows the line above). */
    public void setLineArea(Connection conn, long lineId, Long areaId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE line SET area_id = ? WHERE line_id = ?")) {
            if (areaId == null) {
                ps.setNull(1, java.sql.Types.NUMERIC);
            } else {
                ps.setLong(1, areaId);
            }
            ps.setLong(2, lineId);
            ps.executeUpdate();
        }
    }

    private static AreaRow row(ResultSet rs) throws SQLException {
        return new AreaRow(rs.getLong(1), rs.getString(2), "Y".equals(rs.getString(3)), rs.getInt(4));
    }
}
