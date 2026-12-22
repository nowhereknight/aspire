package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.ajinusa.aspire.model.CertRow;
import com.ajinusa.aspire.model.RefOption;
import com.ajinusa.aspire.util.LocalText;

/**
 * SQL for certifications (one row per assessment, never deleted) and their
 * station checks, plus the ILUO levels and void reasons.
 *
 * Every status change is GUARDED: "... WHERE cert_id = ? AND status = ?".
 * The methods return how many rows changed; 0 means someone else changed
 * the certification first, and the service stops.
 */
public class CertificationDao {

    /** Columns of a certification; names in the screen's language (see NameColumns). */
    private static String select() {
        return "SELECT c.cert_id, c.employee_id, e.associate_id, " + NameColumns.last("e") + ", "
            + NameColumns.first("e") + ", e.shift_code, e.status, "
            + "c.section_id, s.section_code, s.name, s.line_id, l.name, "
            + "c.level_code, k.name_en, k.name_es, k.name_ko, k.qualified_yn, c.status, "
            + "c.assessed_by, " + NameColumns.firstLast("a") + ", c.assessed_at, c.assessment_note, "
            // (A missing person must come back as NULL, not as a blank name: hence the CASEs.)
            + "CASE WHEN d.employee_id IS NULL THEN NULL ELSE " + NameColumns.firstLast("d") + " END, "
            + "c.decided_at, c.decision_note, c.approved_on, c.expires_on, "
            + "CASE WHEN v.employee_id IS NULL THEN NULL ELSE " + NameColumns.firstLast("v") + " END, "
            + "c.voided_at, r.name_en, r.name_es, r.name_ko, c.void_note, "
            // The section's active stations (shown after the section name everywhere).
            + "(SELECT GROUP_CONCAT(t.name ORDER BY t.sort_order, t.name SEPARATOR ', ') "
            + "   FROM station t WHERE t.section_id = s.section_id AND t.active_yn = 'Y'), "
            + "c.rating_quality, c.rating_safety, c.rating_cycle, c.rating_standard, "
            // Signatures (owner, 2026-12-01): TL on the assessment, SV on the approval.
            + "c.tl_signature_id, ts.signed_at, "
            + "CASE WHEN te.employee_id IS NULL THEN NULL ELSE " + NameColumns.firstLast("te") + " END, "
            + "c.sv_signature_id, ss.signed_at, "
            + "CASE WHEN se.employee_id IS NULL THEN NULL ELSE " + NameColumns.firstLast("se") + " END, "
            // The assessment signed by an SV (owner, 2026-12-03: no TL signature then).
            + "te.role_code "
            + "FROM certification c "
            + "JOIN employee e ON e.employee_id = c.employee_id "
            + "JOIN section s ON s.section_id = c.section_id "
            + "JOIN line l ON l.line_id = s.line_id "
            + "JOIN skill_level k ON k.level_code = c.level_code "
            + "JOIN employee a ON a.employee_id = c.assessed_by "
            + "LEFT JOIN employee d ON d.employee_id = c.decided_by "
            + "LEFT JOIN employee v ON v.employee_id = c.voided_by "
            + "LEFT JOIN void_reason r ON r.reason_code = c.void_reason_code "
            + "LEFT JOIN signature ts ON ts.signature_id = c.tl_signature_id "
            + "LEFT JOIN employee te ON te.employee_id = ts.employee_id "
            + "LEFT JOIN signature ss ON ss.signature_id = c.sv_signature_id "
            + "LEFT JOIN employee se ON se.employee_id = ss.employee_id ";
    }

    // ------------------------------------------------------------ reading

    public CertRow find(Connection conn, long certId) throws SQLException {
        List<CertRow> rows = list(conn, select() + "WHERE c.cert_id = ?", certId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** Every certification of one employee: by line, section, newest first. */
    public List<CertRow> forEmployee(Connection conn, long employeeId) throws SQLException {
        return list(conn, select() + "WHERE c.employee_id = ? ORDER BY l.name, s.section_code, c.assessed_at DESC, "
                + "c.cert_id DESC", employeeId);
    }

    /** Every PENDING certification, oldest first (the service filters by who may see them). */
    public List<CertRow> allPending(Connection conn) throws SQLException {
        return list(conn, select() + "WHERE c.status = 'PENDING' ORDER BY c.assessed_at, c.cert_id", null);
    }

    // ------------------------------------------------ the list of all certifications (owner, 2026-12-03)

    /** Sort keys of the certifications list (fixed: never taken as SQL from the request). */
    public static final java.util.Set<String> LIST_SORT_KEYS = java.util.Collections.unmodifiableSet(
            new java.util.LinkedHashSet<String>(java.util.Arrays.asList(
                    "date", "id", "worker", "line", "level", "status", "expires")));

    /** Filters of the certifications list; null / blank = no filter. */
    public static final class ListFilter {
        /** Part of a worker's ID or name, or of a section or line name. */
        public String text;
        /** A main line (its sublines included). */
        public Long lineId;
        public String levelCode;
        /** PENDING, ACTIVE (not expired), EXPIRING, EXPIRED, REJECTED, VOIDED, SUPERSEDED. */
        public String state;
        /** Shift code; workers with no shift on record are included. */
        public String shift;
        public boolean includeTerminated;
        public LocalDate today;
        public int warningDays;

        // Getters for the page (EL reads properties, not fields).
        public String getText() { return text; }
        public Long getLineId() { return lineId; }
        public String getLevelCode() { return levelCode; }
        public String getState() { return state; }
        public String getShift() { return shift; }
        public boolean isIncludeTerminated() { return includeTerminated; }
    }

    /**
     * One batch of every certification (any status, any worker), filtered and sorted;
     * default newest first = the last thing that happened to it (voided, decided, recorded).
     */
    public com.ajinusa.aspire.model.Page<CertRow> listAll(Connection conn, ListFilter f,
            com.ajinusa.aspire.model.PageRequest req) throws SQLException {
        // Built ONLY from the fixed pieces below; what the user typed always goes in as ?.
        StringBuilder where = new StringBuilder("WHERE 1 = 1 ");
        List<Object> params = new ArrayList<Object>();
        if (f.text != null && !f.text.isEmpty()) {
            String like = "%" + f.text.toUpperCase() + "%";
            where.append("AND (UPPER(e.associate_id) LIKE ? OR UPPER(e.last_name) LIKE ? OR UPPER(e.first_name) LIKE ? "
                    + "OR e.last_name_ko LIKE ? OR e.first_name_ko LIKE ? OR UPPER(s.name) LIKE ? OR UPPER(l.name) LIKE ?) ");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add("%" + f.text + "%");
            params.add("%" + f.text + "%");
            params.add(like);
            params.add(like);
        }
        if (f.lineId != null) {
            where.append("AND (l.line_id = ? OR l.parent_line_id = ?) ");
            params.add(f.lineId);
            params.add(f.lineId);
        }
        if (f.levelCode != null && !f.levelCode.isEmpty()) {
            where.append("AND c.level_code = ? ");
            params.add(f.levelCode);
        }
        if (f.shift != null && !f.shift.isEmpty()) {
            where.append("AND (e.shift_code = ? OR e.shift_code IS NULL) ");
            params.add(f.shift);
        }
        if (!f.includeTerminated) {
            where.append("AND e.status = 'ACTIVE' ");
        }
        Date today = Date.valueOf(f.today);
        if ("ACTIVE".equals(f.state)) {
            where.append("AND c.status = 'ACTIVE' AND (c.expires_on IS NULL OR c.expires_on >= ?) ");
            params.add(today);
        } else if ("EXPIRING".equals(f.state)) {
            where.append("AND c.status = 'ACTIVE' AND c.expires_on >= ? AND c.expires_on <= ? ");
            params.add(today);
            params.add(Date.valueOf(f.today.plusDays(f.warningDays)));
        } else if ("EXPIRED".equals(f.state)) {
            where.append("AND c.status = 'ACTIVE' AND c.expires_on < ? ");
            params.add(today);
        } else if ("PENDING".equals(f.state) || "REJECTED".equals(f.state) || "VOIDED".equals(f.state)
                || "SUPERSEDED".equals(f.state)) {
            where.append("AND c.status = ? ");
            params.add(f.state);
        }

        String from = "FROM certification c JOIN employee e ON e.employee_id = c.employee_id "
                + "JOIN section s ON s.section_id = c.section_id JOIN line l ON l.line_id = s.line_id ";
        long total;
        try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) " + from + where)) {
            bindAll(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                total = rs.getLong(1);
            }
        }
        com.ajinusa.aspire.model.PageRequest page = req.within(total);
        String dir = page.isAscending() ? "ASC" : "DESC";
        String byWorker = "e.last_name ASC, e.first_name ASC";
        String order;
        if ("id".equals(page.getSort())) {
            order = "e.associate_id " + dir;
        } else if ("worker".equals(page.getSort())) {
            order = "e.last_name " + dir + ", e.first_name " + dir;
        } else if ("line".equals(page.getSort())) {
            order = "l.name " + dir + ", s.name " + dir + ", " + byWorker;
        } else if ("level".equals(page.getSort())) {
            order = "k.level_rank " + dir + ", " + byWorker;
        } else if ("status".equals(page.getSort())) {
            order = "c.status " + dir + ", " + byWorker;
        } else if ("expires".equals(page.getSort())) {
            order = "(c.expires_on) IS NULL, c.expires_on " + dir + ", " + byWorker; // none (pending, rejected): at the end
        } else {
            order = "COALESCE(c.voided_at, c.decided_at, c.assessed_at) " + dir;
        }
        String sql = select() + where + "ORDER BY " + order + ", c.cert_id " + dir + " LIMIT ?, ?";
        List<CertRow> rows = new ArrayList<CertRow>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int i = bindAll(ps, params);
            ps.setInt(i++, page.getOffset());
            ps.setInt(i, page.getSize());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(toRow(rs));
                }
            }
        }
        return new com.ajinusa.aspire.model.Page<CertRow>(rows, total, page);
    }

    /** Binds the parameters in order; returns the next parameter index. */
    private static int bindAll(PreparedStatement ps, List<Object> params) throws SQLException {
        int i = 1;
        for (Object p : params) {
            ps.setObject(i++, p);
        }
        return i;
    }

    private List<CertRow> list(Connection conn, String sql, Long param) throws SQLException {
        List<CertRow> out = new ArrayList<CertRow>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (param != null) {
                ps.setLong(1, param);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(toRow(rs));
                }
            }
        }
        return out;
    }

    private static CertRow toRow(ResultSet rs) throws SQLException {
        String reasonEn = rs.getString(30);
        CertRow row = new CertRow(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getString(6), rs.getString(7), rs.getLong(8), rs.getString(9), rs.getString(10),
                rs.getLong(11), rs.getString(12), rs.getString(13).trim(),
                new LocalText(rs.getString(14), rs.getString(15), rs.getString(16)),
                "Y".equals(rs.getString(17)), rs.getString(18), rs.getLong(19), rs.getString(20),
                rs.getTimestamp(21), rs.getString(22), rs.getString(23), rs.getTimestamp(24), rs.getString(25),
                date(rs.getDate(26)), date(rs.getDate(27)), rs.getString(28), rs.getTimestamp(29),
                reasonEn == null ? null : new LocalText(reasonEn, rs.getString(31), rs.getString(32)),
                rs.getString(33));
        row.setSectionStations(rs.getString(34));
        row.setRatings(rs.getString(35), rs.getString(36), rs.getString(37), rs.getString(38));
        long tl = rs.getLong(39);
        if (!rs.wasNull()) {
            row.setTlSignature(tl, rs.getTimestamp(40), rs.getString(41));
            row.setAssessSignedBySv("SV".equals(rs.getString(45)));
        }
        long sv = rs.getLong(42);
        if (!rs.wasNull()) {
            row.setSvSignature(sv, rs.getTimestamp(43), rs.getString(44));
        }
        return row;
    }

    /** How many certifications of this employee + section have this status. */
    public int count(Connection conn, long employeeId, long sectionId, String status) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM certification WHERE employee_id = ? AND section_id = ? AND status = ?")) {
            ps.setLong(1, employeeId);
            ps.setLong(2, sectionId);
            ps.setString(3, status);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** IDs of the ACTIVE certifications of this employee + section (at most one, by the rules). */
    public List<Long> activeIds(Connection conn, long employeeId, long sectionId) throws SQLException {
        List<Long> out = new ArrayList<Long>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT cert_id FROM certification WHERE employee_id = ? AND section_id = ? AND status = 'ACTIVE'")) {
            ps.setLong(1, employeeId);
            ps.setLong(2, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1));
                }
            }
        }
        return out;
    }

    /**
     * Locks the employee's row until the transaction ends, so two people
     * recording or approving for the same employee at once wait for each other
     * (see db/01: "at most one PENDING and one ACTIVE per employee + section").
     */
    public void lockEmployee(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT employee_id FROM hr_common.employee WHERE employee_id = ? FOR UPDATE")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
            }
        }
    }

    public List<RefOption> levels(Connection conn) throws SQLException {
        List<RefOption> out = new ArrayList<RefOption>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT level_code, name_en, name_es, name_ko, qualified_yn FROM skill_level ORDER BY level_rank");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new RefOption(rs.getString(1).trim(), new LocalText(rs.getString(2), rs.getString(3),
                        rs.getString(4)), "Y".equals(rs.getString(5))));
            }
        }
        return out;
    }

    /** Active void reasons in their screen order; flag = a note is required. */
    public List<RefOption> voidReasons(Connection conn) throws SQLException {
        List<RefOption> out = new ArrayList<RefOption>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT reason_code, name_en, name_es, name_ko, note_required_yn FROM void_reason "
                + "WHERE active_yn = 'Y' ORDER BY sort_order, reason_code");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new RefOption(rs.getString(1), new LocalText(rs.getString(2), rs.getString(3),
                        rs.getString(4)), "Y".equals(rs.getString(5))));
            }
        }
        return out;
    }

    // ------------------------------------------------------------ writing

    /**
     * Records a new assessment as PENDING; returns its cert_id.
     *
     * @param ratings Quality, Safety, Cycle time, Standard work (GOOD / OK / NEEDS_WORK)
     */
    public long insertPending(Connection conn, long employeeId, long sectionId, String levelCode, long assessedBy,
                              Timestamp assessedAt, String note, List<String> ratings) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO certification (employee_id, section_id, level_code, status, assessed_by, assessed_at, "
                + "assessment_note, rating_quality, rating_safety, rating_cycle, rating_standard) "
                + "VALUES (?, ?, ?, 'PENDING', ?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, employeeId);
            ps.setLong(2, sectionId);
            ps.setString(3, levelCode);
            ps.setLong(4, assessedBy);
            ps.setTimestamp(5, assessedAt);
            ps.setString(6, note);
            for (int i = 0; i < 4; i++) {
                ps.setString(7 + i, ratings.get(i));
            }
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    /**
     * PENDING -> ACTIVE, with the SV's signature; only once the TL has signed.
     * Returns rows changed (0 = no longer PENDING, or not signed by the TL).
     */
    public int approve(Connection conn, long certId, long decidedBy, Timestamp decidedAt, String note,
                       LocalDate approvedOn, LocalDate expiresOn, long svSignatureId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE certification SET status = 'ACTIVE', decided_by = ?, decided_at = ?, decision_note = ?, "
                + "approved_on = ?, expires_on = ?, sv_signature_id = ? "
                + "WHERE cert_id = ? AND status = 'PENDING' AND tl_signature_id IS NOT NULL")) {
            ps.setLong(1, decidedBy);
            ps.setTimestamp(2, decidedAt);
            ps.setString(3, note);
            ps.setDate(4, Date.valueOf(approvedOn));
            ps.setDate(5, Date.valueOf(expiresOn));
            ps.setLong(6, svSignatureId);
            ps.setLong(7, certId);
            return ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------ signatures (owner, 2026-12-01)

    /** Stores a drawn signature (checked PNG) and returns its id. */
    public long insertSignature(Connection conn, long employeeId, Timestamp at, byte[] png) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO signature (employee_id, signed_at, image_png) VALUES (?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, employeeId);
            ps.setTimestamp(2, at);
            ps.setBytes(3, png);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    /** Who drew this signature, or null if there is no such signature. */
    public Long signatureOwner(Connection conn, long signatureId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT employee_id FROM signature WHERE signature_id = ?")) {
            ps.setLong(1, signatureId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    /** The PNG of a signature, or null. */
    public byte[] signatureImage(Connection conn, long signatureId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT image_png FROM signature WHERE signature_id = ?")) {
            ps.setLong(1, signatureId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBytes(1) : null;
            }
        }
    }

    /** The TL's signature on a PENDING assessment not signed yet. Returns rows changed. */
    public int signAsTl(Connection conn, long certId, long signatureId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE certification SET tl_signature_id = ? "
                + "WHERE cert_id = ? AND status = 'PENDING' AND tl_signature_id IS NULL")) {
            ps.setLong(1, signatureId);
            ps.setLong(2, certId);
            return ps.executeUpdate();
        }
    }

    /** ACTIVE -> SUPERSEDED by a newer certification. Returns rows changed. */
    public int supersede(Connection conn, long oldCertId, long newCertId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE certification SET status = 'SUPERSEDED', superseded_by_id = ? "
                + "WHERE cert_id = ? AND status = 'ACTIVE'")) {
            ps.setLong(1, newCertId);
            ps.setLong(2, oldCertId);
            return ps.executeUpdate();
        }
    }

    /** PENDING -> REJECTED. Returns rows changed. */
    public int reject(Connection conn, long certId, long decidedBy, Timestamp decidedAt, String note)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE certification SET status = 'REJECTED', decided_by = ?, decided_at = ?, decision_note = ? "
                + "WHERE cert_id = ? AND status = 'PENDING'")) {
            ps.setLong(1, decidedBy);
            ps.setTimestamp(2, decidedAt);
            ps.setString(3, note);
            ps.setLong(4, certId);
            return ps.executeUpdate();
        }
    }

    /** ACTIVE -> VOIDED. Returns rows changed. */
    public int voidCert(Connection conn, long certId, long voidedBy, Timestamp voidedAt, String reasonCode,
                        String note) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE certification SET status = 'VOIDED', voided_by = ?, voided_at = ?, void_reason_code = ?, "
                + "void_note = ? WHERE cert_id = ? AND status = 'ACTIVE'")) {
            ps.setLong(1, voidedBy);
            ps.setTimestamp(2, voidedAt);
            ps.setString(3, reasonCode);
            ps.setString(4, note);
            ps.setLong(5, certId);
            return ps.executeUpdate();
        }
    }

    private static LocalDate date(Date d) {
        return d == null ? null : d.toLocalDate();
    }
}
