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
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ajinusa.aspire.model.QualityDefect;

/**
 * SQL for quality defects (owner, 2026-12-11): quality_defect, quality_defect_line, quality_occurrence,
 * quality_picture, quality_leader_sign, quality_worker_sign. Rules live in QualityService.
 */
public class QualityDao {

    // ------------------------------------------------------------------ defects

    public long insertDefect(Connection conn, String kind, String title, String category, String type, Long sectionId,
                             Long stationId, boolean critical, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO quality_defect (category_code, type_code, section_id, station_id, critical_yn, created_by, "
                + "created_at, kind_code, title) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, category);
            ps.setString(2, type);
            setLong(ps, 3, sectionId);
            setLong(ps, 4, stationId);
            ps.setString(5, critical ? "Y" : "N");
            ps.setLong(6, by);
            ps.setTimestamp(7, at);
            ps.setString(8, kind);
            ps.setString(9, title);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    public void updateDefect(Connection conn, long defectId, String title, String category, String type, Long sectionId,
                             Long stationId, boolean critical, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE quality_defect SET category_code = ?, type_code = ?, section_id = ?, station_id = ?, "
                + "critical_yn = ?, updated_by = ?, updated_at = ?, title = ? WHERE defect_id = ?")) {
            ps.setString(1, category);
            ps.setString(2, type);
            setLong(ps, 3, sectionId);
            setLong(ps, 4, stationId);
            ps.setString(5, critical ? "Y" : "N");
            ps.setLong(6, by);
            ps.setTimestamp(7, at);
            ps.setString(8, title);
            ps.setLong(9, defectId);
            ps.executeUpdate();
        }
    }

    /** Marks the report discarded; 0 when it was already. */
    public int discardDefect(Connection conn, long defectId, String note, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE quality_defect SET status = 'DISCARDED', discarded_by = ?, discarded_at = ?, discard_note = ? "
                + "WHERE defect_id = ? AND status = 'OPEN'")) {
            ps.setLong(1, by);
            ps.setTimestamp(2, at);
            ps.setString(3, note);
            ps.setLong(4, defectId);
            return ps.executeUpdate();
        }
    }

    private static void setLong(PreparedStatement ps, int i, Long v) throws SQLException {
        if (v == null) {
            ps.setNull(i, java.sql.Types.BIGINT);
        } else {
            ps.setLong(i, v);
        }
    }

    /** Locks the defect row (recurrence numbers, line changes); false if there is no such defect. */
    public boolean lock(Connection conn, long defectId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT defect_id FROM quality_defect WHERE defect_id = ? FOR UPDATE")) {
            ps.setLong(1, defectId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public void addLine(Connection conn, long defectId, long lineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO quality_defect_line (defect_id, line_id) VALUES (?, ?)")) {
            ps.setLong(1, defectId);
            ps.setLong(2, lineId);
            ps.executeUpdate();
        }
    }

    public void removeLine(Connection conn, long defectId, long lineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM quality_defect_line WHERE defect_id = ? AND line_id = ?")) {
            ps.setLong(1, defectId);
            ps.setLong(2, lineId);
            ps.executeUpdate();
        }
    }

    /** Every defect, newest first (title, who recorded it, number of occurrences, last date). */
    public List<QualityDefect> all(Connection conn) throws SQLException {
        return defects(conn, null);
    }

    public QualityDefect find(Connection conn, long defectId) throws SQLException {
        List<QualityDefect> one = defects(conn, defectId);
        return one.isEmpty() ? null : one.get(0);
    }

    private List<QualityDefect> defects(Connection conn, Long defectId) throws SQLException {
        String sql = "SELECT d.defect_id, d.category_code, d.type_code, " + NameColumns.lastFirst("c") + ", d.created_at, "
                + "(SELECT COUNT(*) FROM quality_occurrence o WHERE o.defect_id = d.defect_id AND o.status = 'OPEN'), "
                + "(SELECT MAX(o.occurred_on) FROM quality_occurrence o WHERE o.defect_id = d.defect_id "
                + "AND o.status = 'OPEN'), "
                + "d.section_id, s.name, sl.name, d.station_id, st.name, d.status, " + NameColumns.lastFirst("x")
                + ", d.discarded_at, d.discard_note, d.critical_yn, d.kind_code, d.title "
                + "FROM quality_defect d JOIN employee c ON c.employee_id = d.created_by "
                + "LEFT JOIN section s ON s.section_id = d.section_id LEFT JOIN line sl ON sl.line_id = s.line_id "
                + "LEFT JOIN station st ON st.station_id = d.station_id "
                + "LEFT JOIN employee x ON x.employee_id = d.discarded_by "
                + (defectId == null ? "" : "WHERE d.defect_id = ? ")
                + "ORDER BY d.defect_id DESC";
        List<QualityDefect> out = new ArrayList<QualityDefect>();
        Map<Long, QualityDefect> byId = new HashMap<Long, QualityDefect>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (defectId != null) {
                ps.setLong(1, defectId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    QualityDefect d = new QualityDefect(rs.getLong(1), rs.getString(2), rs.getString(3),
                            rs.getString(4), WarningDao.stamp(rs.getTimestamp(5)));
                    d.setOccurrenceCount(rs.getInt(6));
                    Date last = rs.getDate(7);
                    d.setLastOccurredOn(last == null ? null : last.toLocalDate());
                    long section = rs.getLong(8);
                    if (!rs.wasNull()) {
                        d.setSection(section, rs.getString(9), rs.getString(10));
                    }
                    long station = rs.getLong(11);
                    if (!rs.wasNull()) {
                        d.setStation(station, rs.getString(12));
                    }
                    if ("DISCARDED".equals(rs.getString(13))) {
                        d.setDiscarded(rs.getString(14), WarningDao.stamp(rs.getTimestamp(15)), rs.getString(16));
                    }
                    d.setCritical("Y".equals(rs.getString(17)));
                    d.setKind(rs.getString(18), rs.getString(19));
                    out.add(d);
                    byId.put(d.getDefectId(), d);
                }
            }
        }
        String lines = "SELECT dl.defect_id, l.line_id, l.name FROM quality_defect_line dl "
                + "JOIN line l ON l.line_id = dl.line_id "
                + (defectId == null ? "" : "WHERE dl.defect_id = ? ") + "ORDER BY l.name";
        try (PreparedStatement ps = conn.prepareStatement(lines)) {
            if (defectId != null) {
                ps.setLong(1, defectId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    QualityDefect d = byId.get(rs.getLong(1));
                    if (d != null) {
                        d.getLines().add(new QualityDefect.LineRef(rs.getLong(2), rs.getString(3)));
                    }
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ occurrences

    public int nextSeq(Connection conn, long defectId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COALESCE(MAX(seq), 0) + 1 FROM quality_occurrence WHERE defect_id = ?")) {
            ps.setLong(1, defectId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public long insertOccurrence(Connection conn, long defectId, int seq, LocalDate occurredOn, LocalDate workDate,
                                 String description, String foundAt, String rootCause, long by, Timestamp at)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO quality_occurrence (defect_id, seq, occurred_on, work_date, description, found_at, "
                + "root_cause, recorded_by, recorded_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, defectId);
            ps.setInt(2, seq);
            ps.setDate(3, Date.valueOf(occurredOn));
            ps.setDate(4, Date.valueOf(workDate));
            ps.setString(5, description);
            ps.setString(6, foundAt);
            ps.setString(7, rootCause);
            ps.setLong(8, by);
            ps.setTimestamp(9, at);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    public void updateOccurrence(Connection conn, long occurrenceId, LocalDate occurredOn, String description,
                                 String foundAt, String rootCause, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE quality_occurrence SET occurred_on = ?, description = ?, found_at = ?, root_cause = ?, "
                + "updated_by = ?, updated_at = ? WHERE occurrence_id = ?")) {
            ps.setDate(1, Date.valueOf(occurredOn));
            ps.setString(2, description);
            ps.setString(3, foundAt);
            ps.setString(4, rootCause);
            ps.setLong(5, by);
            ps.setTimestamp(6, at);
            ps.setLong(7, occurrenceId);
            ps.executeUpdate();
        }
    }

    /** Marks a recurrence discarded; 0 when it was already. */
    public int discardOccurrence(Connection conn, long occurrenceId, String note, long by, Timestamp at)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE quality_occurrence SET status = 'DISCARDED', discarded_by = ?, discarded_at = ?, "
                + "discard_note = ? WHERE occurrence_id = ? AND status = 'OPEN'")) {
            ps.setLong(1, by);
            ps.setTimestamp(2, at);
            ps.setString(3, note);
            ps.setLong(4, occurrenceId);
            return ps.executeUpdate();
        }
    }

    /** The defect's occurrences, newest first, with their picture ids (pictures removed left out). */
    public List<QualityDefect.Occurrence> occurrences(Connection conn, long defectId) throws SQLException {
        List<QualityDefect.Occurrence> out = new ArrayList<QualityDefect.Occurrence>();
        Map<Long, QualityDefect.Occurrence> byId = new HashMap<Long, QualityDefect.Occurrence>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT o.occurrence_id, o.seq, o.occurred_on, o.work_date, o.description, o.found_at, o.root_cause, "
                + NameColumns.lastFirst("r") + ", o.recorded_at, o.status, " + NameColumns.lastFirst("x")
                + ", o.discarded_at, o.discard_note FROM quality_occurrence o "
                + "JOIN employee r ON r.employee_id = o.recorded_by "
                + "LEFT JOIN employee x ON x.employee_id = o.discarded_by "
                + "WHERE o.defect_id = ? ORDER BY o.seq DESC")) {
            ps.setLong(1, defectId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    QualityDefect.Occurrence o = new QualityDefect.Occurrence(rs.getLong(1), rs.getInt(2),
                            rs.getDate(3).toLocalDate(), rs.getDate(4).toLocalDate(), rs.getString(5),
                            rs.getString(6), rs.getString(7), rs.getString(8), WarningDao.stamp(rs.getTimestamp(9)));
                    if ("DISCARDED".equals(rs.getString(10))) {
                        o.setDiscarded(rs.getString(11), WarningDao.stamp(rs.getTimestamp(12)), rs.getString(13));
                    }
                    out.add(o);
                    byId.put(o.getOccurrenceId(), o);
                }
            }
        }
        // Numbers counting only the occurrences kept: 1 = the first time, 2 = first recurrence ...
        int n = 0;
        for (int i = out.size() - 1; i >= 0; i--) {
            if (!out.get(i).isDiscarded()) {
                out.get(i).setNumber(++n);
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT p.occurrence_id, p.picture_id FROM quality_picture p "
                + "JOIN quality_occurrence o ON o.occurrence_id = p.occurrence_id WHERE o.defect_id = ? "
                + "AND p.removed_at IS NULL ORDER BY p.picture_id")) {
            ps.setLong(1, defectId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    QualityDefect.Occurrence o = byId.get(rs.getLong(1));
                    if (o != null) {
                        o.getPictureIds().add(rs.getLong(2));
                    }
                }
            }
        }
        return out;
    }

    /** {defect id, seq, work date, discarded (Boolean)} of an occurrence, or null. */
    public Object[] occurrenceInfo(Connection conn, long occurrenceId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT defect_id, seq, work_date, status FROM quality_occurrence WHERE occurrence_id = ?")) {
            ps.setLong(1, occurrenceId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Object[] {rs.getLong(1), rs.getInt(2), rs.getDate(3).toLocalDate(),
                        "DISCARDED".equals(rs.getString(4))} : null;
            }
        }
    }

    // ------------------------------------------------------------------ sections and stations

    /** Active sections of active lines with their active stations, by line name then section name. */
    public List<QualityDefect.SectionChoice> sectionChoices(Connection conn) throws SQLException {
        List<QualityDefect.SectionChoice> out = new ArrayList<QualityDefect.SectionChoice>();
        Map<Long, QualityDefect.SectionChoice> byId = new HashMap<Long, QualityDefect.SectionChoice>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT s.section_id, s.line_id, l.name, s.name FROM section s JOIN line l ON l.line_id = s.line_id "
                + "WHERE s.active_yn = 'Y' AND l.active_yn = 'Y' ORDER BY l.name, s.name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                QualityDefect.SectionChoice c = new QualityDefect.SectionChoice(rs.getLong(1), rs.getLong(2),
                        rs.getString(3), rs.getString(4));
                out.add(c);
                byId.put(c.getSectionId(), c);
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT section_id, station_id, name FROM station WHERE active_yn = 'Y' ORDER BY name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                QualityDefect.SectionChoice c = byId.get(rs.getLong(1));
                if (c != null) {
                    c.getStations().add(new QualityDefect.StationChoice(rs.getLong(2), rs.getString(3)));
                }
            }
        }
        return out;
    }

    /** {line id, name, active} of a section (its line active too), or null. */
    public Object[] sectionInfo(Connection conn, long sectionId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT s.line_id, s.name, CASE WHEN s.active_yn = 'Y' AND l.active_yn = 'Y' THEN 1 ELSE 0 END "
                + "FROM section s JOIN line l ON l.line_id = s.line_id WHERE s.section_id = ?")) {
            ps.setLong(1, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Object[] {rs.getLong(1), rs.getString(2), rs.getInt(3) == 1} : null;
            }
        }
    }

    /** {section id, name, active} of a station, or null. */
    public Object[] stationInfo(Connection conn, long stationId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT section_id, name, active_yn FROM station WHERE station_id = ?")) {
            ps.setLong(1, stationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Object[] {rs.getLong(1), rs.getString(2), "Y".equals(rs.getString(3))} : null;
            }
        }
    }

    // ------------------------------------------------------------------ pictures

    public long insertPicture(Connection conn, long occurrenceId, String contentType, byte[] data, long by,
                              Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO quality_picture (occurrence_id, content_type, image_data, byte_size, uploaded_by, "
                + "uploaded_at) VALUES (?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, occurrenceId);
            ps.setString(2, contentType);
            ps.setBytes(3, data);
            ps.setLong(4, data.length);
            ps.setLong(5, by);
            ps.setTimestamp(6, at);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    public int pictureCount(Connection conn, long occurrenceId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM quality_picture WHERE occurrence_id = ? AND removed_at IS NULL")) {
            ps.setLong(1, occurrenceId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** {content type, bytes} of a picture, or null. */
    public Object[] picture(Connection conn, long pictureId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT content_type, image_data FROM quality_picture WHERE picture_id = ? AND removed_at IS NULL")) {
            ps.setLong(1, pictureId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Object[] {rs.getString(1), rs.getBytes(2)} : null;
            }
        }
    }

    /** The occurrence of a picture still shown, or null. */
    public Long pictureOccurrence(Connection conn, long pictureId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT occurrence_id FROM quality_picture WHERE picture_id = ? AND removed_at IS NULL")) {
            ps.setLong(1, pictureId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    /** Hides a picture (kept); 0 when it was removed already. */
    public int removePicture(Connection conn, long pictureId, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE quality_picture SET removed_by = ?, removed_at = ? WHERE picture_id = ? AND removed_at IS NULL")) {
            ps.setLong(1, by);
            ps.setTimestamp(2, at);
            ps.setLong(3, pictureId);
            return ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------ TL / SV signatures

    /** The signatures given on the defect's occurrences: occurrence id -> slots signed (filled in as signed). */
    public void loadLeaderSigns(Connection conn, long defectId, Map<String, QualityDefect.LeaderSlot> slotByKey)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT s.occurrence_id, s.line_id, s.shift_code, s.role_code, s.employee_id, "
                + NameColumns.lastFirst("e") + ", s.signature_id, s.signed_at FROM quality_leader_sign s "
                + "JOIN quality_occurrence o ON o.occurrence_id = s.occurrence_id "
                + "JOIN employee e ON e.employee_id = s.employee_id WHERE o.defect_id = ?")) {
            ps.setLong(1, defectId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    QualityDefect.LeaderSlot slot = slotByKey.get(slotKey(rs.getLong(1), rs.getLong(2),
                            rs.getString(3), rs.getString(4)));
                    if (slot != null) {
                        slot.setSigned(rs.getLong(5), rs.getString(6), rs.getLong(7),
                                WarningDao.stamp(rs.getTimestamp(8)));
                    }
                }
            }
        }
    }

    /** Key of a slot in the map above. */
    public static String slotKey(long occurrenceId, long lineId, String shift, String role) {
        return occurrenceId + "|" + lineId + "|" + shift + "|" + role;
    }

    /** Signs a slot; 0 when it was signed already (two people at once). */
    public int insertLeaderSign(Connection conn, long occurrenceId, long lineId, String shift, String role,
                                long employeeId, long signatureId, Timestamp at) throws SQLException {
        try (PreparedStatement check = conn.prepareStatement(
                "SELECT 1 FROM quality_leader_sign WHERE occurrence_id = ? AND line_id = ? AND shift_code = ? "
                + "AND role_code = ?")) {
            check.setLong(1, occurrenceId);
            check.setLong(2, lineId);
            check.setString(3, shift);
            check.setString(4, role);
            try (ResultSet rs = check.executeQuery()) {
                if (rs.next()) {
                    return 0;
                }
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO quality_leader_sign (occurrence_id, line_id, shift_code, role_code, employee_id, "
                + "signature_id, signed_at) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            ps.setLong(1, occurrenceId);
            ps.setLong(2, lineId);
            ps.setString(3, shift);
            ps.setString(4, role);
            ps.setLong(5, employeeId);
            ps.setLong(6, signatureId);
            ps.setTimestamp(7, at);
            return ps.executeUpdate();
        }
    }

    /** True when this person signed at least one slot of the occurrence. */
    public boolean leaderSigned(Connection conn, long occurrenceId, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT 1 FROM quality_leader_sign WHERE occurrence_id = ? AND employee_id = ?")) {
            ps.setLong(1, occurrenceId);
            ps.setLong(2, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    // ------------------------------------------------------------------ team members' signatures

    /** The team members who signed the defect's occurrences, by occurrence, in signing order. */
    public Map<Long, List<QualityDefect.WorkerSign>> workerSigns(Connection conn, long defectId) throws SQLException {
        Map<Long, List<QualityDefect.WorkerSign>> out = new HashMap<Long, List<QualityDefect.WorkerSign>>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT w.occurrence_id, w.sign_id, w.employee_id, e.associate_id, " + NameColumns.lastFirst("e")
                + ", l.name, w.shift_code, w.line_id, w.work_date, " + NameColumns.lastFirst("r") + ", w.signed_at "
                + "FROM quality_worker_sign w JOIN quality_occurrence o ON o.occurrence_id = w.occurrence_id "
                + "JOIN employee e ON e.employee_id = w.employee_id JOIN line l ON l.line_id = w.line_id "
                + "JOIN employee r ON r.employee_id = w.requested_by WHERE o.defect_id = ? ORDER BY w.sign_id")) {
            ps.setLong(1, defectId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    List<QualityDefect.WorkerSign> list = out.get(rs.getLong(1));
                    if (list == null) {
                        list = new ArrayList<QualityDefect.WorkerSign>();
                        out.put(rs.getLong(1), list);
                    }
                    list.add(new QualityDefect.WorkerSign(rs.getLong(2), rs.getLong(3), rs.getString(4),
                            rs.getString(5), rs.getLong(8), rs.getString(6), rs.getString(7),
                            rs.getDate(9).toLocalDate(), rs.getString(10), WarningDao.stamp(rs.getTimestamp(11))));
                }
            }
        }
        return out;
    }

    /** Employee ids who signed this occurrence. */
    public java.util.Set<Long> signedIds(Connection conn, long occurrenceId) throws SQLException {
        java.util.Set<Long> out = new java.util.HashSet<Long>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT employee_id FROM quality_worker_sign WHERE occurrence_id = ?")) {
            ps.setLong(1, occurrenceId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1));
                }
            }
        }
        return out;
    }

    /** Stores a team member's signature; 0 when they signed this occurrence already. */
    public int insertWorkerSign(Connection conn, long occurrenceId, long employeeId, long lineId, LocalDate workDate,
                                String shift, byte[] png, long requestedBy, Timestamp at) throws SQLException {
        if (signedIds(conn, occurrenceId).contains(employeeId)) {
            return 0;
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO quality_worker_sign (occurrence_id, employee_id, line_id, work_date, shift_code, "
                + "signature_png, requested_by, signed_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
            ps.setLong(1, occurrenceId);
            ps.setLong(2, employeeId);
            ps.setLong(3, lineId);
            ps.setDate(4, Date.valueOf(workDate));
            ps.setString(5, shift);
            ps.setBytes(6, png);
            ps.setLong(7, requestedBy);
            ps.setTimestamp(8, at);
            return ps.executeUpdate();
        }
    }

    /** {defect id, png} of a team member's signature, or null. */
    public Object[] workerSignature(Connection conn, long signId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT o.defect_id, w.signature_png FROM quality_worker_sign w "
                + "JOIN quality_occurrence o ON o.occurrence_id = w.occurrence_id WHERE w.sign_id = ?")) {
            ps.setLong(1, signId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Object[] {rs.getLong(1), rs.getBytes(2)} : null;
            }
        }
    }

    // ------------------------------------------------------------------ who works on the lines

    /**
     * People working on sections of these lines on rosters from date "from" to "to" (one shift, or every
     * shift when null): marked PRESENT in the plant and allocated to the line (on a roster not confirmed
     * yet, present counts; "Missing" = working on another line, left out). Rosters marked "won't start
     * now" are skipped. With minute >= 0, only slots running at that minute of the shift. ACTIVE people only.
     * One row per person + roster (their first section there by name).
     */
    public List<QualityDefect.Person> working(Connection conn, Collection<Long> lineIds, LocalDate from, LocalDate to,
                                              String shift, int minute) throws SQLException {
        return working(conn, lineIds, from, to, shift, minute, null);
    }

    /** As above; with sectionId, only people placed on that section (critical defects tied to a section). */
    public List<QualityDefect.Person> working(Connection conn, Collection<Long> lineIds, LocalDate from, LocalDate to,
                                              String shift, int minute, Long sectionId) throws SQLException {
        List<QualityDefect.Person> out = new ArrayList<QualityDefect.Person>();
        if (lineIds.isEmpty()) {
            return out;
        }
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < lineIds.size(); i++) {
            in.append(i == 0 ? "?" : ", ?");
        }
        String sql = "SELECT ra.employee_id, e.associate_id, " + NameColumns.lastFirst("e") + ", s.line_id, l.name, "
                + "rd.line_id, s.name, rd.work_date, rd.shift_code "
                + "FROM roster_assignment ra JOIN roster_day rd ON rd.roster_id = ra.roster_id "
                + "JOIN section s ON s.section_id = ra.section_id JOIN line l ON l.line_id = s.line_id "
                + "JOIN employee e ON e.employee_id = ra.employee_id "
                + "JOIN attendance_mark am ON am.employee_id = ra.employee_id AND am.work_date = rd.work_date "
                + "AND am.shift_code = rd.shift_code "
                + "WHERE rd.work_date >= ? AND rd.work_date <= ? AND rd.status <> 'NOT_RUN' "
                + (shift == null ? "" : "AND rd.shift_code = ? ")
                + "AND e.status = 'ACTIVE' AND am.attendance = 'PRESENT' "
                + "AND (ra.attendance = 'PRESENT' OR (rd.status = 'DRAFT' "
                + "AND NOT (ra.attendance = 'ABSENT' AND ra.attendance_src = 'MANUAL'))) "
                + (minute >= 0 ? "AND ra.slot_start <= ? AND ra.slot_end > ? " : "")
                + "AND s.line_id IN (" + in + ") "
                + (sectionId == null ? "" : "AND ra.section_id = ? ")
                + "ORDER BY rd.work_date, rd.shift_code, rd.line_id, " + NameColumns.lastFirst("e") + ", s.name";
        java.util.Set<String> seen = new java.util.HashSet<String>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int i = 1;
            ps.setDate(i++, Date.valueOf(from));
            ps.setDate(i++, Date.valueOf(to));
            if (shift != null) {
                ps.setString(i++, shift);
            }
            if (minute >= 0) {
                ps.setInt(i++, minute);
                ps.setInt(i++, minute);
            }
            for (Long id : lineIds) {
                ps.setLong(i++, id);
            }
            if (sectionId != null) {
                ps.setLong(i++, sectionId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    QualityDefect.Person p = new QualityDefect.Person(rs.getLong(1), rs.getString(2), rs.getString(3),
                            rs.getLong(4), rs.getString(5), rs.getLong(6), rs.getString(7),
                            rs.getDate(8).toLocalDate(), rs.getString(9));
                    if (seen.add(p.getEmployeeId() + "|" + p.getRosterLineId() + "|" + p.getWorkDate() + "|"
                            + p.getShiftCode())) {
                        out.add(p);
                    }
                }
            }
        }
        return out;
    }

    /** Every occurrence as {occurrence id, defect id}, newest first. */
    public List<long[]> allOccurrences(Connection conn) throws SQLException {
        List<long[]> out = new ArrayList<long[]>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT occurrence_id, defect_id FROM quality_occurrence ORDER BY occurrence_id DESC")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new long[] {rs.getLong(1), rs.getLong(2)});
                }
            }
        }
        return out;
    }
}
