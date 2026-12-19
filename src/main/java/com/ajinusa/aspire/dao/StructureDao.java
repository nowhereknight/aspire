package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.model.StationRow;

/**
 * SQL for the plant structure: line -> section -> station.
 * Nothing is ever deleted; active_yn = 'N' hides a row instead.
 */
public class StructureDao {

    // ------------------------------------------------------------ lines

    private static final String LINE_SELECT =
            "SELECT l.line_id, l.line_code, l.name, l.parent_line_id, p.name, l.active_yn, "
            + "(SELECT COUNT(*) FROM section s WHERE s.line_id = l.line_id), l.part_type "
            + "FROM line l LEFT JOIN line p ON p.line_id = l.parent_line_id ";

    /** Every line and subline (active or not), in display order. */
    public List<LineRow> allLines(Connection conn) throws SQLException {
        Map<Long, List<String>> models = new HashMap<Long, List<String>>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT line_id, model FROM line_model ORDER BY line_id, model");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                List<String> list = models.get(rs.getLong(1));
                if (list == null) {
                    list = new ArrayList<String>();
                    models.put(rs.getLong(1), list);
                }
                list.add(rs.getString(2));
            }
        }
        List<LineRow> out = new ArrayList<LineRow>();
        try (PreparedStatement ps = conn.prepareStatement(LINE_SELECT + "ORDER BY l.sort_order, l.line_code");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(toLine(rs, models.get(rs.getLong(1))));
            }
        }
        return out;
    }

    /**
     * Shared crews (Phase 7, owner 2026-12-03): main line_id -> the main line it shares its
     * crew with (the one whose roster holds both). Lines with their own crew are not listed.
     */
    public Map<Long, Long> crewWith(Connection conn) throws SQLException {
        Map<Long, Long> out = new HashMap<Long, Long>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT line_id, crew_with_line_id FROM line WHERE crew_with_line_id IS NOT NULL");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.put(rs.getLong(1), rs.getLong(2));
            }
        }
        return out;
    }

    /** Sets (or clears: null) the main line a line shares its crew with. */
    public void setCrewWith(Connection conn, long lineId, Long withLineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE line SET crew_with_line_id = ? WHERE line_id = ?")) {
            if (withLineId == null) {
                ps.setNull(1, java.sql.Types.NUMERIC);
            } else {
                ps.setLong(1, withLineId);
            }
            ps.setLong(2, lineId);
            ps.executeUpdate();
        }
    }

    /** One line, or null. */
    public LineRow findLine(Connection conn, long lineId) throws SQLException {
        return oneLine(conn, LINE_SELECT + "WHERE l.line_id = ?", lineId);
    }

    /** One line by its code, or null. */
    public LineRow findLineByCode(Connection conn, String lineCode) throws SQLException {
        return oneLine(conn, LINE_SELECT + "WHERE l.line_code = ?", lineCode);
    }

    private LineRow oneLine(Connection conn, String sql, Object key) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? toLine(rs, modelsOf(conn, rs.getLong(1))) : null;
            }
        }
    }

    /** Every model used by any line, alphabetical (the "Edit line" model list, owner 2026-12-02). */
    public List<String> allModels(Connection conn) throws SQLException {
        List<String> out = new ArrayList<String>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT DISTINCT model FROM line_model ORDER BY model");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(rs.getString(1));
            }
        }
        return out;
    }

    /** The models a line has of its own, in alphabetical order. */
    public List<String> modelsOf(Connection conn, long lineId) throws SQLException {
        List<String> out = new ArrayList<String>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT model FROM line_model WHERE line_id = ? ORDER BY model")) {
            ps.setLong(1, lineId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getString(1));
                }
            }
        }
        return out;
    }

    /** Replaces a line's own models (empty = none of its own). */
    public void replaceModels(Connection conn, long lineId, Collection<String> models) throws SQLException {
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM line_model WHERE line_id = ?")) {
            del.setLong(1, lineId);
            del.executeUpdate();
        }
        try (PreparedStatement ins = conn.prepareStatement("INSERT INTO line_model (line_id, model) VALUES (?, ?)")) {
            for (String m : models) {
                ins.setLong(1, lineId);
                ins.setString(2, m);
                ins.addBatch();
            }
            ins.executeBatch();
        }
    }

    /** Sets (or clears, with null) a line's own part type. */
    public void updatePartType(Connection conn, long lineId, String partType) throws SQLException {
        update(conn, "UPDATE line SET part_type = ? WHERE line_id = ?", partType, lineId);
    }

    public long insertLine(Connection conn, String lineCode, String name) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO line (line_code, name) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, lineCode);
            ps.setString(2, name);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    public void updateLineName(Connection conn, long lineId, String name) throws SQLException {
        update(conn, "UPDATE line SET name = ? WHERE line_id = ?", name, lineId);
    }

    /** Sets (or clears, with null) the parent of a subline. */
    public void updateLineParent(Connection conn, long lineId, Long parentLineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE line SET parent_line_id = ? WHERE line_id = ?")) {
            AuditDao.setLong(ps, 1, parentLineId);
            ps.setLong(2, lineId);
            ps.executeUpdate();
        }
    }

    public void updateLineActive(Connection conn, long lineId, boolean active) throws SQLException {
        update(conn, "UPDATE line SET active_yn = ? WHERE line_id = ?", yn(active), lineId);
    }

    private static LineRow toLine(ResultSet rs, List<String> models) throws SQLException {
        long parent = rs.getLong(4);
        Long parentId = rs.wasNull() ? null : parent;
        return new LineRow(rs.getLong(1), rs.getString(2), rs.getString(3), parentId, rs.getString(5),
                "Y".equals(rs.getString(6)), rs.getInt(7), rs.getString(8), models);
    }

    // ------------------------------------------------------------ sections

    private static final String SECTION_SELECT =
            "SELECT s.section_id, s.line_id, s.section_code, s.name, "
            // A section is critical when any of its ACTIVE stations is (owner, 2026-11-24).
            + "CASE WHEN EXISTS (SELECT 1 FROM station c WHERE c.section_id = s.section_id AND c.active_yn = 'Y' "
            + "AND c.critical_yn = 'Y') THEN 'Y' ELSE 'N' END, s.min_qualified, s.active_yn, "
            + "(SELECT COUNT(*) FROM station t WHERE t.section_id = s.section_id), "
            + "(SELECT GROUP_CONCAT(t.name ORDER BY t.sort_order, t.name SEPARATOR ', ') "
            + "   FROM station t WHERE t.section_id = s.section_id AND t.active_yn = 'Y'), "
            // Kinds of work (owner, 2026-12-01): one active station of a kind tags the section.
            + kind("buffing_yn") + ", " + kind("welding_yn") + ", " + kind("taping_yn") + ", " + kind("co2_yn") + ", "
            + "s.max_people, s.optional_yn "
            + "FROM section s ";

    /** 'Y' if any active station of the section has this kind flag. Fixed column names only. */
    private static String kind(String column) {
        return "CASE WHEN EXISTS (SELECT 1 FROM station k WHERE k.section_id = s.section_id AND k.active_yn = 'Y' "
                + "AND k." + column + " = 'Y') THEN 'Y' ELSE 'N' END";
    }

    /** All sections of a line (active or not), in display order. */
    public List<SectionRow> sectionsOfLine(Connection conn, long lineId) throws SQLException {
        List<SectionRow> out = new ArrayList<SectionRow>();
        try (PreparedStatement ps = conn.prepareStatement(
                SECTION_SELECT + "WHERE s.line_id = ? ORDER BY s.sort_order, s.section_code")) {
            ps.setLong(1, lineId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(toSection(rs));
                }
            }
        }
        return out;
    }

    public SectionRow findSection(Connection conn, long sectionId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SECTION_SELECT + "WHERE s.section_id = ?")) {
            ps.setLong(1, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? toSection(rs) : null;
            }
        }
    }

    public SectionRow findSectionByCode(Connection conn, long lineId, String sectionCode) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                SECTION_SELECT + "WHERE s.line_id = ? AND s.section_code = ?")) {
            ps.setLong(1, lineId);
            ps.setString(2, sectionCode);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? toSection(rs) : null;
            }
        }
    }

    public long insertSection(Connection conn, long lineId, String sectionCode, String name) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO section (line_id, section_code, name) VALUES (?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, lineId);
            ps.setString(2, sectionCode);
            ps.setString(3, name);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    public void updateSectionName(Connection conn, long sectionId, String name) throws SQLException {
        update(conn, "UPDATE section SET name = ? WHERE section_id = ?", name, sectionId);
    }

    /** The ADMIN settings of a section: minimum qualified per shift, active (critical comes from its stations). */
    public void updateSectionSettings(Connection conn, long sectionId, int minQualified, boolean active)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE section SET min_qualified = ?, active_yn = ? WHERE section_id = ?")) {
            ps.setInt(1, minQualified);
            ps.setString(2, yn(active));
            ps.setLong(3, sectionId);
            ps.executeUpdate();
        }
    }

    /** People on the section at the same time on a roster: 1, or 2 (owner, 2026-12-03). */
    public void updateSectionMaxPeople(Connection conn, long sectionId, int maxPeople) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE section SET max_people = ? WHERE section_id = ?")) {
            ps.setInt(1, maxPeople);
            ps.setLong(2, sectionId);
            ps.executeUpdate();
        }
    }

    /** Optional section (owner, 2026-12-04): may be left empty on a roster, no alarm, no block. */
    public void updateSectionOptional(Connection conn, long sectionId, boolean optional) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE section SET optional_yn = ? WHERE section_id = ?")) {
            ps.setString(1, yn(optional));
            ps.setLong(2, sectionId);
            ps.executeUpdate();
        }
    }

    private static SectionRow toSection(ResultSet rs) throws SQLException {
        SectionRow s = new SectionRow(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                "Y".equals(rs.getString(5)), rs.getInt(6), "Y".equals(rs.getString(7)), rs.getInt(8),
                rs.getString(9));
        s.setKinds("Y".equals(rs.getString(10)), "Y".equals(rs.getString(11)), "Y".equals(rs.getString(12)));
        s.setCo2("Y".equals(rs.getString(13)));
        s.setMaxPeople(rs.getInt(14));
        s.setOptional("Y".equals(rs.getString(15)));
        return s;
    }

    // ------------------------------------------------------------ stations

    private static final String STATION_SELECT =
            "SELECT station_id, section_id, station_code, name, critical_yn, active_yn, "
            + "buffing_yn, welding_yn, taping_yn, descriptor, critical_reason, co2_yn FROM station ";

    public List<StationRow> stationsOfSection(Connection conn, long sectionId) throws SQLException {
        List<StationRow> out = new ArrayList<StationRow>();
        try (PreparedStatement ps = conn.prepareStatement(
                STATION_SELECT + "WHERE section_id = ? ORDER BY sort_order, station_code")) {
            ps.setLong(1, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(toStation(rs));
                }
            }
        }
        return out;
    }

    public StationRow findStation(Connection conn, long stationId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(STATION_SELECT + "WHERE station_id = ?")) {
            ps.setLong(1, stationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? toStation(rs) : null;
            }
        }
    }

    public StationRow findStationByCode(Connection conn, long sectionId, String stationCode) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                STATION_SELECT + "WHERE section_id = ? AND station_code = ?")) {
            ps.setLong(1, sectionId);
            ps.setString(2, stationCode);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? toStation(rs) : null;
            }
        }
    }

    public long insertStation(Connection conn, long sectionId, String stationCode, String name) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO station (section_id, station_code, name) VALUES (?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, sectionId);
            ps.setString(2, stationCode);
            ps.setString(3, name);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    public void updateStationName(Connection conn, long stationId, String name) throws SQLException {
        update(conn, "UPDATE station SET name = ? WHERE station_id = ?", name, stationId);
    }

    public void updateStationActive(Connection conn, long stationId, boolean active) throws SQLException {
        update(conn, "UPDATE station SET active_yn = ? WHERE station_id = ?", yn(active), stationId);
    }

    /** Saves what ADMIN sets on a station: critical (+ reason), the three kinds of work and the descriptor. */
    public void updateStationDetails(Connection conn, long stationId, boolean critical, String criticalReason,
                                     boolean buffing, boolean welding, boolean taping, boolean co2, String descriptor)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE station SET critical_yn = ?, critical_reason = ?, "
                + "buffing_yn = ?, welding_yn = ?, taping_yn = ?, co2_yn = ?, descriptor = ? WHERE station_id = ?")) {
            ps.setString(1, yn(critical));
            ps.setString(2, criticalReason);
            ps.setString(3, yn(buffing));
            ps.setString(4, yn(welding));
            ps.setString(5, yn(taping));
            ps.setString(6, yn(co2));
            ps.setString(7, descriptor);
            ps.setLong(8, stationId);
            ps.executeUpdate();
        }
    }

    private static StationRow toStation(ResultSet rs) throws SQLException {
        StationRow st = new StationRow(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                "Y".equals(rs.getString(5)), "Y".equals(rs.getString(6)));
        st.setKinds("Y".equals(rs.getString(7)), "Y".equals(rs.getString(8)), "Y".equals(rs.getString(9)),
                rs.getString(10));
        st.setCriticalReason(rs.getString(11));
        st.setCo2("Y".equals(rs.getString(12)));
        return st;
    }

    // ------------------------------------------------------------ helpers

    private static void update(Connection conn, String sql, String value, long id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, value);
            ps.setLong(2, id);
            ps.executeUpdate();
        }
    }

    private static String yn(boolean b) {
        return b ? "Y" : "N";
    }
}
