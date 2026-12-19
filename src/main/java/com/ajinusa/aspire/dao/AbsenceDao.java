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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ajinusa.aspire.model.PlannedAbsence;

/** Planned absences (owner, 2026-12-05; Phase 11): table planned_absence. */
public class AbsenceDao {

    private static final String SELECT = "SELECT a.absence_id, a.employee_id, e.associate_id, "
            + NameColumns.lastFirst("e") + ", a.kind, a.date_from, a.date_to, a.shift_code, a.from_min, a.to_min, "
            + "a.note, a.status, " + NameColumns.lastFirst("c") + ", a.reason_code FROM planned_absence a "
            + "JOIN employee e ON e.employee_id = a.employee_id "
            + "LEFT JOIN employee c ON c.employee_id = a.created_by ";

    public long insert(Connection conn, PlannedAbsence a, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO planned_absence (employee_id, kind, date_from, date_to, shift_code, from_min, to_min, "
                + "note, status, created_by, created_at, reason_code) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, a.getEmployeeId());
            ps.setString(2, a.getKind());
            ps.setDate(3, Date.valueOf(a.getDateFrom()));
            ps.setDate(4, Date.valueOf(a.getDateTo()));
            ps.setString(5, a.getShiftCode());
            setInt(ps, 6, a.getFromMin());
            setInt(ps, 7, a.getToMin());
            ps.setString(8, a.getNote());
            ps.setLong(9, by);
            ps.setTimestamp(10, at);
            ps.setString(11, a.getReasonCode());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    /** ACTIVE -> CANCELLED (guarded). Returns rows changed. */
    public int cancel(Connection conn, long absenceId, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE planned_absence SET status = 'CANCELLED', cancelled_by = ?, cancelled_at = ? "
                + "WHERE absence_id = ? AND status = 'ACTIVE'")) {
            ps.setLong(1, by);
            ps.setTimestamp(2, at);
            ps.setLong(3, absenceId);
            return ps.executeUpdate();
        }
    }

    public PlannedAbsence find(Connection conn, long absenceId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SELECT + "WHERE a.absence_id = ?")) {
            ps.setLong(1, absenceId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? read(rs) : null;
            }
        }
    }

    /** Absences touching from..to (ACTIVE only unless withCancelled), by start date then name. */
    public List<PlannedAbsence> between(Connection conn, LocalDate from, LocalDate to, boolean withCancelled)
            throws SQLException {
        List<PlannedAbsence> out = new ArrayList<PlannedAbsence>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT
                + "WHERE a.date_to >= ? AND a.date_from <= ?" + (withCancelled ? "" : " AND a.status = 'ACTIVE'")
                + " ORDER BY a.date_from, " + NameColumns.last("e") + ", " + NameColumns.first("e") + ", a.absence_id")) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(read(rs));
                }
            }
        }
        return out;
    }

    /**
     * The ACTIVE absences that apply to a work date + shift, by employee: whole days covering the
     * date (any shift), and late / early / out on that date + shift.
     */
    public Map<Long, List<PlannedAbsence>> forShift(Connection conn, LocalDate date, String shift) throws SQLException {
        Map<Long, List<PlannedAbsence>> out = new HashMap<Long, List<PlannedAbsence>>();
        try (PreparedStatement ps = conn.prepareStatement(SELECT
                + "WHERE a.status = 'ACTIVE' AND a.date_from <= ? AND a.date_to >= ? "
                + "AND (a.kind = 'DAYS' OR a.shift_code = ?) ORDER BY a.from_min")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setDate(2, Date.valueOf(date));
            ps.setString(3, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    PlannedAbsence a = read(rs);
                    out.computeIfAbsent(a.getEmployeeId(), k -> new ArrayList<PlannedAbsence>()).add(a);
                }
            }
        }
        return out;
    }

    private static PlannedAbsence read(ResultSet rs) throws SQLException {
        PlannedAbsence a = new PlannedAbsence();
        a.setAbsenceId(rs.getLong(1));
        a.setEmployeeId(rs.getLong(2));
        a.setAssociateId(rs.getString(3));
        a.setName(rs.getString(4));
        a.setKind(rs.getString(5));
        a.setDateFrom(rs.getDate(6).toLocalDate());
        a.setDateTo(rs.getDate(7).toLocalDate());
        a.setShiftCode(rs.getString(8));
        int f = rs.getInt(9);
        a.setFromMin(rs.wasNull() ? null : f);
        int t = rs.getInt(10);
        a.setToMin(rs.wasNull() ? null : t);
        a.setNote(rs.getString(11));
        a.setStatus(rs.getString(12));
        a.setCreatedByName(rs.getString(13));
        a.setReasonCode(rs.getString(14));
        return a;
    }

    private static void setInt(PreparedStatement ps, int i, Integer v) throws SQLException {
        if (v == null) {
            ps.setNull(i, Types.NUMERIC);
        } else {
            ps.setInt(i, v);
        }
    }
}
