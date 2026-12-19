package com.ajinusa.aspire.dao;

import java.sql.Blob;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import com.ajinusa.aspire.model.Warning;

/** Warnings (owner, 2026-12-05): table warning. */
public class WarningDao {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private static final String SELECT = "SELECT w.warning_id, w.employee_id, e.associate_id, "
            + NameColumns.lastFirst("e") + ", e.shift_code, e.department, w.kind, w.level_code, w.incident_date, "
            + "w.reason, w.improvement_plan, w.status, w.source, " + NameColumns.lastFirst("c") + ", w.created_at, "
            + NameColumns.lastFirst("s") + ", w.served_at, w.sv_signature_id, w.worker_agrees_yn, w.worker_comment, "
            + "w.worker_refused_yn, w.refusal_reason, CASE WHEN w.worker_signature IS NULL THEN 'N' ELSE 'Y' END, "
            + NameColumns.lastFirst("x") + ", w.cancelled_at, w.cancel_note "
            + "FROM warning w JOIN employee e ON e.employee_id = w.employee_id "
            + "LEFT JOIN employee c ON c.employee_id = w.created_by "
            + "LEFT JOIN employee s ON s.employee_id = w.served_by "
            + "LEFT JOIN employee x ON x.employee_id = w.cancelled_by ";

    /** Adds a warning (TO_SERVE). createdBy / importId / importKey may be null. */
    public long insert(Connection conn, Warning w, Long createdBy, Long importId, String importKey, Timestamp at)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO warning (employee_id, kind, level_code, incident_date, reason, improvement_plan, status, "
                + "source, import_id, import_key, created_by, created_at) VALUES (?, ?, ?, ?, ?, ?, 'TO_SERVE', ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, w.getEmployeeId());
            ps.setString(2, w.getKind());
            ps.setString(3, w.getLevelCode());
            ps.setDate(4, Date.valueOf(w.getIncidentDate()));
            ps.setString(5, w.getReason());
            ps.setString(6, w.getImprovementPlan());
            ps.setString(7, w.getSource());
            setLong(ps, 8, importId);
            ps.setString(9, importKey);
            setLong(ps, 10, createdBy);
            ps.setTimestamp(11, at);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    /** True if an HR row with this fingerprint was imported before. */
    public boolean importKeyExists(Connection conn, String key) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM warning WHERE import_key = ?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * The highest level of the person's warnings in these kinds (one ladder), not cancelled,
     * with an incident on or after "since"; null = none.
     */
    public String highestLevel(Connection conn, long employeeId, List<String> kinds, LocalDate since)
            throws SQLException {
        return highestLevel(conn, employeeId, kinds, since, null);
    }

    /** As above, leaving out one warning (the one being edited); exceptId null = none left out. */
    public String highestLevel(Connection conn, long employeeId, List<String> kinds, LocalDate since, Long exceptId)
            throws SQLException {
        StringBuilder marks = new StringBuilder();
        for (int i = 0; i < kinds.size(); i++) {
            marks.append(i == 0 ? "?" : ", ?");
        }
        String best = null;
        try (PreparedStatement ps = conn.prepareStatement("SELECT level_code FROM warning WHERE employee_id = ? "
                + "AND status <> 'CANCELLED' AND incident_date >= ? AND warning_id <> ? AND kind IN (" + marks + ")")) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(since));
            ps.setLong(3, exceptId == null ? -1L : exceptId);
            for (int i = 0; i < kinds.size(); i++) {
                ps.setString(4 + i, kinds.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String l = rs.getString(1);
                    if (best == null || Warning.LEVELS.indexOf(l) > Warning.LEVELS.indexOf(best)) {
                        best = l;
                    }
                }
            }
        }
        return best;
    }

    /** TO_SERVE -> SERVED with both sides' answers (guarded). Returns rows changed. */
    public int serve(Connection conn, long warningId, String plan, long servedBy, long svSignatureId,
                     String agrees, String comment, boolean refused, String refusalReason, byte[] workerPng,
                     Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE warning SET status = 'SERVED', improvement_plan = ?, served_by = ?, served_at = ?, "
                + "sv_signature_id = ?, worker_agrees_yn = ?, worker_comment = ?, worker_refused_yn = ?, "
                + "refusal_reason = ?, worker_signature = ? WHERE warning_id = ? AND status = 'TO_SERVE'")) {
            ps.setString(1, plan);
            ps.setLong(2, servedBy);
            ps.setTimestamp(3, at);
            ps.setLong(4, svSignatureId);
            ps.setString(5, agrees);
            ps.setString(6, comment);
            ps.setString(7, refused ? "Y" : "N");
            ps.setString(8, refusalReason);
            if (workerPng == null) {
                ps.setNull(9, Types.BLOB);
            } else {
                ps.setBytes(9, workerPng);
            }
            ps.setLong(10, warningId);
            return ps.executeUpdate();
        }
    }

    /** Edits a warning not served yet (guarded TO_SERVE). Returns rows changed. */
    public int update(Connection conn, long warningId, String kind, String level, LocalDate incident, String reason,
                      String plan) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE warning SET kind = ?, level_code = ?, incident_date = ?, reason = ?, improvement_plan = ? "
                + "WHERE warning_id = ? AND status = 'TO_SERVE'")) {
            ps.setString(1, kind);
            ps.setString(2, level);
            ps.setDate(3, Date.valueOf(incident));
            ps.setString(4, reason);
            ps.setString(5, plan);
            ps.setLong(6, warningId);
            return ps.executeUpdate();
        }
    }

    /**
     * The person's oldest warning still TO_SERVE that was added before this one (owner, 2026-12-07:
     * served in order); warningId null = any. Null = none.
     */
    public Long olderToServe(Connection conn, long employeeId, Long warningId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT MIN(warning_id) FROM warning WHERE employee_id = ? "
                + "AND status = 'TO_SERVE' AND warning_id < ?")) {
            ps.setLong(1, employeeId);
            ps.setLong(2, warningId == null ? Long.MAX_VALUE : warningId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                long id = rs.getLong(1);
                return rs.wasNull() ? null : id;
            }
        }
    }

    /** Deletes a warning not served yet (guarded TO_SERVE; the audit log keeps what it said). */
    public int delete(Connection conn, long warningId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM warning WHERE warning_id = ? AND status = 'TO_SERVE'")) {
            ps.setLong(1, warningId);
            return ps.executeUpdate();
        }
    }

    /** Any status but CANCELLED -> CANCELLED (guarded). Returns rows changed. */
    public int cancel(Connection conn, long warningId, long by, String note, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE warning SET status = 'CANCELLED', cancelled_by = ?, cancelled_at = ?, cancel_note = ? "
                + "WHERE warning_id = ? AND status <> 'CANCELLED'")) {
            ps.setLong(1, by);
            ps.setTimestamp(2, at);
            ps.setString(3, note);
            ps.setLong(4, warningId);
            return ps.executeUpdate();
        }
    }

    public Warning find(Connection conn, long warningId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SELECT + "WHERE w.warning_id = ?")) {
            ps.setLong(1, warningId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? read(rs) : null;
            }
        }
    }

    /** Every warning (newest incident first), or one person's when employeeId is not null. */
    public List<Warning> all(Connection conn, Long employeeId) throws SQLException {
        List<Warning> out = new ArrayList<Warning>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT
                + (employeeId == null ? "" : "WHERE w.employee_id = ? ")
                + "ORDER BY w.incident_date DESC, w.warning_id DESC")) {
            if (employeeId != null) {
                ps.setLong(1, employeeId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(read(rs));
                }
            }
        }
        return out;
    }

    /** The worker's drawn signature (PNG), or null. */
    public byte[] workerSignature(Connection conn, long warningId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT worker_signature FROM warning WHERE warning_id = ?")) {
            ps.setLong(1, warningId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Blob b = rs.getBlob(1);
                return b == null ? null : b.getBytes(1, (int) b.length());
            }
        }
    }

    private static Warning read(ResultSet rs) throws SQLException {
        Warning w = new Warning();
        w.setWarningId(rs.getLong(1));
        w.setEmployeeId(rs.getLong(2));
        w.setAssociateId(rs.getString(3));
        w.setName(rs.getString(4));
        w.setShiftCode(rs.getString(5));
        w.setDepartment(rs.getString(6));
        w.setKind(rs.getString(7));
        w.setLevelCode(rs.getString(8));
        w.setIncidentDate(rs.getDate(9).toLocalDate());
        w.setReason(rs.getString(10));
        w.setImprovementPlan(rs.getString(11));
        w.setStatus(rs.getString(12));
        w.setSource(rs.getString(13));
        w.setCreatedByName(rs.getString(14));
        w.setCreatedAt(stamp(rs.getTimestamp(15)));
        w.setServedByName(rs.getString(16));
        w.setServedAt(stamp(rs.getTimestamp(17)));
        long sig = rs.getLong(18);
        w.setSvSignatureId(rs.wasNull() ? null : sig);
        w.setWorkerAgrees(rs.getString(19));
        w.setWorkerComment(rs.getString(20));
        w.setWorkerRefused("Y".equals(rs.getString(21)));
        w.setRefusalReason(rs.getString(22));
        w.setWorkerSigned("Y".equals(rs.getString(23)));
        w.setCancelledByName(rs.getString(24));
        w.setCancelledAt(stamp(rs.getTimestamp(25)));
        w.setCancelNote(rs.getString(26));
        return w;
    }

    static String stamp(Timestamp t) {
        return t == null ? null : t.toLocalDateTime().format(STAMP);
    }

    private static void setLong(PreparedStatement ps, int i, Long v) throws SQLException {
        if (v == null) {
            ps.setNull(i, Types.NUMERIC);
        } else {
            ps.setLong(i, v);
        }
    }
}
