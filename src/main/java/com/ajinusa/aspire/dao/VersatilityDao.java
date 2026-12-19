package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** SQL for the worker versatility ranking (Phase 10, owner 2026-12-03). Read only. */
public class VersatilityDao {

    /** An ACTIVE operator. */
    public static final class Worker {
        public final long employeeId;
        public final String associateId;
        public final String name;
        /** The English spelling too, so a search finds either. */
        public final String nameEn;
        public final String shiftCode;

        Worker(long employeeId, String associateId, String name, String nameEn, String shiftCode) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.nameEn = nameEn;
            this.shiftCode = shiftCode;
        }
    }

    /** Every ACTIVE operator, by name. */
    public List<Worker> operators(Connection conn) throws SQLException {
        List<Worker> out = new ArrayList<Worker>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT e.employee_id, e.associate_id, "
                + NameColumns.lastFirst("e") + ", CONCAT(e.last_name, ', ', e.first_name), e.shift_code FROM employee e "
                + "WHERE e.status = 'ACTIVE' AND e.role_code = 'OPERATOR' ORDER BY 3, e.associate_id");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new Worker(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)));
            }
        }
        return out;
    }

    /** An ACTIVE certification of an ACTIVE operator on an active section of an active line. */
    public static final class Cert {
        public final long employeeId;
        public final long sectionId;
        public final long lineId;
        public final String levelCode;
        /** U or O. */
        public final boolean qualified;
        public final LocalDate expiresOn;

        Cert(long employeeId, long sectionId, long lineId, String levelCode, boolean qualified, LocalDate expiresOn) {
            this.employeeId = employeeId;
            this.sectionId = sectionId;
            this.lineId = lineId;
            this.levelCode = levelCode;
            this.qualified = qualified;
            this.expiresOn = expiresOn;
        }
    }

    public List<Cert> activeCerts(Connection conn) throws SQLException {
        List<Cert> out = new ArrayList<Cert>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT c.employee_id, c.section_id, s.line_id, c.level_code, k.qualified_yn, c.expires_on "
                + "FROM certification c JOIN employee e ON e.employee_id = c.employee_id "
                + "JOIN section s ON s.section_id = c.section_id JOIN line l ON l.line_id = s.line_id "
                + "JOIN skill_level k ON k.level_code = c.level_code "
                + "WHERE c.status = 'ACTIVE' AND e.status = 'ACTIVE' AND e.role_code = 'OPERATOR' "
                + "AND s.active_yn = 'Y' AND l.active_yn = 'Y'");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Date exp = rs.getDate(6);
                out.add(new Cert(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4),
                        "Y".equals(rs.getString(5)), exp == null ? null : exp.toLocalDate()));
            }
        }
        return out;
    }
}
