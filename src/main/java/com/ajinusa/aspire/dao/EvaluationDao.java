package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * SQL for the end-of-shift questionnaires (shift_evaluation). Keys in the maps are
 * "employeeId:sectionId".
 */
public class EvaluationDao {

    /** An answered questionnaire (what the lists need). */
    public static final class Answer {
        public final long evalId;
        public final String levelCode;
        public final String decision;

        Answer(long evalId, String levelCode, String decision) {
            this.evalId = evalId;
            this.levelCode = levelCode;
            this.decision = decision;
        }
    }

    /** Hire dates of everyone on a roster (null = not known). */
    public Map<Long, LocalDate> hireDates(Connection conn, long rosterId) throws SQLException {
        Map<Long, LocalDate> out = new HashMap<Long, LocalDate>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT e.employee_id, e.hire_date FROM employee e "
                + "WHERE e.employee_id IN (SELECT a.employee_id FROM roster_assignment a WHERE a.roster_id = ?)")) {
            ps.setLong(1, rosterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Date d = rs.getDate(2);
                    out.put(rs.getLong(1), d == null ? null : d.toLocalDate());
                }
            }
        }
        return out;
    }

    /** Questionnaires already answered on this roster. */
    public Map<String, Answer> answered(Connection conn, long rosterId) throws SQLException {
        Map<String, Answer> out = new HashMap<String, Answer>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT eval_id, employee_id, section_id, level_code, "
                + "decision FROM shift_evaluation WHERE roster_id = ?")) {
            ps.setLong(1, rosterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.put(rs.getLong(2) + ":" + rs.getLong(3),
                            new Answer(rs.getLong(1), rs.getString(4).trim(), rs.getString(5)));
                }
            }
        }
        return out;
    }

    /**
     * For people on this roster: the level of their latest questionnaire on each section
     * on OTHER rosters (their history), oldest first so the latest wins.
     */
    public Map<String, String> earlierLevels(Connection conn, long rosterId) throws SQLException {
        Map<String, String> out = new HashMap<String, String>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT v.employee_id, v.section_id, v.level_code "
                + "FROM shift_evaluation v WHERE v.roster_id <> ? AND v.employee_id IN "
                + "(SELECT a.employee_id FROM roster_assignment a WHERE a.roster_id = ?) "
                + "ORDER BY v.answered_at, v.eval_id")) {
            ps.setLong(1, rosterId);
            ps.setLong(2, rosterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.put(rs.getLong(1) + ":" + rs.getLong(2), rs.getString(3).trim());
                }
            }
        }
        return out;
    }

    /** Levels of assessments waiting for approval, for people on this roster. */
    public Map<String, String> pendingLevels(Connection conn, long rosterId) throws SQLException {
        Map<String, String> out = new HashMap<String, String>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT c.employee_id, c.section_id, c.level_code "
                + "FROM certification c WHERE c.status = 'PENDING' AND c.employee_id IN "
                + "(SELECT a.employee_id FROM roster_assignment a WHERE a.roster_id = ?)")) {
            ps.setLong(1, rosterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.put(rs.getLong(1) + ":" + rs.getLong(2), rs.getString(3).trim());
                }
            }
        }
        return out;
    }

    /** Saves an answered questionnaire; returns its eval_id. */
    public long insert(Connection conn, long rosterId, long employeeId, long sectionId, String kind, String levelCode,
                       String decision, String[] ratings, String comment, Long certId, long by, Timestamp at)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO shift_evaluation (roster_id, employee_id, section_id, kind, level_code, decision, "
                + "rating_quality, rating_safety, rating_cycle, rating_standard, comment_text, cert_id, "
                + "answered_by, answered_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, rosterId);
            ps.setLong(2, employeeId);
            ps.setLong(3, sectionId);
            ps.setString(4, kind);
            ps.setString(5, levelCode);
            ps.setString(6, decision);
            for (int i = 0; i < 4; i++) {
                ps.setString(7 + i, ratings == null ? null : ratings[i]);
            }
            ps.setString(11, comment);
            AuditDao.setLong(ps, 12, certId);
            ps.setLong(13, by);
            ps.setTimestamp(14, at);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }
}
