package com.ajinusa.aspire.dao;

import java.sql.Blob;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.ajinusa.aspire.model.HireFollowup;
import com.ajinusa.aspire.model.HireTraining;
import com.ajinusa.aspire.model.NewHire;

/**
 * New hires (owner, 2026-12-05): tables hire_followup, hire_training, hire_training_attendee,
 * hire_training_file, and who the person worked with on rosters.
 */
public class HireDao {

    private static final String HIRE_SELECT = "SELECT e.employee_id, e.associate_id, " + NameColumns.lastFirst("e")
            + ", e.shift_code, e.department, e.hire_date FROM employee e ";

    // ------------------------------------------------------------------ new hires

    /** ACTIVE operators and team leaders hired on or after this date, newest first. */
    public List<NewHire> hires(Connection conn, LocalDate since) throws SQLException {
        List<NewHire> out = new ArrayList<NewHire>();
        try (PreparedStatement ps = conn.prepareStatement(HIRE_SELECT + "WHERE e.status = 'ACTIVE' "
                + "AND e.role_code IN ('OPERATOR', 'TL') AND e.hire_date >= ? ORDER BY e.hire_date DESC, 3")) {
            ps.setDate(1, Date.valueOf(since));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(hire(rs));
                }
            }
        }
        return out;
    }

    /** One person (any status, with or without a hire date); null = not found. */
    public NewHire hire(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(HIRE_SELECT + "WHERE e.employee_id = ?")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? hire(rs) : null;
            }
        }
    }

    private static NewHire hire(ResultSet rs) throws SQLException {
        NewHire h = new NewHire();
        h.setEmployeeId(rs.getLong(1));
        h.setAssociateId(rs.getString(2));
        h.setName(rs.getString(3));
        h.setShiftCode(rs.getString(4));
        h.setDepartment(rs.getString(5));
        Date d = rs.getDate(6);
        h.setHireDate(d == null ? null : d.toLocalDate());
        for (int m : HireFollowup.MILESTONES) {
            h.getFollowups().add(new HireFollowup(m));
        }
        return h;
    }

    /** Fills in the written follow-ups of these people. */
    public void loadFollowups(Connection conn, List<NewHire> hires) throws SQLException {
        if (hires.isEmpty()) {
            return;
        }
        Map<Long, NewHire> byId = new HashMap<Long, NewHire>();
        StringBuilder marks = new StringBuilder();
        for (NewHire h : hires) {
            byId.put(h.getEmployeeId(), h);
            marks.append(marks.length() == 0 ? "?" : ", ?");
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT f.employee_id, f.milestone, "
                + "f.sv_id, " + NameColumns.lastFirst("s") + ", f.sv_comment, f.sv_rating, f.sv_signature_id, f.sv_at, "
                + "f.tl_id, " + NameColumns.lastFirst("t") + ", f.tl_comment, f.tl_rating, f.tl_signature_id, f.tl_at "
                + "FROM hire_followup f LEFT JOIN employee s ON s.employee_id = f.sv_id "
                + "LEFT JOIN employee t ON t.employee_id = f.tl_id WHERE f.employee_id IN (" + marks + ")")) {
            int i = 1;
            for (NewHire h : hires) {
                ps.setLong(i++, h.getEmployeeId());
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    NewHire h = byId.get(rs.getLong(1));
                    for (HireFollowup f : h.getFollowups()) {
                        if (f.getMilestone() == rs.getInt(2)) {
                            part(rs, 3, f.getSv());
                            part(rs, 9, f.getTl());
                        }
                    }
                }
            }
        }
    }

    private static void part(ResultSet rs, int col, HireFollowup.Part p) throws SQLException {
        long by = rs.getLong(col);
        if (rs.wasNull()) {
            return;
        }
        p.setById(by);
        p.setByName(rs.getString(col + 1));
        p.setComment(rs.getString(col + 2));
        p.setRating(rs.getString(col + 3));
        long sig = rs.getLong(col + 4);
        p.setSignatureId(rs.wasNull() ? null : sig);
        p.setAt(WarningDao.stamp(rs.getTimestamp(col + 5)));
    }

    /** Active sessions each person attended. */
    public Map<Long, Integer> sessionCounts(Connection conn) throws SQLException {
        Map<Long, Integer> out = new HashMap<Long, Integer>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT a.employee_id, COUNT(*) FROM hire_training_attendee a "
                + "JOIN hire_training t ON t.session_id = a.session_id WHERE t.active_yn = 'Y' GROUP BY a.employee_id");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.put(rs.getLong(1), rs.getInt(2));
            }
        }
        return out;
    }

    /**
     * Where the person worked (marked present on a roster that ran) between two dates: one row per
     * section line + shift + section, most recent first.
     */
    public List<NewHire.RecentWork> recentWork(Connection conn, long employeeId, LocalDate from, LocalDate to)
            throws SQLException {
        List<NewHire.RecentWork> out = new ArrayList<NewHire.RecentWork>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT s.line_id, ra.shift_code, l.name, s.name, "
                + "COUNT(DISTINCT ra.work_date), MAX(ra.work_date) FROM roster_assignment ra "
                + "JOIN roster_day rd ON rd.roster_id = ra.roster_id JOIN section s ON s.section_id = ra.section_id "
                + "JOIN line l ON l.line_id = s.line_id WHERE ra.employee_id = ? AND ra.attendance = 'PRESENT' "
                + "AND rd.status <> 'NOT_RUN' AND ra.work_date BETWEEN ? AND ? "
                + "GROUP BY s.line_id, ra.shift_code, l.name, s.name ORDER BY 6 DESC, 3, 4")) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(from));
            ps.setDate(3, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new NewHire.RecentWork(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getInt(5), rs.getDate(6).toLocalDate().toString()));
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ follow-ups

    private static final String WRITE_SV = "UPDATE hire_followup SET sv_id = ?, sv_comment = ?, sv_rating = ?, "
            + "sv_signature_id = ?, sv_at = ? WHERE employee_id = ? AND milestone = ? AND sv_id IS NULL";
    private static final String WRITE_TL = "UPDATE hire_followup SET tl_id = ?, tl_comment = ?, tl_rating = ?, "
            + "tl_signature_id = ?, tl_at = ? WHERE employee_id = ? AND milestone = ? AND tl_id IS NULL";

    /** Writes one part (SV or TL) once; makes the row if needed. Returns rows changed (0 = already written). */
    public int writePart(Connection conn, long employeeId, int milestone, boolean sv, long by, String comment,
                         String rating, long signatureId, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO hire_followup (employee_id, milestone) SELECT ?, ? FROM dual WHERE NOT EXISTS "
                + "(SELECT 1 FROM hire_followup WHERE employee_id = ? AND milestone = ?)")) {
            ps.setLong(1, employeeId);
            ps.setInt(2, milestone);
            ps.setLong(3, employeeId);
            ps.setInt(4, milestone);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(sv ? WRITE_SV : WRITE_TL)) {
            ps.setLong(1, by);
            ps.setString(2, comment);
            ps.setString(3, rating);
            ps.setLong(4, signatureId);
            ps.setTimestamp(5, at);
            ps.setLong(6, employeeId);
            ps.setInt(7, milestone);
            return ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------ training sessions

    private static final String SESSION_SELECT = "SELECT t.session_id, t.held_on, t.topic, t.trainer_name, t.note, "
            + "t.active_yn, " + NameColumns.lastFirst("c") + ", t.created_at, "
            + "(SELECT COUNT(*) FROM hire_training_attendee a WHERE a.session_id = t.session_id), "
            + "(SELECT COUNT(*) FROM hire_training_file f WHERE f.session_id = t.session_id AND f.removed_yn = 'N') "
            + "FROM hire_training t LEFT JOIN employee c ON c.employee_id = t.created_by ";

    /** Every session, newest first (with attendee and file counts). */
    public List<HireTraining> sessions(Connection conn) throws SQLException {
        List<HireTraining> out = new ArrayList<HireTraining>();
        try (PreparedStatement ps = conn.prepareStatement(SESSION_SELECT + "ORDER BY t.held_on DESC, t.session_id DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(session(rs));
            }
        }
        return out;
    }

    /** The active sessions one person attended, newest first. */
    public List<HireTraining> sessionsOf(Connection conn, long employeeId) throws SQLException {
        List<HireTraining> out = new ArrayList<HireTraining>();
        try (PreparedStatement ps = conn.prepareStatement(SESSION_SELECT + "WHERE t.active_yn = 'Y' AND EXISTS "
                + "(SELECT 1 FROM hire_training_attendee a WHERE a.session_id = t.session_id AND a.employee_id = ?) "
                + "ORDER BY t.held_on DESC")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(session(rs));
                }
            }
        }
        return out;
    }

    /** One session with its attendees and files; null = not found. */
    public HireTraining session(Connection conn, long sessionId) throws SQLException {
        HireTraining t;
        try (PreparedStatement ps = conn.prepareStatement(SESSION_SELECT + "WHERE t.session_id = ?")) {
            ps.setLong(1, sessionId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                t = session(rs);
            }
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT e.employee_id, e.associate_id, "
                + NameColumns.lastFirst("e") + ", e.hire_date FROM hire_training_attendee a "
                + "JOIN employee e ON e.employee_id = a.employee_id WHERE a.session_id = ? ORDER BY 3")) {
            ps.setLong(1, sessionId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Date d = rs.getDate(4);
                    t.getAttendees().add(new HireTraining.Attendee(rs.getLong(1), rs.getString(2), rs.getString(3),
                            d == null ? "" : d.toLocalDate().toString()));
                }
            }
        }
        t.getFiles().addAll(files(conn, sessionId));
        return t;
    }

    private static HireTraining session(ResultSet rs) throws SQLException {
        HireTraining t = new HireTraining();
        t.setSessionId(rs.getLong(1));
        t.setHeldOn(rs.getDate(2).toLocalDate());
        t.setTopic(rs.getString(3));
        t.setTrainerName(rs.getString(4));
        t.setNote(rs.getString(5));
        t.setActive("Y".equals(rs.getString(6)));
        t.setCreatedByName(rs.getString(7));
        t.setCreatedAt(WarningDao.stamp(rs.getTimestamp(8)));
        t.setAttendeeCount(rs.getInt(9));
        t.setFileCount(rs.getInt(10));
        return t;
    }

    /** A session's files that are not removed (no content). */
    public List<HireTraining.File> files(Connection conn, long sessionId) throws SQLException {
        List<HireTraining.File> out = new ArrayList<HireTraining.File>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT f.file_id, f.kind, f.file_name, f.size_bytes, "
                + NameColumns.lastFirst("u") + ", f.uploaded_at FROM hire_training_file f "
                + "LEFT JOIN employee u ON u.employee_id = f.uploaded_by WHERE f.session_id = ? AND f.removed_yn = 'N' "
                + "ORDER BY f.kind, f.uploaded_at")) {
            ps.setLong(1, sessionId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new HireTraining.File(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4),
                            rs.getString(5), WarningDao.stamp(rs.getTimestamp(6))));
                }
            }
        }
        return out;
    }

    /** File kinds attached to each session (for the list's "Attendance list" / "Test results" marks). */
    public Map<Long, List<String>> fileKinds(Connection conn) throws SQLException {
        Map<Long, List<String>> out = new LinkedHashMap<Long, List<String>>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT DISTINCT session_id, kind FROM hire_training_file WHERE removed_yn = 'N'");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.computeIfAbsent(rs.getLong(1), k -> new ArrayList<String>()).add(rs.getString(2));
            }
        }
        return out;
    }

    public long insertSession(Connection conn, LocalDate heldOn, String topic, String trainer, String note, long by,
                              Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO hire_training (held_on, topic, trainer_name, note, "
                + "created_by, created_at) VALUES (?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setDate(1, Date.valueOf(heldOn));
            ps.setString(2, topic);
            ps.setString(3, trainer);
            ps.setString(4, note);
            ps.setLong(5, by);
            ps.setTimestamp(6, at);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public int updateSession(Connection conn, long sessionId, LocalDate heldOn, String topic, String trainer,
                             String note, boolean active) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE hire_training SET held_on = ?, topic = ?, "
                + "trainer_name = ?, note = ?, active_yn = ? WHERE session_id = ?")) {
            ps.setDate(1, Date.valueOf(heldOn));
            ps.setString(2, topic);
            ps.setString(3, trainer);
            ps.setString(4, note);
            ps.setString(5, active ? "Y" : "N");
            ps.setLong(6, sessionId);
            return ps.executeUpdate();
        }
    }

    /** Adds an attendee; false if already there. */
    public boolean addAttendee(Connection conn, long sessionId, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO hire_training_attendee (session_id, employee_id) "
                + "SELECT ?, ? FROM dual WHERE NOT EXISTS (SELECT 1 FROM hire_training_attendee "
                + "WHERE session_id = ? AND employee_id = ?)")) {
            ps.setLong(1, sessionId);
            ps.setLong(2, employeeId);
            ps.setLong(3, sessionId);
            ps.setLong(4, employeeId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean removeAttendee(Connection conn, long sessionId, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM hire_training_attendee WHERE session_id = ? AND employee_id = ?")) {
            ps.setLong(1, sessionId);
            ps.setLong(2, employeeId);
            return ps.executeUpdate() > 0;
        }
    }

    public long insertFile(Connection conn, long sessionId, String kind, String fileName, byte[] content, long by,
                           Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO hire_training_file (session_id, kind, file_name, "
                + "size_bytes, content, uploaded_by, uploaded_at) VALUES (?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, sessionId);
            ps.setString(2, kind);
            ps.setString(3, fileName);
            ps.setLong(4, content.length);
            ps.setBytes(5, content);
            ps.setLong(6, by);
            ps.setTimestamp(7, at);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    /** A file's name and content (not removed); null = none. */
    public Object[] fileContent(Connection conn, long fileId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT file_name, content, session_id FROM hire_training_file "
                + "WHERE file_id = ? AND removed_yn = 'N'")) {
            ps.setLong(1, fileId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Blob b = rs.getBlob(2);
                return new Object[] {rs.getString(1), b.getBytes(1, (int) b.length()), rs.getLong(3)};
            }
        }
    }

    /** Hides a file (kept). Returns the file name, null = not found. */
    public String removeFile(Connection conn, long sessionId, long fileId) throws SQLException {
        String name = null;
        try (PreparedStatement ps = conn.prepareStatement("SELECT file_name FROM hire_training_file WHERE file_id = ? "
                + "AND session_id = ? AND removed_yn = 'N'")) {
            ps.setLong(1, fileId);
            ps.setLong(2, sessionId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    name = rs.getString(1);
                }
            }
        }
        if (name != null) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE hire_training_file SET removed_yn = 'Y' WHERE file_id = ?")) {
                ps.setLong(1, fileId);
                ps.executeUpdate();
            }
        }
        return name;
    }
}
