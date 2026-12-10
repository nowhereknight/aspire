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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * SQL for the TL/SV due-diligence report (Phase 9, owner 2026-12-03). Read only.
 * Periods are work dates [from, to]; things with a time (audit entries, assessments,
 * signatures, approvals) count from "from" 00:00 to the day after "to" 00:00.
 */
public class DiligenceDao {

    /** A team leader or supervisor listed on the report. */
    public static final class Leader {
        public final long employeeId;
        public final String associateId;
        public final String name;
        public final String role;
        public final String shiftCode;

        Leader(long employeeId, String associateId, String name, String role, String shiftCode) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.role = role;
            this.shiftCode = shiftCode;
        }
    }

    /** ACTIVE TLs and SVs, by name. */
    public List<Leader> leaders(Connection conn) throws SQLException {
        List<Leader> out = new ArrayList<Leader>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT e.employee_id, e.associate_id, "
                + NameColumns.lastFirst("e") + ", e.role_code, e.shift_code FROM employee e "
                + "WHERE e.status = 'ACTIVE' AND e.role_code IN ('TL', 'SV') ORDER BY 3, e.associate_id");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new Leader(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)));
            }
        }
        return out;
    }

    /**
     * The work dates + shifts the plant worked in the period ("2026-12-01|DAY"): at least one
     * roster was confirmed, or someone clocked in. Days off (no roster confirmed, nobody
     * clocked in) are not counted against anyone.
     */
    public Set<String> workedShifts(Connection conn, LocalDate from, LocalDate to) throws SQLException {
        Set<String> out = new LinkedHashSet<String>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT DISTINCT work_date, shift_code FROM roster_day WHERE status = 'CONFIRMED' "
                + "AND work_date BETWEEN ? AND ? "
                + "UNION SELECT DISTINCT work_date, shift_code FROM clock_punch WHERE work_date BETWEEN ? AND ?")) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            ps.setDate(3, Date.valueOf(from));
            ps.setDate(4, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getDate(1).toLocalDate() + "|" + rs.getString(2));
                }
            }
        }
        return out;
    }

    /** An audit entry made by a TL/SV. */
    public static final class Action {
        public final long actorId;
        public final LocalDateTime at;
        public final String action;
        public final String details;

        Action(long actorId, LocalDateTime at, String action, String details) {
            this.actorId = actorId;
            this.at = at;
            this.action = action;
            this.details = details;
        }
    }

    /** Roster edits after confirming (ROSTER_EDIT), oldest first. */
    public List<Action> rosterEdits(Connection conn, LocalDate from, LocalDate to) throws SQLException {
        List<Action> out = new ArrayList<Action>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT actor_id, logged_at, action, details FROM audit_log WHERE action = 'ROSTER_EDIT' "
                + "AND actor_id IS NOT NULL AND logged_at >= ? AND logged_at < ? ORDER BY logged_at, audit_id")) {
            range(ps, 1, from, to);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new Action(rs.getLong(1), rs.getTimestamp(2).toLocalDateTime(), rs.getString(3),
                            rs.getString(4)));
                }
            }
        }
        return out;
    }

    /** A person marked absent by hand on a roster. */
    public static final class Absence {
        public final long markedBy;
        public final LocalDate workDate;
        public final String shiftCode;
        public final long rosterLineId;
        public final long rosterId;
        public final String associateId;
        public final String name;

        Absence(long markedBy, LocalDate workDate, String shiftCode, long rosterLineId, long rosterId,
                String associateId, String name) {
            this.markedBy = markedBy;
            this.workDate = workDate;
            this.shiftCode = shiftCode;
            this.rosterLineId = rosterLineId;
            this.rosterId = rosterId;
            this.associateId = associateId;
            this.name = name;
        }
    }

    /**
     * People on rosters of the period marked absent by hand (their ONE mark of the day ABSENT,
     * source MANUAL; owner, 2026-12-10), once per person and roster, with who marked them.
     */
    public List<Absence> manualAbsences(Connection conn, LocalDate from, LocalDate to) throws SQLException {
        List<Absence> out = new ArrayList<Absence>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT MAX(m.marked_by), d.work_date, d.shift_code, d.line_id, d.roster_id, e.associate_id, "
                + NameColumns.lastFirst("e") + " "
                + "FROM roster_assignment a JOIN roster_day d ON d.roster_id = a.roster_id "
                + "JOIN employee e ON e.employee_id = a.employee_id "
                + "JOIN attendance_mark m ON m.employee_id = a.employee_id AND m.work_date = a.work_date "
                + "AND m.shift_code = a.shift_code "
                + "WHERE a.kind = 'REGULAR' AND m.attendance = 'ABSENT' AND m.source = 'MANUAL' "
                + "AND m.marked_by IS NOT NULL AND d.work_date BETWEEN ? AND ? "
                + "GROUP BY d.work_date, d.shift_code, d.line_id, d.roster_id, e.associate_id, "
                + NameColumns.lastFirst("e") + " ORDER BY d.work_date, d.shift_code, 7")) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new Absence(rs.getLong(1), rs.getDate(2).toLocalDate(), rs.getString(3), rs.getLong(4),
                            rs.getLong(5), rs.getString(6), rs.getString(7)));
                }
            }
        }
        return out;
    }

    /** An assessment / certification a TL or SV worked on. */
    public static final class Cert {
        public final long certId;
        public final String associateId;
        public final String name;
        public final String sectionName;
        public final String lineName;
        public final String levelCode;
        public final String status;
        public final Long assessedBy;
        public final LocalDateTime assessedAt;
        public final Long decidedBy;
        public final LocalDateTime decidedAt;
        public final boolean approved;
        public final Long tlSigner;
        public final LocalDateTime tlSignedAt;

        Cert(long certId, String associateId, String name, String sectionName, String lineName, String levelCode,
             String status, Long assessedBy, LocalDateTime assessedAt, Long decidedBy, LocalDateTime decidedAt,
             boolean approved, Long tlSigner, LocalDateTime tlSignedAt) {
            this.certId = certId;
            this.associateId = associateId;
            this.name = name;
            this.sectionName = sectionName;
            this.lineName = lineName;
            this.levelCode = levelCode;
            this.status = status;
            this.assessedBy = assessedBy;
            this.assessedAt = assessedAt;
            this.decidedBy = decidedBy;
            this.decidedAt = decidedAt;
            this.approved = approved;
            this.tlSigner = tlSigner;
            this.tlSignedAt = tlSignedAt;
        }
    }

    /**
     * Certifications recorded, signed as TL, approved or rejected in the period (any of
     * the three times inside it), oldest assessment first.
     */
    public List<Cert> certs(Connection conn, LocalDate from, LocalDate to) throws SQLException {
        List<Cert> out = new ArrayList<Cert>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT c.cert_id, e.associate_id, " + NameColumns.lastFirst("e") + ", s.name, l.name, "
                + "c.level_code, c.status, c.assessed_by, c.assessed_at, c.decided_by, c.decided_at, "
                + "CASE WHEN c.approved_on IS NULL THEN 'N' ELSE 'Y' END, g.employee_id, g.signed_at "
                + "FROM certification c JOIN employee e ON e.employee_id = c.employee_id "
                + "JOIN section s ON s.section_id = c.section_id JOIN line l ON l.line_id = s.line_id "
                + "LEFT JOIN signature g ON g.signature_id = c.tl_signature_id "
                + "WHERE (c.assessed_at >= ? AND c.assessed_at < ?) OR (c.decided_at >= ? AND c.decided_at < ?) "
                + "OR (g.signed_at >= ? AND g.signed_at < ?) ORDER BY c.assessed_at, c.cert_id")) {
            range(ps, 1, from, to);
            range(ps, 3, from, to);
            range(ps, 5, from, to);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long assessed = rs.getLong(8);
                    Long assessedBy = rs.wasNull() ? null : assessed;
                    Timestamp assessedAt = rs.getTimestamp(9);
                    long decided = rs.getLong(10);
                    Long decidedBy = rs.wasNull() ? null : decided;
                    Timestamp decidedAt = rs.getTimestamp(11);
                    boolean approved = "Y".equals(rs.getString(12));
                    long signer = rs.getLong(13);
                    Long tlSigner = rs.wasNull() ? null : signer;
                    Timestamp signedAt = rs.getTimestamp(14);
                    out.add(new Cert(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                            rs.getString(6), rs.getString(7), assessedBy, time(assessedAt), decidedBy, time(decidedAt),
                            approved, tlSigner, time(signedAt)));
                }
            }
        }
        return out;
    }

    private static LocalDateTime time(Timestamp t) {
        return t == null ? null : t.toLocalDateTime();
    }

    /** Sets two parameters: from 00:00 and the day after "to" 00:00. */
    private static void range(PreparedStatement ps, int index, LocalDate from, LocalDate to) throws SQLException {
        ps.setTimestamp(index, Timestamp.valueOf(from.atStartOfDay()));
        ps.setTimestamp(index + 1, Timestamp.valueOf(to.plusDays(1).atStartOfDay()));
    }
}
