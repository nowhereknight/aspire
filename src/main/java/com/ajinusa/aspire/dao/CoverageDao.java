package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * SQL for the coverage finder and the single-points-of-failure dashboard (Phase 5,
 * CLAUDE.md "Coverage finder"). Read only.
 */
public class CoverageDao {

    /** A worker with a usable certification on a section (U/O qualified, or L = with supervision). */
    public static final class Candidate {
        public final long employeeId;
        public final String associateId;
        public final String name;
        public final String shiftCode;
        public final String levelCode;
        public final boolean qualified;
        public final LocalDate expiresOn;

        Candidate(long employeeId, String associateId, String name, String shiftCode, String levelCode,
                  boolean qualified, LocalDate expiresOn) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.shiftCode = shiftCode;
            this.levelCode = levelCode;
            this.qualified = qualified;
            this.expiresOn = expiresOn;
        }
    }

    /**
     * ACTIVE employees whose ACTIVE certification on this section is valid on this date
     * (not expired) and is U/O (qualified) or L (with supervision). Terminated people never.
     */
    public List<Candidate> candidates(Connection conn, long sectionId, LocalDate date) throws SQLException {
        List<Candidate> out = new ArrayList<Candidate>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT e.employee_id, e.associate_id, " + NameColumns.lastFirst("e") + ", e.shift_code, "
                + "c.level_code, k.qualified_yn, c.expires_on "
                + "FROM certification c JOIN employee e ON e.employee_id = c.employee_id "
                + "JOIN skill_level k ON k.level_code = c.level_code "
                + "WHERE c.section_id = ? AND c.status = 'ACTIVE' AND e.status = 'ACTIVE' "
                + "AND (c.expires_on IS NULL OR c.expires_on >= ?) "
                + "AND (k.qualified_yn = 'Y' OR c.level_code = 'L')")) {
            ps.setLong(1, sectionId);
            ps.setDate(2, Date.valueOf(date));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Date exp = rs.getDate(7);
                    out.add(new Candidate(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5).trim(), "Y".equals(rs.getString(6)), exp == null ? null : exp.toLocalDate()));
                }
            }
        }
        return out;
    }

    /** Where someone is on the rosters of a date + shift. */
    public static final class Placement {
        public final long employeeId;
        public final String lineName;
        public final String sectionName;
        public final boolean critical;
        public final boolean present;
        public final long sectionId;

        Placement(long employeeId, String lineName, String sectionName, boolean critical, boolean present,
                  long sectionId) {
            this.employeeId = employeeId;
            this.lineName = lineName;
            this.sectionName = sectionName;
            this.critical = critical;
            this.present = present;
            this.sectionId = sectionId;
        }
    }

    /** Every regular roster slot of a date + shift (the line shown is the section's own line). */
    public Map<Long, List<Placement>> placements(Connection conn, LocalDate date, String shift) throws SQLException {
        Map<Long, List<Placement>> out = new HashMap<Long, List<Placement>>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT a.employee_id, l.name, s.name, "
                + "CASE WHEN EXISTS (SELECT 1 FROM station t WHERE t.section_id = s.section_id "
                + "  AND t.active_yn = 'Y' AND t.critical_yn = 'Y') THEN 'Y' ELSE 'N' END, "
                // At work = the person's ONE mark of the day is PRESENT (owner, 2026-12-10).
                + "COALESCE((SELECT m.attendance FROM attendance_mark m WHERE m.employee_id = a.employee_id "
                + "  AND m.work_date = a.work_date AND m.shift_code = a.shift_code), 'ABSENT'), s.section_id "
                + "FROM roster_assignment a JOIN section s ON s.section_id = a.section_id "
                + "JOIN line l ON l.line_id = s.line_id "
                + "WHERE a.work_date = ? AND a.shift_code = ? AND a.kind = 'REGULAR' "
                + "AND " + AttendanceDao.RUNNING.replace("#", "a") + " "   // paused rosters keep people: not placed
                + "ORDER BY a.slot_start")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong(1);
                    List<Placement> list = out.get(id);
                    if (list == null) {
                        list = new ArrayList<Placement>();
                        out.put(id, list);
                    }
                    list.add(new Placement(id, rs.getString(2), rs.getString(3), "Y".equals(rs.getString(4)),
                            "PRESENT".equals(rs.getString(5)), rs.getLong(6)));
                }
            }
        }
        return out;
    }

    /** Experience on a section: last day worked and days worked in the period (confirmed rosters, present). */
    public static final class Experience {
        public final LocalDate lastDay;
        public final int days;

        Experience(LocalDate lastDay, int days) {
            this.lastDay = lastDay;
            this.days = days;
        }
    }

    /** Employee id -> experience on this section from 'from' to 'to' (inclusive). */
    public Map<Long, Experience> experience(Connection conn, long sectionId, LocalDate from, LocalDate to)
            throws SQLException {
        Map<Long, Experience> out = new HashMap<Long, Experience>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT a.employee_id, MAX(a.work_date), COUNT(DISTINCT a.work_date) "
                + "FROM roster_assignment a JOIN roster_day d ON d.roster_id = a.roster_id "
                + "WHERE a.section_id = ? AND a.attendance = 'PRESENT' AND d.status = 'CONFIRMED' "
                + "AND a.work_date BETWEEN ? AND ? GROUP BY a.employee_id")) {
            ps.setLong(1, sectionId);
            ps.setDate(2, Date.valueOf(from));
            ps.setDate(3, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.put(rs.getLong(1), new Experience(rs.getDate(2).toLocalDate(), rs.getInt(3)));
                }
            }
        }
        return out;
    }

    /** A critical section (any ACTIVE critical station) of an active line. */
    public static final class CriticalSection {
        public final long sectionId;
        public final String sectionName;
        public final int minQualified;
        public final long lineId;
        public final String lineName;
        public final String stations;

        CriticalSection(long sectionId, String sectionName, int minQualified, long lineId, String lineName,
                        String stations) {
            this.sectionId = sectionId;
            this.sectionName = sectionName;
            this.minQualified = minQualified;
            this.lineId = lineId;
            this.lineName = lineName;
            this.stations = stations;
        }
    }

    public List<CriticalSection> criticalSections(Connection conn) throws SQLException {
        List<CriticalSection> out = new ArrayList<CriticalSection>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT s.section_id, s.name, s.min_qualified, l.line_id, l.name, "
                + "(SELECT LISTAGG(t.name, ', ') WITHIN GROUP (ORDER BY t.sort_order, t.name) "
                + "   FROM station t WHERE t.section_id = s.section_id AND t.active_yn = 'Y') "
                + "FROM section s JOIN line l ON l.line_id = s.line_id "
                + "WHERE s.active_yn = 'Y' AND l.active_yn = 'Y' AND (EXISTS (SELECT 1 FROM station t "
                + "  WHERE t.section_id = s.section_id AND t.active_yn = 'Y' AND t.critical_yn = 'Y') "
                // A section whose stations need a training works like a critical one (owner, 2026-12-10).
                + "  OR EXISTS (SELECT 1 FROM station t JOIN station_training x ON x.station_id = t.station_id "
                + "  JOIN training g ON g.training_id = x.training_id "
                + "  WHERE t.section_id = s.section_id AND t.active_yn = 'Y' AND g.active_yn = 'Y')) "
                + "ORDER BY l.name, s.name")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new CriticalSection(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getLong(4),
                            rs.getString(5), rs.getString(6)));
                }
            }
        }
        return out;
    }

    /**
     * Qualified people (ACTIVE employee, ACTIVE U/O certification valid on 'today') per
     * section + employee shift: key "sectionId:SHIFT" (shift "" = no shift on record) ->
     * {count, of which expiring on or before 'soon'}.
     */
    /**
     * The qualified people of some sections one by one (for sections needing trainings, owner
     * 2026-12-10: only those holding the trainings count): {sectionId, employeeId} with the shift
     * ("" = none) and expiry, same rules as qualifiedCounts.
     */
    public static final class QualifiedPerson {
        public final long sectionId;
        public final long employeeId;
        public final String shift;
        public final LocalDate expiresOn;

        QualifiedPerson(long sectionId, long employeeId, String shift, LocalDate expiresOn) {
            this.sectionId = sectionId;
            this.employeeId = employeeId;
            this.shift = shift;
            this.expiresOn = expiresOn;
        }
    }

    public List<QualifiedPerson> qualifiedPeople(Connection conn, LocalDate today, java.util.Collection<Long> sectionIds)
            throws SQLException {
        List<QualifiedPerson> out = new ArrayList<QualifiedPerson>();
        if (sectionIds.isEmpty()) {
            return out;
        }
        StringBuilder marks = new StringBuilder();
        for (int i = 0; i < sectionIds.size(); i++) {
            marks.append(i == 0 ? "?" : ", ?");
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT c.section_id, c.employee_id, e.shift_code, c.expires_on "
                + "FROM certification c JOIN employee e ON e.employee_id = c.employee_id "
                + "JOIN skill_level k ON k.level_code = c.level_code "
                + "WHERE c.status = 'ACTIVE' AND e.status = 'ACTIVE' AND k.qualified_yn = 'Y' "
                + "AND (c.expires_on IS NULL OR c.expires_on >= ?) AND c.section_id IN (" + marks + ")")) {
            ps.setDate(1, Date.valueOf(today));
            int i = 2;
            for (Long id : sectionIds) {
                ps.setLong(i++, id);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Date d = rs.getDate(4);
                    String sh = rs.getString(3);
                    out.add(new QualifiedPerson(rs.getLong(1), rs.getLong(2), sh == null ? "" : sh,
                            d == null ? null : d.toLocalDate()));
                }
            }
        }
        return out;
    }

    public Map<String, int[]> qualifiedCounts(Connection conn, LocalDate today, LocalDate soon) throws SQLException {
        Map<String, int[]> out = new HashMap<String, int[]>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT c.section_id, COALESCE(e.shift_code, '-'), COUNT(DISTINCT c.employee_id), "
                + "SUM(CASE WHEN c.expires_on <= ? THEN 1 ELSE 0 END) "
                + "FROM certification c JOIN employee e ON e.employee_id = c.employee_id "
                + "JOIN skill_level k ON k.level_code = c.level_code "
                + "WHERE c.status = 'ACTIVE' AND e.status = 'ACTIVE' AND k.qualified_yn = 'Y' "
                + "AND (c.expires_on IS NULL OR c.expires_on >= ?) "
                + "GROUP BY c.section_id, COALESCE(e.shift_code, '-')")) {
            ps.setDate(1, Date.valueOf(soon));
            ps.setDate(2, Date.valueOf(today));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String shift = rs.getString(2);
                    out.put(rs.getLong(1) + ":" + ("-".equals(shift) ? "" : shift),
                            new int[] {rs.getInt(3), rs.getInt(4)});
                }
            }
        }
        return out;
    }
}
