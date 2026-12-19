package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.ajinusa.aspire.model.Training;
import com.ajinusa.aspire.model.TrainingCert;
import com.ajinusa.aspire.util.LocalText;

/** Trainings and their certificates (owner, 2026-12-05): tables training, training_cert, station_training. */
public class TrainingDao {

    private static final String T_COLUMNS = "t.training_id, t.code, t.name, t.name_es, t.name_ko, t.description, "
            + "t.validity_months, t.passing_score, t.approver_role, t.driver_yn, t.active_yn";

    private static final String C_SELECT = "SELECT c.tcert_id, c.training_id, t.name, t.name_es, t.name_ko, "
            + "c.employee_id, e.associate_id, " + NameColumns.lastFirst("e") + ", e.shift_code, c.trained_on, c.score, "
            + "c.trainer_name, c.note, c.status, c.expires_on, c.recorded_by, " + NameColumns.lastFirst("r")
            + ", c.recorded_at, c.recorder_signature_id, " + NameColumns.lastFirst("d") + ", c.decided_at, "
            + "c.decision_note, c.approver_signature_id, " + NameColumns.lastFirst("v") + ", c.voided_at, c.void_note "
            + "FROM training_cert c JOIN training t ON t.training_id = c.training_id "
            + "JOIN employee e ON e.employee_id = c.employee_id "
            + "JOIN employee r ON r.employee_id = c.recorded_by "
            + "LEFT JOIN employee d ON d.employee_id = c.decided_by "
            + "LEFT JOIN employee v ON v.employee_id = c.voided_by ";

    // ------------------------------------------------------------------ training types

    /** Every training (active first, then by name), with how many hold a valid / pending one. */
    public List<Training> list(Connection conn, LocalDate today) throws SQLException {
        List<Training> out = new ArrayList<Training>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT " + T_COLUMNS + ", "
                + "(SELECT COUNT(*) FROM training_cert c JOIN employee e ON e.employee_id = c.employee_id "
                + " WHERE c.training_id = t.training_id AND c.status = 'ACTIVE' AND e.status = 'ACTIVE' "
                + " AND (c.expires_on IS NULL OR c.expires_on >= ?)), "
                + "(SELECT COUNT(*) FROM training_cert c WHERE c.training_id = t.training_id AND c.status = 'PENDING') "
                + "FROM training t ORDER BY CASE WHEN t.active_yn = 'Y' THEN 0 ELSE 1 END, UPPER(t.name)")) {
            ps.setDate(1, Date.valueOf(today));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Training t = readTraining(rs);
                    t.setActiveCount(rs.getInt(12));
                    t.setPendingCount(rs.getInt(13));
                    out.add(t);
                }
            }
        }
        return out;
    }

    public Training find(Connection conn, long trainingId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT " + T_COLUMNS + " FROM training t WHERE t.training_id = ?")) {
            ps.setLong(1, trainingId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? readTraining(rs) : null;
            }
        }
    }

    /** Another training with this English name (ignoring case), or null. */
    public Long findByName(Connection conn, String name) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT training_id FROM training WHERE UPPER(name) = UPPER(?)")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    public boolean codeExists(Connection conn, String code) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM training WHERE code = ?")) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public long insert(Connection conn, Training t, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO training (code, name, name_es, name_ko, "
                + "description, validity_months, passing_score, approver_role, driver_yn, active_yn, created_by, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, t.getCode());
            int i = bindTraining(ps, 2, t);
            ps.setLong(i, by);
            ps.setTimestamp(i + 1, at);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public void update(Connection conn, Training t) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE training SET name = ?, name_es = ?, name_ko = ?, "
                + "description = ?, validity_months = ?, passing_score = ?, approver_role = ?, driver_yn = ?, "
                + "active_yn = ? WHERE training_id = ?")) {
            int i = bindTraining(ps, 1, t);
            ps.setLong(i, t.getTrainingId());
            ps.executeUpdate();
        }
    }

    /** Binds name .. active from index i; returns the next index. */
    private static int bindTraining(PreparedStatement ps, int i, Training t) throws SQLException {
        ps.setString(i++, t.getNameEn());
        ps.setString(i++, t.getNameEs());
        ps.setString(i++, t.getNameKo());
        ps.setString(i++, t.getDescription());
        if (t.getValidityMonths() == null) {
            ps.setNull(i++, Types.NUMERIC);
        } else {
            ps.setInt(i++, t.getValidityMonths());
        }
        ps.setBigDecimal(i++, t.getPassingScore());
        ps.setString(i++, t.getApproverRole());
        ps.setString(i++, t.isDriver() ? "Y" : "N");
        ps.setString(i++, t.isActive() ? "Y" : "N");
        return i;
    }

    private static Training readTraining(ResultSet rs) throws SQLException {
        Training t = new Training();
        t.setTrainingId(rs.getLong(1));
        t.setCode(rs.getString(2));
        t.setNameEn(rs.getString(3));
        t.setNameEs(rs.getString(4));
        t.setNameKo(rs.getString(5));
        t.setDescription(rs.getString(6));
        int v = rs.getInt(7);
        t.setValidityMonths(rs.wasNull() ? null : v);
        t.setPassingScore(rs.getBigDecimal(8));
        t.setApproverRole(rs.getString(9));
        t.setDriver("Y".equals(rs.getString(10)));
        t.setActive("Y".equals(rs.getString(11)));
        return t;
    }

    // ------------------------------------------------------------------ certificates

    /** Certificates of one training (trainingId) or one person (employeeId), newest first. */
    public List<TrainingCert> certs(Connection conn, Long trainingId, Long employeeId) throws SQLException {
        List<TrainingCert> out = new ArrayList<TrainingCert>();
        String where = trainingId != null ? "WHERE c.training_id = ? " : employeeId != null ? "WHERE c.employee_id = ? " : "";
        try (PreparedStatement ps = conn.prepareStatement(C_SELECT + where
                + "ORDER BY c.trained_on DESC, c.tcert_id DESC")) {
            if (trainingId != null) {
                ps.setLong(1, trainingId);
            } else if (employeeId != null) {
                ps.setLong(1, employeeId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(readCert(rs));
                }
            }
        }
        return out;
    }

    /** Every PENDING certificate (the approvers' list). */
    public List<TrainingCert> pending(Connection conn) throws SQLException {
        List<TrainingCert> out = new ArrayList<TrainingCert>();
        try (PreparedStatement ps = conn.prepareStatement(C_SELECT + "WHERE c.status = 'PENDING' ORDER BY c.recorded_at")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(readCert(rs));
                }
            }
        }
        return out;
    }

    public TrainingCert findCert(Connection conn, long certId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(C_SELECT + "WHERE c.tcert_id = ?")) {
            ps.setLong(1, certId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? readCert(rs) : null;
            }
        }
    }

    /** The id of the person's certificate of this training in this status, or null. */
    public Long certIn(Connection conn, long employeeId, long trainingId, String status) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT tcert_id FROM training_cert "
                + "WHERE employee_id = ? AND training_id = ? AND status = ?")) {
            ps.setLong(1, employeeId);
            ps.setLong(2, trainingId);
            ps.setString(3, status);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    public long insertCert(Connection conn, TrainingCert c, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO training_cert (training_id, employee_id, "
                + "trained_on, score, trainer_name, note, status, expires_on, recorded_by, recorded_at, "
                + "recorder_signature_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, c.getTrainingId());
            ps.setLong(2, c.getEmployeeId());
            ps.setDate(3, Date.valueOf(c.getTrainedOn()));
            ps.setBigDecimal(4, c.getScore());
            ps.setString(5, c.getTrainerName());
            ps.setString(6, c.getNote());
            ps.setString(7, c.getStatus());
            setDate(ps, 8, c.getExpiresOn());
            ps.setLong(9, c.getRecordedBy());
            ps.setTimestamp(10, at);
            ps.setLong(11, c.getRecorderSignatureId());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    /** PENDING -> ACTIVE or REJECTED (guarded). Returns rows changed. */
    public int decide(Connection conn, long certId, String status, long by, String note, Long signatureId, Timestamp at)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE training_cert SET status = ?, decided_by = ?, "
                + "decided_at = ?, decision_note = ?, approver_signature_id = ? WHERE tcert_id = ? AND status = 'PENDING'")) {
            ps.setString(1, status);
            ps.setLong(2, by);
            ps.setTimestamp(3, at);
            ps.setString(4, note);
            if (signatureId == null) {
                ps.setNull(5, Types.NUMERIC);
            } else {
                ps.setLong(5, signatureId);
            }
            ps.setLong(6, certId);
            return ps.executeUpdate();
        }
    }

    /** ACTIVE -> SUPERSEDED by a newer one (guarded). */
    public int supersede(Connection conn, long oldId, long newId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE training_cert SET status = 'SUPERSEDED', "
                + "superseded_by_id = ? WHERE tcert_id = ? AND status = 'ACTIVE'")) {
            ps.setLong(1, newId);
            ps.setLong(2, oldId);
            return ps.executeUpdate();
        }
    }

    /** ACTIVE -> VOIDED (guarded). */
    public int voidCert(Connection conn, long certId, long by, String note, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE training_cert SET status = 'VOIDED', voided_by = ?, "
                + "voided_at = ?, void_note = ? WHERE tcert_id = ? AND status = 'ACTIVE'")) {
            ps.setLong(1, by);
            ps.setTimestamp(2, at);
            ps.setString(3, note);
            ps.setLong(4, certId);
            return ps.executeUpdate();
        }
    }

    private static TrainingCert readCert(ResultSet rs) throws SQLException {
        TrainingCert c = new TrainingCert();
        c.setCertId(rs.getLong(1));
        c.setTrainingId(rs.getLong(2));
        c.setTrainingName(new LocalText(rs.getString(3), rs.getString(4), rs.getString(5)));
        c.setEmployeeId(rs.getLong(6));
        c.setAssociateId(rs.getString(7));
        c.setName(rs.getString(8));
        c.setShiftCode(rs.getString(9));
        c.setTrainedOn(rs.getDate(10).toLocalDate());
        c.setScore(rs.getBigDecimal(11));
        c.setTrainerName(rs.getString(12));
        c.setNote(rs.getString(13));
        c.setStatus(rs.getString(14));
        Date exp = rs.getDate(15);
        c.setExpiresOn(exp == null ? null : exp.toLocalDate());
        c.setRecordedBy(rs.getLong(16));
        c.setRecordedByName(rs.getString(17));
        c.setRecordedAt(WarningDao.stamp(rs.getTimestamp(18)));
        long rsig = rs.getLong(19);
        c.setRecorderSignatureId(rs.wasNull() ? null : rsig);
        c.setDecidedByName(rs.getString(20));
        c.setDecidedAt(WarningDao.stamp(rs.getTimestamp(21)));
        c.setDecisionNote(rs.getString(22));
        long asig = rs.getLong(23);
        c.setApproverSignatureId(rs.wasNull() ? null : asig);
        c.setVoidedByName(rs.getString(24));
        c.setVoidedAt(WarningDao.stamp(rs.getTimestamp(25)));
        c.setVoidNote(rs.getString(26));
        return c;
    }

    // ------------------------------------------------------------------ who holds what (rosters)

    /**
     * The trainings each section needs: those set on any of its ACTIVE stations (active
     * trainings only). sectionId -> training ids; sections needing none are left out.
     */
    public Map<Long, Set<Long>> requiredBySection(Connection conn, Collection<Long> sectionIds) throws SQLException {
        Map<Long, Set<Long>> out = new HashMap<Long, Set<Long>>();
        if (sectionIds.isEmpty()) {
            return out;
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT s.section_id, st.training_id FROM station_training st "
                + "JOIN station s ON s.station_id = st.station_id JOIN training t ON t.training_id = st.training_id "
                + "WHERE s.active_yn = 'Y' AND t.active_yn = 'Y' AND s.section_id IN (" + marks(sectionIds.size()) + ")")) {
            int i = 1;
            for (Long id : sectionIds) {
                ps.setLong(i++, id);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.computeIfAbsent(rs.getLong(1), k -> new LinkedHashSet<Long>()).add(rs.getLong(2));
                }
            }
        }
        return out;
    }

    /** Who holds a valid certificate of these trainings on a date: trainingId -> employee ids. */
    public Map<Long, Set<Long>> holders(Connection conn, Collection<Long> trainingIds, LocalDate onDate)
            throws SQLException {
        Map<Long, Set<Long>> out = new HashMap<Long, Set<Long>>();
        if (trainingIds.isEmpty()) {
            return out;
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT training_id, employee_id FROM training_cert "
                + "WHERE status = 'ACTIVE' AND (expires_on IS NULL OR expires_on >= ?) "
                + "AND training_id IN (" + marks(trainingIds.size()) + ")")) {
            ps.setDate(1, Date.valueOf(onDate));
            int i = 2;
            for (Long id : trainingIds) {
                ps.setLong(i++, id);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.computeIfAbsent(rs.getLong(1), k -> new java.util.HashSet<Long>()).add(rs.getLong(2));
                }
            }
        }
        return out;
    }

    /** The trainings a person holds valid on a date. */
    public Set<Long> held(Connection conn, long employeeId, LocalDate onDate) throws SQLException {
        Set<Long> out = new java.util.HashSet<Long>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT training_id FROM training_cert "
                + "WHERE employee_id = ? AND status = 'ACTIVE' AND (expires_on IS NULL OR expires_on >= ?)")) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(onDate));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1));
                }
            }
        }
        return out;
    }

    /** Active trainings forklift drivers must hold (driver_yn = Y). */
    public List<Long> driverTrainings(Connection conn) throws SQLException {
        List<Long> out = new ArrayList<Long>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT training_id FROM training WHERE driver_yn = 'Y' AND active_yn = 'Y' ORDER BY training_id")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1));
                }
            }
        }
        return out;
    }

    /** Names of trainings by id in the three languages (screens: ui:local). */
    public Map<Long, LocalText> localNames(Connection conn) throws SQLException {
        Map<Long, LocalText> out = new LinkedHashMap<Long, LocalText>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT training_id, name, name_es, name_ko FROM training ORDER BY UPPER(name)")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.put(rs.getLong(1), new LocalText(rs.getString(2), rs.getString(3), rs.getString(4)));
                }
            }
        }
        return out;
    }

    /**
     * Required trainings of some sections, and who holds them (owner, 2026-12-10: trainings
     * counted everywhere, not only on rosters). Loaded once for a page.
     */
    public static final class Needs {
        private final Map<Long, Set<Long>> need;
        private final Map<Long, Set<Long>> holders;
        private final Map<Long, LocalText> names;

        Needs(Map<Long, Set<Long>> need, Map<Long, Set<Long>> holders, Map<Long, LocalText> names) {
            this.need = need;
            this.holders = holders;
            this.names = names;
        }

        /** True when the section's stations need any training. */
        public boolean needs(long sectionId) {
            Set<Long> n = need.get(sectionId);
            return n != null && !n.isEmpty();
        }

        /** The trainings the section needs (empty = none). */
        public List<LocalText> needed(long sectionId) {
            List<LocalText> out = new java.util.ArrayList<LocalText>();
            Set<Long> n = need.get(sectionId);
            if (n != null) {
                for (Long t : n) {
                    out.add(names.get(t));
                }
            }
            return out;
        }

        /** The trainings of the section this person lacks (empty = holds them all, or none needed). */
        public List<LocalText> missing(long sectionId, long employeeId) {
            List<LocalText> out = new java.util.ArrayList<LocalText>();
            Set<Long> n = need.get(sectionId);
            if (n != null) {
                for (Long t : n) {
                    Set<Long> h = holders.get(t);
                    if (h == null || !h.contains(employeeId)) {
                        out.add(names.get(t));
                    }
                }
            }
            return out;
        }

        public boolean holdsAll(long sectionId, long employeeId) {
            return missing(sectionId, employeeId).isEmpty();
        }
    }

    /** What these sections need and who holds it on the date (see Needs). */
    public Needs needs(Connection conn, Collection<Long> sectionIds, LocalDate onDate) throws SQLException {
        Map<Long, Set<Long>> need = requiredBySection(conn, sectionIds);
        Set<Long> all = new java.util.HashSet<Long>();
        for (Set<Long> s : need.values()) {
            all.addAll(s);
        }
        return new Needs(need, holders(conn, all, onDate), all.isEmpty() ? new HashMap<Long, LocalText>() : localNames(conn));
    }

    /** English names of trainings by id (messages and audit). */
    public Map<Long, String> names(Connection conn) throws SQLException {
        Map<Long, String> out = new LinkedHashMap<Long, String>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT training_id, name FROM training ORDER BY UPPER(name)")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.put(rs.getLong(1), rs.getString(2));
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ stations

    /** The trainings set on each station of a section: stationId -> training ids. */
    public Map<Long, Set<Long>> stationTrainings(Connection conn, long sectionId) throws SQLException {
        Map<Long, Set<Long>> out = new HashMap<Long, Set<Long>>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT st.station_id, st.training_id FROM station_training st "
                + "JOIN station s ON s.station_id = st.station_id WHERE s.section_id = ?")) {
            ps.setLong(1, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.computeIfAbsent(rs.getLong(1), k -> new LinkedHashSet<Long>()).add(rs.getLong(2));
                }
            }
        }
        return out;
    }

    public void addStationTraining(Connection conn, long stationId, long trainingId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO station_training (station_id, training_id) VALUES (?, ?)")) {
            ps.setLong(1, stationId);
            ps.setLong(2, trainingId);
            ps.executeUpdate();
        }
    }

    public void removeStationTraining(Connection conn, long stationId, long trainingId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM station_training WHERE station_id = ? AND training_id = ?")) {
            ps.setLong(1, stationId);
            ps.setLong(2, trainingId);
            ps.executeUpdate();
        }
    }

    /** "Line · Section · Station" of every active station needing this training. */
    public List<String> stationsNeeding(Connection conn, long trainingId) throws SQLException {
        List<String> out = new ArrayList<String>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT l.name, s.name, st.name FROM station_training x "
                + "JOIN station st ON st.station_id = x.station_id JOIN section s ON s.section_id = st.section_id "
                + "JOIN line l ON l.line_id = s.line_id WHERE x.training_id = ? AND st.active_yn = 'Y' "
                + "ORDER BY UPPER(l.name), UPPER(s.name), UPPER(st.name)")) {
            ps.setLong(1, trainingId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getString(1) + " · " + rs.getString(2) + " · " + rs.getString(3));
                }
            }
        }
        return out;
    }

    private static String marks(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(i == 0 ? "?" : ", ?");
        }
        return sb.toString();
    }

    private static void setDate(PreparedStatement ps, int i, LocalDate d) throws SQLException {
        if (d == null) {
            ps.setNull(i, Types.DATE);
        } else {
            ps.setDate(i, Date.valueOf(d));
        }
    }
}
