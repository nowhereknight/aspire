package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * SQL for the read-only reports (Phase 6, CLAUDE.md "Reports"): line training matrix,
 * expiring certifications and days worked per section.
 */
public class ReportDao {

    /** One current certification (ACTIVE, expired or not, or PENDING) on a section of a line family. */
    public static final class MatrixCert {
        public final long employeeId;
        public final String associateId;
        public final String name;
        public final String shiftCode;
        public final long sectionId;
        public final String status;
        public final String levelCode;
        public final boolean qualifiedLevel;
        public final LocalDate expiresOn;

        MatrixCert(long employeeId, String associateId, String name, String shiftCode, long sectionId, String status,
                   String levelCode, boolean qualifiedLevel, LocalDate expiresOn) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.shiftCode = shiftCode;
            this.sectionId = sectionId;
            this.status = status;
            this.levelCode = levelCode;
            this.qualifiedLevel = qualifiedLevel;
            this.expiresOn = expiresOn;
        }
    }

    /**
     * ACTIVE and PENDING certifications of ACTIVE employees on the active sections of a main
     * line and its sublines. shift: null = everyone; else that shift plus people with no
     * shift on record (they may work either).
     */
    public List<MatrixCert> matrixCerts(Connection conn, long mainLineId, String shift) throws SQLException {
        List<MatrixCert> out = new ArrayList<MatrixCert>();
        String sql = "SELECT e.employee_id, e.associate_id, " + NameColumns.lastFirst("e") + ", e.shift_code, "
                + "c.section_id, c.status, c.level_code, k.qualified_yn, c.expires_on "
                + "FROM certification c JOIN employee e ON e.employee_id = c.employee_id "
                + "JOIN skill_level k ON k.level_code = c.level_code "
                + "JOIN section s ON s.section_id = c.section_id JOIN line l ON l.line_id = s.line_id "
                + "WHERE (l.line_id = ? OR l.parent_line_id = ?) AND s.active_yn = 'Y' AND l.active_yn = 'Y' "
                + "AND c.status IN ('ACTIVE', 'PENDING') AND e.status = 'ACTIVE' "
                + (shift != null ? "AND (e.shift_code = ? OR e.shift_code IS NULL) " : "")
                + "ORDER BY 3, e.associate_id";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, mainLineId);
            ps.setLong(2, mainLineId);
            if (shift != null) {
                ps.setString(3, shift);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Date exp = rs.getDate(9);
                    out.add(new MatrixCert(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getLong(5), rs.getString(6), rs.getString(7).trim(), "Y".equals(rs.getString(8)),
                            exp == null ? null : exp.toLocalDate()));
                }
            }
        }
        return out;
    }

    /** A certification that expires soon or has expired (still ACTIVE: not yet recertified). */
    public static final class Expiring {
        public final long certificationId;
        public final long employeeId;
        public final String associateId;
        public final String name;
        public final String shiftCode;
        public final long mainLineId;
        public final String mainLineName;
        public final String lineName;
        public final String sectionName;
        public final String levelCode;
        public final LocalDate expiresOn;
        public final boolean recertWaiting;

        Expiring(long certificationId, long employeeId, String associateId, String name, String shiftCode,
                 long mainLineId, String mainLineName, String lineName, String sectionName, String levelCode,
                 LocalDate expiresOn, boolean recertWaiting) {
            this.certificationId = certificationId;
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.shiftCode = shiftCode;
            this.mainLineId = mainLineId;
            this.mainLineName = mainLineName;
            this.lineName = lineName;
            this.sectionName = sectionName;
            this.levelCode = levelCode;
            this.expiresOn = expiresOn;
            this.recertWaiting = recertWaiting;
        }
    }

    /**
     * ACTIVE certifications of ACTIVE employees, on active sections, that expire on or before
     * 'until' (already expired ones included), soonest first. mainLineId null = every line.
     */
    public List<Expiring> expiring(Connection conn, LocalDate until, Long mainLineId) throws SQLException {
        List<Expiring> out = new ArrayList<Expiring>();
        String sql = "SELECT c.cert_id, e.employee_id, e.associate_id, " + NameColumns.lastFirst("e") + ", "
                + "e.shift_code, COALESCE(p.line_id, l.line_id), COALESCE(p.name, l.name), l.name, s.name, "
                + "c.level_code, c.expires_on, "
                + "CASE WHEN EXISTS (SELECT 1 FROM certification n WHERE n.employee_id = c.employee_id "
                + "  AND n.section_id = c.section_id AND n.status = 'PENDING') THEN 'Y' ELSE 'N' END "
                + "FROM certification c JOIN employee e ON e.employee_id = c.employee_id "
                + "JOIN section s ON s.section_id = c.section_id JOIN line l ON l.line_id = s.line_id "
                + "LEFT JOIN line p ON p.line_id = l.parent_line_id "
                + "WHERE c.status = 'ACTIVE' AND e.status = 'ACTIVE' AND s.active_yn = 'Y' AND l.active_yn = 'Y' "
                + "AND c.expires_on IS NOT NULL AND c.expires_on <= ? "
                + (mainLineId != null ? "AND (l.line_id = ? OR l.parent_line_id = ?) " : "")
                + "ORDER BY c.expires_on, 7, 4";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(until));
            if (mainLineId != null) {
                ps.setLong(2, mainLineId);
                ps.setLong(3, mainLineId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new Expiring(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getLong(6), rs.getString(7), rs.getString(8), rs.getString(9),
                            rs.getString(10).trim(), rs.getDate(11).toLocalDate(), "Y".equals(rs.getString(12))));
                }
            }
        }
        return out;
    }

    /** Days a worker worked on one section in a period. */
    public static final class DaysWorked {
        public final long sectionId;
        public final String lineName;
        public final String sectionName;
        public final int days;
        public final LocalDate lastDay;
        public final boolean driver;

        DaysWorked(long sectionId, String lineName, String sectionName, int days, LocalDate lastDay) {
            this(sectionId, lineName, sectionName, days, lastDay, false);
        }

        DaysWorked(long sectionId, String lineName, String sectionName, int days, LocalDate lastDay, boolean driver) {
            this.sectionId = sectionId;
            this.lineName = lineName;
            this.sectionName = sectionName;
            this.days = days;
            this.lastDay = lastDay;
            this.driver = driver;
        }

        public String getLineName() { return lineName; }
        public String getSectionName() { return sectionName; }
        public int getDays() { return days; }
        public String getLastDayText() { return lastDay == null ? "" : lastDay.toString(); }
        /** Forklift driving for the line (owner, 2026-12-10), not a section. */
        public boolean isDriver() { return driver; }
    }

    /**
     * Days a person drove a forklift for each line from 'from' to 'to' (owner, 2026-12-10):
     * placed as the driver on a confirmed roster and marked present that date + shift (the
     * person's one daily mark). Most days first. sectionId = 0.
     */
    public List<DaysWorked> daysDriven(Connection conn, long employeeId, LocalDate from, LocalDate to)
            throws SQLException {
        List<DaysWorked> out = new ArrayList<DaysWorked>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT l.name, COUNT(DISTINCT r.work_date), MAX(r.work_date) "
                + "FROM roster_driver r JOIN roster_day d ON d.roster_id = r.roster_id "
                + "JOIN line l ON l.line_id = r.line_id "
                + "JOIN attendance_mark m ON m.employee_id = r.employee_id AND m.work_date = r.work_date "
                + "AND m.shift_code = r.shift_code AND m.attendance = 'PRESENT' "
                + "WHERE r.employee_id = ? AND d.status = 'CONFIRMED' AND r.work_date BETWEEN ? AND ? "
                + "GROUP BY l.name ORDER BY 2 DESC, 1")) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(from));
            ps.setDate(3, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Date last = rs.getDate(3);
                    out.add(new DaysWorked(0, rs.getString(1), null, rs.getInt(2),
                            last == null ? null : last.toLocalDate(), true));
                }
            }
        }
        return out;
    }

    /**
     * Days a worker worked on each section from 'from' to 'to' (inclusive): confirmed
     * rosters, marked present, any slot that day (regular or lunch cover). Most days first.
     */
    public List<DaysWorked> daysWorked(Connection conn, long employeeId, LocalDate from, LocalDate to)
            throws SQLException {
        List<DaysWorked> out = new ArrayList<DaysWorked>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT s.section_id, l.name, s.name, COUNT(DISTINCT a.work_date), MAX(a.work_date) "
                + "FROM roster_assignment a JOIN roster_day d ON d.roster_id = a.roster_id "
                + "JOIN section s ON s.section_id = a.section_id JOIN line l ON l.line_id = s.line_id "
                + "WHERE a.employee_id = ? AND a.attendance = 'PRESENT' AND d.status = 'CONFIRMED' "
                + "AND a.work_date BETWEEN ? AND ? "
                + "GROUP BY s.section_id, l.name, s.name ORDER BY 4 DESC, 2, 3")) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(from));
            ps.setDate(3, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Date last = rs.getDate(5);
                    out.add(new DaysWorked(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4),
                            last == null ? null : last.toLocalDate()));
                }
            }
        }
        return out;
    }
}
