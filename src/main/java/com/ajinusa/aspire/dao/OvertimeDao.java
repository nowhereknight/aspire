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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Overtime (Phase 8, owner 2026-12-03): sections that need people of the ending shift to
 * stay into the next shift (overtime_need) and swaps proposed when nobody certified can stay
 * (overtime_swap). Dates and shifts are always the NEXT (receiving) shift's. The people who
 * stay are ordinary roster slots (source OVERTIME), read through RosterDao.
 */
public class OvertimeDao {

    // ------------------------------------------------------------ needs

    /** Sections that need overtime on this (receiving) work date + shift. */
    public Set<Long> needs(Connection conn, LocalDate date, String shift) throws SQLException {
        Set<Long> out = new LinkedHashSet<Long>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT section_id FROM overtime_need "
                + "WHERE work_date = ? AND shift_code = ? ORDER BY need_id")) {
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

    public void addNeed(Connection conn, LocalDate date, String shift, long sectionId, long by, Timestamp at)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO overtime_need "
                + "(work_date, shift_code, section_id, created_by, created_at) VALUES (?, ?, ?, ?, ?)")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            ps.setLong(3, sectionId);
            ps.setLong(4, by);
            ps.setTimestamp(5, at);
            ps.executeUpdate();
        }
    }

    public int deleteNeed(Connection conn, LocalDate date, String shift, long sectionId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM overtime_need "
                + "WHERE work_date = ? AND shift_code = ? AND section_id = ?")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            ps.setLong(3, sectionId);
            return ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------ swaps

    /** One proposed (or decided) swap, with the names the screens show. */
    public static final class Swap {
        private final long swapId;
        private final LocalDate workDate;
        private final String shiftCode;
        private final long sectionId;
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final Long fromSectionId;
        private final Long stayerId;
        private final String stayerAssociateId;
        private final String stayerName;
        private final String status;
        private final String proposedByName;

        Swap(long swapId, LocalDate workDate, String shiftCode, long sectionId, long employeeId, String associateId,
             String name, Long fromSectionId, Long stayerId, String stayerAssociateId, String stayerName,
             String status, String proposedByName) {
            this.swapId = swapId;
            this.workDate = workDate;
            this.shiftCode = shiftCode;
            this.sectionId = sectionId;
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.fromSectionId = fromSectionId;
            this.stayerId = stayerId;
            this.stayerAssociateId = stayerAssociateId;
            this.stayerName = stayerName;
            this.status = status;
            this.proposedByName = proposedByName;
        }

        public long getSwapId() { return swapId; }
        public LocalDate getWorkDate() { return workDate; }
        public String getShiftCode() { return shiftCode; }
        /** The section that needs overtime: the next-shift person goes there until lunch. */
        public long getSectionId() { return sectionId; }
        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        /** Where the next-shift person would have started (null = not placed). */
        public Long getFromSectionId() { return fromSectionId; }
        /** The ending-shift person who stays on that section (null = none). */
        public Long getStayerId() { return stayerId; }
        public String getStayerAssociateId() { return stayerAssociateId; }
        public String getStayerName() { return stayerName; }
        public String getStatus() { return status; }
        public boolean isProposed() { return "PROPOSED".equals(status); }
        public boolean isConfirmed() { return "CONFIRMED".equals(status); }
        public String getProposedByName() { return proposedByName; }
    }

    private static String swapSelect() {
        return "SELECT w.swap_id, w.work_date, w.shift_code, w.section_id, w.employee_id, e.associate_id, "
                + NameColumns.lastFirst("e") + ", w.from_section_id, w.stayer_id, s.associate_id, "
                + "CASE WHEN s.employee_id IS NULL THEN NULL ELSE " + NameColumns.lastFirst("s") + " END, "
                + "w.status, " + NameColumns.lastFirst("p") + " "
                + "FROM overtime_swap w JOIN employee e ON e.employee_id = w.employee_id "
                + "LEFT JOIN employee s ON s.employee_id = w.stayer_id "
                + "JOIN employee p ON p.employee_id = w.proposed_by ";
    }

    /** Every swap of this (receiving) work date + shift, oldest first. */
    public List<Swap> swaps(Connection conn, LocalDate date, String shift) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(swapSelect()
                + "WHERE w.work_date = ? AND w.shift_code = ? ORDER BY w.swap_id")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            return swaps(ps);
        }
    }

    public Swap swap(Connection conn, long swapId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(swapSelect() + "WHERE w.swap_id = ?")) {
            ps.setLong(1, swapId);
            List<Swap> one = swaps(ps);
            return one.isEmpty() ? null : one.get(0);
        }
    }

    private static List<Swap> swaps(PreparedStatement ps) throws SQLException {
        List<Swap> out = new ArrayList<Swap>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long from = rs.getLong(8);
                Long fromId = rs.wasNull() ? null : from;
                long stayer = rs.getLong(9);
                Long stayerId = rs.wasNull() ? null : stayer;
                out.add(new Swap(rs.getLong(1), rs.getDate(2).toLocalDate(), rs.getString(3), rs.getLong(4),
                        rs.getLong(5), rs.getString(6), rs.getString(7), fromId, stayerId, rs.getString(10),
                        rs.getString(11), rs.getString(12), rs.getString(13)));
            }
        }
        return out;
    }

    public long insertSwap(Connection conn, LocalDate date, String shift, long sectionId, long employeeId,
                           Long fromSectionId, Long stayerId, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO overtime_swap (work_date, shift_code, "
                + "section_id, employee_id, from_section_id, stayer_id, status, proposed_by, proposed_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, 'PROPOSED', ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setDate(1, Date.valueOf(date));
            ps.setString(2, shift);
            ps.setLong(3, sectionId);
            ps.setLong(4, employeeId);
            if (fromSectionId == null) {
                ps.setNull(5, java.sql.Types.NUMERIC);
            } else {
                ps.setLong(5, fromSectionId);
            }
            if (stayerId == null) {
                ps.setNull(6, java.sql.Types.NUMERIC);
            } else {
                ps.setLong(6, stayerId);
            }
            ps.setLong(7, by);
            ps.setTimestamp(8, at);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    /** PROPOSED -> CONFIRMED or REFUSED; 0 = someone decided it already. */
    public int decide(Connection conn, long swapId, String status, long by, Timestamp at) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE overtime_swap SET status = ?, decided_by = ?, "
                + "decided_at = ? WHERE swap_id = ? AND status = 'PROPOSED'")) {
            ps.setString(1, status);
            ps.setLong(2, by);
            ps.setTimestamp(3, at);
            ps.setLong(4, swapId);
            return ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------ people

    /** An ACTIVE employee with a current qualification (U/O, not expired) on one section. */
    public static final class Qualified {
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final String levelCode;

        Qualified(long employeeId, String associateId, String name, String levelCode) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.levelCode = levelCode;
        }

        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        public String getLevelCode() { return levelCode; }
    }

    /**
     * ACTIVE people of one shift (employee.shift_code) currently qualified (U/O, not expired
     * on the date) on a section, by name.
     */
    public List<Qualified> qualifiedOfShift(Connection conn, long sectionId, String shift, LocalDate onDate)
            throws SQLException {
        List<Qualified> out = new ArrayList<Qualified>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT e.employee_id, e.associate_id, "
                + NameColumns.lastFirst("e") + ", c.level_code "
                + "FROM certification c JOIN skill_level k ON k.level_code = c.level_code "
                + "JOIN employee e ON e.employee_id = c.employee_id "
                + "WHERE c.status = 'ACTIVE' AND k.qualified_yn = 'Y' AND c.section_id = ? "
                + "AND (c.expires_on IS NULL OR c.expires_on >= ?) AND e.status = 'ACTIVE' AND e.shift_code = ? "
                + "ORDER BY " + NameColumns.last("e") + ", " + NameColumns.first("e"))) {
            ps.setLong(1, sectionId);
            ps.setDate(2, Date.valueOf(onDate));
            ps.setString(3, shift);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new Qualified(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4).trim()));
                }
            }
        }
        return out;
    }

    /** Level code (U / O) if the person is currently qualified on the section on that date, else null. */
    public String qualifiedLevel(Connection conn, long employeeId, long sectionId, LocalDate onDate)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT c.level_code FROM certification c "
                + "JOIN skill_level k ON k.level_code = c.level_code JOIN employee e ON e.employee_id = c.employee_id "
                + "WHERE c.employee_id = ? AND c.section_id = ? AND c.status = 'ACTIVE' AND k.qualified_yn = 'Y' "
                + "AND (c.expires_on IS NULL OR c.expires_on >= ?) AND e.status = 'ACTIVE'")) {
            ps.setLong(1, employeeId);
            ps.setLong(2, sectionId);
            ps.setDate(3, Date.valueOf(onDate));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1).trim() : null;
            }
        }
    }
}
