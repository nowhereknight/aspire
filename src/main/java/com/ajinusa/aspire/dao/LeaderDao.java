package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.ajinusa.aspire.model.LineLeaders;

/** SQL for who leads which line (leader_line, TL rows only) as a whole: the management matrix. */
public class LeaderDao {

    /** Every line with its parent and area, every TL line assignment and every area supervisor. */
    public LineLeaders load(Connection conn) throws SQLException {
        Map<Long, Long> parentOf = new LinkedHashMap<Long, Long>();
        Map<Long, Long> areaOf = new LinkedHashMap<Long, Long>();
        // Lines in an inactive area count as having no area of their own.
        try (PreparedStatement ps = conn.prepareStatement("SELECT l.line_id, l.parent_line_id, "
                + "CASE WHEN a.active_yn = 'Y' THEN l.area_id END "
                + "FROM line l LEFT JOIN area a ON a.area_id = l.area_id ORDER BY l.line_id");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                // Read each value, then ask wasNull() at once (it refers to the last column read).
                long lineId = rs.getLong(1);
                long parent = rs.getLong(2);
                Long parentId = rs.wasNull() ? null : parent;
                long area = rs.getLong(3);
                Long areaId = rs.wasNull() ? null : area;
                parentOf.put(lineId, parentId);
                areaOf.put(lineId, areaId);
            }
        }
        // Valid = still an ACTIVE SV who works that shift (the ADP import can move someone
        // to the other shift; they then stop managing the area on the old one).
        List<LineLeaders.Supervisor> supervisors = new ArrayList<LineLeaders.Supervisor>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT x.area_id, x.shift_code, e.employee_id, e.associate_id, " + NameColumns.lastFirst("e") + ", "
                + "CASE WHEN e.status = 'ACTIVE' AND e.role_code = 'SV' AND e.shift_code = x.shift_code "
                + "THEN 'Y' ELSE 'N' END "
                + "FROM area_supervisor x JOIN employee e ON e.employee_id = x.employee_id");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                supervisors.add(new LineLeaders.Supervisor(rs.getLong(1), rs.getString(2), rs.getLong(3),
                        rs.getString(4), rs.getString(5), "Y".equals(rs.getString(6))));
            }
        }
        List<LineLeaders.Leader> leaders = new ArrayList<LineLeaders.Leader>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT ll.line_id, t.employee_id, t.associate_id, " + NameColumns.lastFirst("t") + ", t.shift_code, "
                + "t.status, t.supervisor_id, "
                + "CASE WHEN s.employee_id IS NULL THEN NULL ELSE " + NameColumns.lastFirst("s") + " END "
                + "FROM leader_line ll JOIN employee t ON t.employee_id = ll.employee_id "
                + "LEFT JOIN employee s ON s.employee_id = t.supervisor_id "
                + "WHERE t.role_code = 'TL' AND t.shift_code IS NOT NULL ORDER BY t.associate_id");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long sup = rs.getLong(7);
                Long supId = rs.wasNull() ? null : sup;
                leaders.add(new LineLeaders.Leader(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), "ACTIVE".equals(rs.getString(6)), supId, rs.getString(8)));
            }
        }
        return new LineLeaders(parentOf, leaders, areaOf, supervisors);
    }

    public void add(Connection conn, long employeeId, long lineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)")) {
            ps.setLong(1, employeeId);
            ps.setLong(2, lineId);
            ps.executeUpdate();
        }
    }

    public void remove(Connection conn, long employeeId, long lineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM leader_line WHERE employee_id = ? AND line_id = ?")) {
            ps.setLong(1, employeeId);
            ps.setLong(2, lineId);
            ps.executeUpdate();
        }
    }
}
