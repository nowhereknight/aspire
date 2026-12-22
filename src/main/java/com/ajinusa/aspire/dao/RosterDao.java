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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.ajinusa.aspire.model.RosterDay;
import com.ajinusa.aspire.model.RosterEntry;

/**
 * SQL for the daily roster: roster_day (one per main line + work date + shift),
 * roster_assignment (time slots of people on sections; REGULAR crew or lunch COVER)
 * and roster_break_run (break windows during which a line keeps running).
 * The "no overlapping slots" rule is checked by RosterService.
 */
public class RosterDao {

    /** Columns of a roster day; names in the screen's language (see NameColumns). */
    private static String daySelect() {
        // created_by is blank when ASPIRE started the roster itself at the shift start.
        return "SELECT r.roster_id, r.work_date, r.shift_code, r.line_id, r.status, "
            + "CASE WHEN c.employee_id IS NULL THEN NULL ELSE " + NameColumns.firstLast("c") + " END, r.created_at, "
            + "CASE WHEN f.employee_id IS NULL THEN NULL ELSE " + NameColumns.firstLast("f") + " END, r.confirmed_at "
            + "FROM roster_day r LEFT JOIN employee c ON c.employee_id = r.created_by "
            + "LEFT JOIN employee f ON f.employee_id = r.confirmed_by ";
    }

    // ------------------------------------------------------------ roster_day

    public RosterDay find(Connection conn, long rosterId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(daySelect() + "WHERE r.roster_id = ?")) {
            ps.setLong(1, rosterId);
            return one(ps);
        }
    }

    public RosterDay find(Connection conn, LocalDate date, String shift, long lineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                daySelect() + "WHERE r.work_date = ? AND r.shift_code = ? AND r.line_id = ?")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            ps.setLong(3, lineId);
            return one(ps);
        }
    }

    /** The line's most recent CONFIRMED roster for this shift before the date, or null. */
    public RosterDay lastConfirmedBefore(Connection conn, long lineId, String shift, LocalDate date)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(daySelect()
                + "WHERE r.line_id = ? AND r.shift_code = ? AND r.work_date < ? AND r.status = 'CONFIRMED' "
                + "ORDER BY r.work_date DESC LIMIT 1")) {
            ps.setLong(1, lineId);
            ps.setString(2, shift);
            ps.setDate(3, Date.valueOf(date));
            return one(ps);
        }
    }

    /**
     * The line's most recent roster for this shift before the date on which people worked
     * (owner, 2026-12-05: a new roster reuses the workers of last time): not "won’t start now",
     * with at least one regular slot that is not overtime. Null = none (the roster starts empty).
     */
    public RosterDay lastWithCrewBefore(Connection conn, long lineId, String shift, LocalDate date)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(daySelect()
                + "WHERE r.line_id = ? AND r.shift_code = ? AND r.work_date < ? AND r.status <> 'NOT_RUN' "
                + "AND EXISTS (SELECT 1 FROM roster_assignment a WHERE a.roster_id = r.roster_id "
                + "AND a.kind = 'REGULAR' AND a.source <> 'OVERTIME') "
                + "ORDER BY r.work_date DESC LIMIT 1")) {
            ps.setLong(1, lineId);
            ps.setString(2, shift);
            ps.setDate(3, Date.valueOf(date));
            return one(ps);
        }
    }

    /** Started rosters (DRAFT) with a work date from this day on: checked for "done" every minute. */
    public List<RosterDay> draftsFrom(Connection conn, LocalDate from) throws SQLException {
        List<RosterDay> out = new ArrayList<RosterDay>();
        try (PreparedStatement ps = conn.prepareStatement(
                daySelect() + "WHERE r.work_date >= ? AND r.status = 'DRAFT' ORDER BY r.roster_id")) {
            ps.setDate(1, Date.valueOf(from));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(toDay(rs));
                }
            }
        }
        return out;
    }

    /** All rosters of one work date + shift, by line_id. */
    public Map<Long, RosterDay> forDay(Connection conn, LocalDate date, String shift) throws SQLException {
        Map<Long, RosterDay> out = new HashMap<Long, RosterDay>();
        try (PreparedStatement ps = conn.prepareStatement(
                daySelect() + "WHERE r.work_date = ? AND r.shift_code = ?")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    RosterDay d = toDay(rs);
                    out.put(d.getLineId(), d);
                }
            }
        }
        return out;
    }

    /** Number of different people (regular crew) on each roster of one date + shift, by roster_id. */
    public Map<Long, Integer> headcounts(Connection conn, LocalDate date, String shift) throws SQLException {
        Map<Long, Integer> out = new HashMap<Long, Integer>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT roster_id, COUNT(DISTINCT employee_id) FROM roster_assignment "
                + "WHERE work_date = ? AND shift_code = ? AND kind = 'REGULAR' GROUP BY roster_id")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.put(rs.getLong(1), rs.getInt(2));
                }
            }
        }
        return out;
    }

    /** @param createdBy the TL/SV/ADMIN who started it, or null = ASPIRE at the shift start */
    public long insertDay(Connection conn, LocalDate date, String shift, long lineId, Long createdBy,
                          Timestamp createdAt) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO roster_day (work_date, shift_code, line_id, status, created_by, created_at) "
                + "VALUES (?, ?, ?, 'DRAFT', ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            ps.setLong(3, lineId);
            if (createdBy == null) {
                ps.setNull(4, java.sql.Types.NUMERIC);
            } else {
                ps.setLong(4, createdBy);
            }
            ps.setTimestamp(5, createdAt);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    /**
     * DRAFT -> CONFIRMED. Returns rows changed (0 = already confirmed). Since 2026-12-05
     * (owner) nobody confirms: ASPIRE records it here, by = null, the first time the roster is
     * done (every place filled, everyone marked); confirmed_at = when it was done.
     */
    public int confirm(Connection conn, long rosterId, Long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_day SET status = 'CONFIRMED', confirmed_by = ?, confirmed_at = ? "
                + "WHERE roster_id = ? AND status = 'DRAFT'")) {
            if (by == null) {
                ps.setNull(1, java.sql.Types.NUMERIC);
            } else {
                ps.setLong(1, by);
            }
            ps.setTimestamp(2, at);
            ps.setLong(3, rosterId);
            return ps.executeUpdate();
        }
    }

    /**
     * Phase 7 (owner, 2026-12-03): DRAFT -> NOT_RUN ("the line does not run") or NOT_RUN -> DRAFT
     * ("it runs after all"). Guarded by the current status; returns rows changed.
     */
    public int setStatus(Connection conn, long rosterId, String from, String to) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_day SET status = ? WHERE roster_id = ? AND status = ?")) {
            ps.setString(1, to);
            ps.setLong(2, rosterId);
            ps.setString(3, from);
            return ps.executeUpdate();
        }
    }

    /** The DRAFT rosters of this main line (any date and shift) that have someone on them, by date. */
    public List<RosterDay> draftsWithPeople(Connection conn, long lineId) throws SQLException {
        List<RosterDay> out = new ArrayList<RosterDay>();
        try (PreparedStatement ps = conn.prepareStatement(daySelect()
                + "WHERE r.line_id = ? AND r.status = 'DRAFT' "
                + "AND EXISTS (SELECT 1 FROM roster_assignment a WHERE a.roster_id = r.roster_id) "
                + "ORDER BY r.work_date, r.shift_code")) {
            ps.setLong(1, lineId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(toDay(rs));
                }
            }
        }
        return out;
    }

    /** The rosters of this main line (any date, shift and status) that have someone on them, by date. */
    public List<RosterDay> rostersWithPeople(Connection conn, long lineId) throws SQLException {
        List<RosterDay> out = new ArrayList<RosterDay>();
        try (PreparedStatement ps = conn.prepareStatement(daySelect()
                + "WHERE r.line_id = ? AND EXISTS (SELECT 1 FROM roster_assignment a WHERE a.roster_id = r.roster_id) "
                + "ORDER BY r.work_date, r.shift_code")) {
            ps.setLong(1, lineId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(toDay(rs));
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------ roster_crew_plan (shared crews)

    /** Every planned place on a roster (all lines), by name. */
    public List<com.ajinusa.aspire.model.CrewPlan> plans(Connection conn, long rosterId) throws SQLException {
        List<com.ajinusa.aspire.model.CrewPlan> out = new ArrayList<com.ajinusa.aspire.model.CrewPlan>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT p.plan_id, p.line_id, p.employee_id, e.associate_id, " + NameColumns.lastFirst("e")
                + ", p.section_id FROM roster_crew_plan p JOIN employee e ON e.employee_id = p.employee_id "
                + "WHERE p.roster_id = ? ORDER BY " + NameColumns.lastFirst("e"))) {
            ps.setLong(1, rosterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new com.ajinusa.aspire.model.CrewPlan(rs.getLong(1), rs.getLong(2), rs.getLong(3),
                            rs.getString(4), rs.getString(5), rs.getLong(6)));
                }
            }
        }
        return out;
    }

    /** One person's place on one line of the roster (replaces an earlier one). */
    public void setPlan(Connection conn, long rosterId, long lineId, long employeeId, long sectionId, Long by,
                        Timestamp at) throws SQLException {
        deletePlan(conn, rosterId, lineId, employeeId);
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO roster_crew_plan (roster_id, line_id, employee_id, section_id, created_by, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setLong(1, rosterId);
            ps.setLong(2, lineId);
            ps.setLong(3, employeeId);
            ps.setLong(4, sectionId);
            if (by == null) {
                ps.setNull(5, java.sql.Types.NUMERIC);
            } else {
                ps.setLong(5, by);
            }
            ps.setTimestamp(6, at);
            ps.executeUpdate();
        }
    }

    /** Takes one person's place on one line off the roster's plan. Returns rows removed. */
    public int deletePlan(Connection conn, long rosterId, long lineId, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM roster_crew_plan WHERE roster_id = ? AND line_id = ? AND employee_id = ?")) {
            ps.setLong(1, rosterId);
            ps.setLong(2, lineId);
            ps.setLong(3, employeeId);
            return ps.executeUpdate();
        }
    }

    /** Takes a person's places on every line of the roster off (they left the roster). */
    public void deletePlans(Connection conn, long rosterId, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM roster_crew_plan WHERE roster_id = ? AND employee_id = ?")) {
            ps.setLong(1, rosterId);
            ps.setLong(2, employeeId);
            ps.executeUpdate();
        }
    }

    /** How many slots a roster has. */
    public int entryCount(Connection conn, long rosterId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?")) {
            ps.setLong(1, rosterId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /**
     * Shared crews: moves every slot of one roster onto another roster of the same date +
     * shift (people keep their sections, times and attendance). Returns slots moved.
     */
    public int moveEntries(Connection conn, long fromRosterId, long toRosterId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_assignment SET roster_id = ? WHERE roster_id = ?")) {
            ps.setLong(1, toRosterId);
            ps.setLong(2, fromRosterId);
            return ps.executeUpdate();
        }
    }

    /** Takes everyone off a roster (slots and "runs during the break" marks). Returns slots removed. */
    public int deleteAllEntries(Connection conn, long rosterId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM roster_crew_plan WHERE roster_id = ?")) {
            ps.setLong(1, rosterId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM roster_break_run WHERE roster_id = ?")) {
            ps.setLong(1, rosterId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM roster_assignment WHERE roster_id = ?")) {
            ps.setLong(1, rosterId);
            return ps.executeUpdate();
        }
    }

    /** Locks the roster row until the transaction ends (edits to one roster wait for each other). */
    public void lock(Connection conn, long rosterId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT roster_id FROM roster_day WHERE roster_id = ? FOR UPDATE")) {
            ps.setLong(1, rosterId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
            }
        }
    }

    /** Locks the employee row (two people placing the same person at once wait for each other). */
    public void lockEmployee(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT employee_id FROM hr_common.employee WHERE employee_id = ? FOR UPDATE")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
            }
        }
    }

    private RosterDay one(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? toDay(rs) : null;
        }
    }

    private static RosterDay toDay(ResultSet rs) throws SQLException {
        return new RosterDay(rs.getLong(1), rs.getDate(2).toLocalDate(), rs.getString(3), rs.getLong(4),
                rs.getString(5), rs.getString(6), rs.getTimestamp(7), rs.getString(8), rs.getTimestamp(9));
    }

    // ------------------------------------------------------------ breaks a line runs through

    /** IDs of the break windows during which this roster's line keeps running. */
    public Set<Long> runningBreaks(Connection conn, long rosterId) throws SQLException {
        Set<Long> out = new HashSet<Long>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT break_id FROM roster_break_run WHERE roster_id = ?")) {
            ps.setLong(1, rosterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1));
                }
            }
        }
        return out;
    }

    public void setRunning(Connection conn, long rosterId, long breakId, boolean running) throws SQLException {
        try (PreparedStatement del = conn.prepareStatement(
                "DELETE FROM roster_break_run WHERE roster_id = ? AND break_id = ?")) {
            del.setLong(1, rosterId);
            del.setLong(2, breakId);
            del.executeUpdate();
        }
        if (running) {
            try (PreparedStatement ins = conn.prepareStatement(
                    "INSERT INTO roster_break_run (roster_id, break_id) VALUES (?, ?)")) {
                ins.setLong(1, rosterId);
                ins.setLong(2, breakId);
                ins.executeUpdate();
            }
        }
    }

    // ------------------------------------------------------------ roster_assignment

    /** Columns of a roster slot; names in the screen's language (see NameColumns). */
    private static String entrySelect() {
        return "SELECT a.assignment_id, a.roster_id, a.employee_id, e.associate_id, " + NameColumns.last("e") + ", "
            + NameColumns.first("e") + ", "
            + "a.section_id, a.slot_start, a.slot_end, a.kind, a.attendance, a.attendance_src, a.source, "
            + "m.attendance, m.source, rd.status "
            + "FROM roster_assignment a JOIN employee e ON e.employee_id = a.employee_id "
            // The person's ONE attendance mark for the day (owner, 2026-12-10) and the roster's status.
            + "JOIN roster_day rd ON rd.roster_id = a.roster_id "
            + "LEFT JOIN attendance_mark m ON m.employee_id = a.employee_id AND m.work_date = a.work_date "
            + "AND m.shift_code = a.shift_code ";
    }

    /** Every slot on a roster, by name then start time. */
    public List<RosterEntry> entries(Connection conn, long rosterId) throws SQLException {
        return entries(conn, entrySelect() + "WHERE a.roster_id = ? "
                + "ORDER BY " + NameColumns.last("e") + ", " + NameColumns.first("e") + ", a.slot_start, "
                + "a.assignment_id", rosterId, null, null);
    }

    public RosterEntry entry(Connection conn, long assignmentId) throws SQLException {
        List<RosterEntry> one = entries(conn, entrySelect() + "WHERE a.assignment_id = ?", assignmentId, null, null);
        return one.isEmpty() ? null : one.get(0);
    }

    /** Every slot of one person on any roster of this work date + shift. */
    public List<RosterEntry> slotsOf(Connection conn, LocalDate date, String shift, long employeeId)
            throws SQLException {
        return entries(conn, entrySelect() + "WHERE a.employee_id = ? AND a.work_date = ? AND a.shift_code = ? "
                + "ORDER BY a.slot_start", employeeId, date, shift);
    }

    /** Every slot of every roster of this work date + shift (for "who covers where"). */
    public List<RosterEntry> slotsOfDay(Connection conn, LocalDate date, String shift) throws SQLException {
        return entries(conn, entrySelect() + "WHERE a.work_date = ? AND a.shift_code = ? ORDER BY a.slot_start",
                null, date, shift);
    }

    private List<RosterEntry> entries(Connection conn, String sql, Long id, LocalDate date, String shift)
            throws SQLException {
        List<RosterEntry> out = new ArrayList<RosterEntry>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int i = 1;
            if (id != null) {
                ps.setLong(i++, id);
            }
            if (date != null) {
                ps.setDate(i++, Date.valueOf(date));
                ps.setString(i, shift);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    RosterEntry e = new RosterEntry(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4),
                            rs.getString(5), rs.getString(6), rs.getLong(7), rs.getInt(8), rs.getInt(9),
                            rs.getString(10), rs.getString(11), rs.getString(12), rs.getString(13));
                    e.applyPlant(rs.getString(14), rs.getString(15), "CONFIRMED".equals(rs.getString(16)));
                    out.add(e);
                }
            }
        }
        return out;
    }

    /** People with a REGULAR slot on any roster of this work date + shift. */
    public Set<Long> assignedEmployees(Connection conn, LocalDate date, String shift) throws SQLException {
        Set<Long> out = new HashSet<Long>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT employee_id FROM roster_assignment "
                + "WHERE work_date = ? AND shift_code = ? AND kind = 'REGULAR'")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1));
                }
            }
        }
        return out;
    }

    /** @param by who placed them, or null = ASPIRE (copied at the shift start) */
    public long insertEntry(Connection conn, RosterDay day, long employeeId, long sectionId, int slotStart,
                            int slotEnd, String kind, String attendance, String source, Long by, Timestamp at)
            throws SQLException {
        // The slot only says whether the person is allocated to this line (PRESENT); their
        // attendance is the day's ONE mark in attendance_mark (owner, 2026-12-10), read with
        // the slot. A new slot is not allocated unless the caller says so.
        String attendanceSrc = "PRESENT".equals(attendance) ? "MANUAL" : "NONE";
        if (!"PRESENT".equals(attendance)) {
            attendance = "ABSENT";
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO roster_assignment (roster_id, work_date, shift_code, employee_id, section_id, "
                + "slot_start, slot_end, kind, attendance, attendance_src, source, updated_by, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, day.getRosterId());
            ps.setDate(2, Date.valueOf(day.getWorkDate()));
            ps.setString(3, day.getShiftCode());
            ps.setLong(4, employeeId);
            ps.setLong(5, sectionId);
            ps.setInt(6, slotStart);
            ps.setInt(7, slotEnd);
            ps.setString(8, kind);
            ps.setString(9, attendance);
            ps.setString(10, attendanceSrc);
            ps.setString(11, source);
            if (by == null) {
                ps.setNull(12, java.sql.Types.NUMERIC);
            } else {
                ps.setLong(12, by);
            }
            ps.setTimestamp(13, at);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    /** Changes a slot's section and times. */
    /** @param by who changed it, or null = ASPIRE (e.g. the clock-in report) */
    public void updateSlot(Connection conn, long assignmentId, long sectionId, int slotStart, int slotEnd,
                           Long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_assignment SET section_id = ?, slot_start = ?, slot_end = ?, updated_by = ?, "
                + "updated_at = ? WHERE assignment_id = ?")) {
            ps.setLong(1, sectionId);
            ps.setInt(2, slotStart);
            ps.setInt(3, slotEnd);
            if (by == null) {
                ps.setNull(4, java.sql.Types.NUMERIC);
            } else {
                ps.setLong(4, by);
            }
            ps.setTimestamp(5, at);
            ps.setLong(6, assignmentId);
            ps.executeUpdate();
        }
    }

    /** Sets attendance on all of one person's REGULAR slots on one roster. */
    public void updateAttendance(Connection conn, long rosterId, long employeeId, String attendance,
                                 String attendanceSrc, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_assignment SET attendance = ?, attendance_src = ?, updated_by = ?, updated_at = ? "
                + "WHERE roster_id = ? AND employee_id = ? AND kind = 'REGULAR'")) {
            ps.setString(1, attendance);
            ps.setString(2, attendanceSrc);
            ps.setLong(3, by);
            ps.setTimestamp(4, at);
            ps.setLong(5, rosterId);
            ps.setLong(6, employeeId);
            ps.executeUpdate();
        }
    }

    /** Sets attendance on ONE slot (owner, 2026-12-04: "present on another line from a time"). */
    public void updateEntryAttendance(Connection conn, long assignmentId, String attendance, String attendanceSrc,
                                      Long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_assignment SET attendance = ?, attendance_src = ?, updated_by = ?, updated_at = ? "
                + "WHERE assignment_id = ?")) {
            ps.setString(1, attendance);
            ps.setString(2, attendanceSrc);
            if (by == null) {
                ps.setNull(3, java.sql.Types.NUMERIC);
            } else {
                ps.setLong(3, by);
            }
            ps.setTimestamp(4, at);
            ps.setLong(5, assignmentId);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------ roster_stop (line stopped)

    /** The stretches a roster's line was stopped ({stopId, from, to}; to = -1 while still stopped), by start. */
    public List<int[]> stops(Connection conn, long rosterId) throws SQLException {
        List<int[]> out = new ArrayList<int[]>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT stop_id, from_min, to_min FROM roster_stop WHERE roster_id = ? ORDER BY from_min")) {
            ps.setLong(1, rosterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int to = rs.getInt(3);
                    boolean open = rs.wasNull(); // read right after column 3 (wasNull = last column read)
                    out.add(new int[] {rs.getInt(1), rs.getInt(2), open ? -1 : to});
                }
            }
        }
        return out;
    }

    public void insertStop(Connection conn, long rosterId, int fromMin, Long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO roster_stop (roster_id, from_min, created_by, created_at) VALUES (?, ?, ?, ?)")) {
            ps.setLong(1, rosterId);
            ps.setInt(2, fromMin);
            if (by == null) {
                ps.setNull(3, java.sql.Types.NUMERIC);
            } else {
                ps.setLong(3, by);
            }
            ps.setTimestamp(4, at);
            ps.executeUpdate();
        }
    }

    /** Ends an open stop at a time (the line restarts). */
    public void endStop(Connection conn, long stopId, int toMin) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE roster_stop SET to_min = ? WHERE stop_id = ?")) {
            ps.setInt(1, toMin);
            ps.setLong(2, stopId);
            ps.executeUpdate();
        }
    }

    /** Removes a stop (restarted at the very minute it stopped). */
    public void deleteStop(Connection conn, long stopId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM roster_stop WHERE stop_id = ?")) {
            ps.setLong(1, stopId);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------ roster_line_off (a group line not running)

    /** Main lines of a roster group that do not run on this roster (owner, 2026-12-21). */
    public Set<Long> linesOff(Connection conn, long rosterId) throws SQLException {
        Set<Long> out = new java.util.LinkedHashSet<Long>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT line_id FROM roster_line_off WHERE roster_id = ?")) {
            ps.setLong(1, rosterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1));
                }
            }
        }
        return out;
    }

    public void insertLineOff(Connection conn, long rosterId, long lineId, Long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO roster_line_off (roster_id, line_id, created_by, created_at) VALUES (?, ?, ?, ?)")) {
            ps.setLong(1, rosterId);
            ps.setLong(2, lineId);
            if (by == null) {
                ps.setNull(3, java.sql.Types.BIGINT);
            } else {
                ps.setLong(3, by);
            }
            ps.setTimestamp(4, at);
            ps.executeUpdate();
        }
    }

    /** The line runs again on this roster. Returns rows removed. */
    public int deleteLineOff(Connection conn, long rosterId, long lineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM roster_line_off WHERE roster_id = ? AND line_id = ?")) {
            ps.setLong(1, rosterId);
            ps.setLong(2, lineId);
            return ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------ splitting a shared roster

    /** Moves the slots on some sections from one roster to another of the same date + shift. */
    public int moveEntriesOfSections(Connection conn, long fromRosterId, long toRosterId, Collection<Long> sectionIds)
            throws SQLException {
        int n = 0;
        for (Long sectionId : sectionIds) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE roster_assignment SET roster_id = ? WHERE roster_id = ? AND section_id = ?")) {
                ps.setLong(1, toRosterId);
                ps.setLong(2, fromRosterId);
                ps.setLong(3, sectionId);
                n += ps.executeUpdate();
            }
        }
        return n;
    }

    /** Takes every planned place (shared-crew tabs) off a roster. */
    public void deleteAllPlans(Connection conn, long rosterId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM roster_crew_plan WHERE roster_id = ?")) {
            ps.setLong(1, rosterId);
            ps.executeUpdate();
        }
    }

    /**
     * On confirmation: anyone still not marked (rows from before 2026-11-30) is recorded
     * as ABSENT: only people the TL marks PRESENT count as there. Returns rows changed.
     */
    public int unknownToAbsent(Connection conn, long rosterId, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE roster_assignment SET attendance = 'ABSENT', attendance_src = 'NONE', updated_by = ?, "
                + "updated_at = ? WHERE roster_id = ? AND attendance = 'UNKNOWN'")) {
            ps.setLong(1, by);
            ps.setTimestamp(2, at);
            ps.setLong(3, rosterId);
            return ps.executeUpdate();
        }
    }

    public void deleteEntry(Connection conn, long assignmentId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM roster_assignment WHERE assignment_id = ?")) {
            ps.setLong(1, assignmentId);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------ certifications and experience

    /** One ACTIVE certification. */
    public static final class ActiveCert {
        public final long employeeId;
        public final long sectionId;
        public final String levelCode;
        public final boolean qualified;
        public final LocalDate expiresOn;

        ActiveCert(long employeeId, long sectionId, String levelCode, boolean qualified, LocalDate expiresOn) {
            this.employeeId = employeeId;
            this.sectionId = sectionId;
            this.levelCode = levelCode;
            this.qualified = qualified;
            this.expiresOn = expiresOn;
        }
    }

    /** The ACTIVE certifications on these sections (anyone). */
    public List<ActiveCert> activeCerts(Connection conn, Collection<Long> sectionIds) throws SQLException {
        List<ActiveCert> out = new ArrayList<ActiveCert>();
        if (sectionIds.isEmpty()) {
            return out;
        }
        String sql = "SELECT c.employee_id, c.section_id, c.level_code, k.qualified_yn, c.expires_on "
                + "FROM certification c JOIN skill_level k ON k.level_code = c.level_code "
                + "WHERE c.status = 'ACTIVE' AND c.section_id IN (" + marks(sectionIds.size()) + ")";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, 1, sectionIds);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Date exp = rs.getDate(5);
                    out.add(new ActiveCert(rs.getLong(1), rs.getLong(2), rs.getString(3).trim(),
                            "Y".equals(rs.getString(4)), exp == null ? null : exp.toLocalDate()));
                }
            }
        }
        return out;
    }

    /**
     * Who may work on these sections when they are critical (owner, 2026-12-03): ACTIVE
     * employees with an ACTIVE U/O certification there, not expired on the date.
     * sectionId -> employee ids.
     */
    public Map<Long, Set<Long>> qualifiedPool(Connection conn, Collection<Long> sectionIds, LocalDate onDate)
            throws SQLException {
        Map<Long, Set<Long>> out = new HashMap<Long, Set<Long>>();
        if (sectionIds.isEmpty()) {
            return out;
        }
        String sql = "SELECT c.section_id, c.employee_id FROM certification c "
                + "JOIN skill_level k ON k.level_code = c.level_code "
                + "JOIN employee e ON e.employee_id = c.employee_id "
                + "WHERE c.status = 'ACTIVE' AND k.qualified_yn = 'Y' AND e.status = 'ACTIVE' "
                + "AND (c.expires_on IS NULL OR c.expires_on >= ?) "
                + "AND c.section_id IN (" + marks(sectionIds.size()) + ")";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(onDate));
            bind(ps, 2, sectionIds);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.computeIfAbsent(rs.getLong(1), k -> new HashSet<Long>()).add(rs.getLong(2));
                }
            }
        }
        // Trainings (owner, 2026-12-05): a section whose stations need trainings keeps only people
        // holding every one of them, valid on the date.
        TrainingDao trainings = new TrainingDao();
        Map<Long, Set<Long>> need = trainings.requiredBySection(conn, sectionIds);
        if (!need.isEmpty()) {
            Set<Long> all = new HashSet<Long>();
            for (Set<Long> s : need.values()) {
                all.addAll(s);
            }
            Map<Long, Set<Long>> holders = trainings.holders(conn, all, onDate);
            for (Map.Entry<Long, Set<Long>> e : need.entrySet()) {
                Set<Long> pool = out.get(e.getKey());
                if (pool == null) {
                    continue;
                }
                for (Long t : e.getValue()) {
                    Set<Long> h = holders.get(t);
                    pool.retainAll(h == null ? java.util.Collections.<Long>emptySet() : h);
                }
            }
        }
        return out;
    }

    /** "employeeId:sectionId" of every assessment waiting for approval on these sections. */
    public java.util.Set<String> pendingAssessments(Connection conn, Collection<Long> sectionIds) throws SQLException {
        java.util.Set<String> out = new java.util.HashSet<String>();
        if (sectionIds.isEmpty()) {
            return out;
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT employee_id, section_id FROM certification "
                + "WHERE status = 'PENDING' AND section_id IN (" + marks(sectionIds.size()) + ")")) {
            bind(ps, 1, sectionIds);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1) + ":" + rs.getLong(2));
                }
            }
        }
        return out;
    }

    /** Days a person worked on a section (confirmed rosters, not absent), and the last one. */
    public static final class Experience {
        public final long employeeId;
        public final long sectionId;
        public final int days;
        public final LocalDate lastDay;

        Experience(long employeeId, long sectionId, int days, LocalDate lastDay) {
            this.employeeId = employeeId;
            this.sectionId = sectionId;
            this.days = days;
            this.lastDay = lastDay;
        }
    }

    /** Who worked on these sections since a date (confirmed rosters, not absent). */
    public List<Experience> experience(Connection conn, Collection<Long> sectionIds, LocalDate since)
            throws SQLException {
        List<Experience> out = new ArrayList<Experience>();
        if (sectionIds.isEmpty()) {
            return out;
        }
        String sql = "SELECT a.employee_id, a.section_id, COUNT(DISTINCT a.work_date), MAX(a.work_date) "
                + "FROM roster_assignment a JOIN roster_day d ON d.roster_id = a.roster_id "
                + "WHERE d.status = 'CONFIRMED' AND a.attendance <> 'ABSENT' AND a.work_date >= ? "
                + "AND a.section_id IN (" + marks(sectionIds.size()) + ") GROUP BY a.employee_id, a.section_id";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(since));
            bind(ps, 2, sectionIds);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new Experience(rs.getLong(1), rs.getLong(2), rs.getInt(3), rs.getDate(4).toLocalDate()));
                }
            }
        }
        return out;
    }

    /** "?, ?, ?" for an IN list (only question marks are added; the values are bound). */
    private static String marks(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(i == 0 ? "?" : ", ?");
        }
        return sb.toString();
    }

    private static void bind(PreparedStatement ps, int first, Collection<Long> ids) throws SQLException {
        int i = first;
        for (Long id : ids) {
            ps.setLong(i++, id);
        }
    }
}
