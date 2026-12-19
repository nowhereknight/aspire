package com.ajinusa.aspire;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import javax.sql.DataSource;

/** Test helper: inserts fake employees and lines, and counts rows. */
public final class TestData {

    private TestData() {
    }

    /**
     * Inserts an employee and returns their employee_id. passwordHash may be null.
     * Since 2026-12-19 a person is three rows: the shared hr_common.employee (shared with
     * AJIN Connect), ASPIRE's own aspire_employee and the ASPIRE role in hr_common.employee_role
     * ("employee" is a view and cannot be written to).
     */
    public static long employee(DataSource ds, String associateId, String role, String status, String passwordHash)
            throws SQLException {
        long id;
        try (Connection c = ds.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO hr_common.employee (associate_id, last_name, first_name, status, password_hash) "
                     + "VALUES (?, ?, ?, ?, ?)", java.sql.Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, associateId);
            ps.setString(2, "Test" + associateId);
            ps.setString(3, "Person");
            ps.setString(4, status);
            ps.setString(5, passwordHash);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                id = rs.getLong(1);
            }
        }
        exec(ds, "INSERT INTO aspire_employee (employee_id) VALUES (?)", id);
        exec(ds, "INSERT INTO hr_common.employee_role (employee_id, app_code, role_code) VALUES (?, 'ASPIRE', ?)",
                id, role);
        return id;
    }

    /**
     * Makes svId the supervisor of area "name" (created if new) on this shift, and puts
     * the given lines in that area. Areas are what give an SV their lines. The SV is
     * put on that shift too (an area's SV only counts while they work its shift).
     */
    public static void area(DataSource ds, String name, String shift, long svId, long... lineIds) throws SQLException {
        exec(ds, "UPDATE aspire_employee SET shift_code = ? WHERE employee_id = ?", shift, svId);
        if (one(ds, "SELECT area_id FROM area WHERE name = ?", name) == null) {
            exec(ds, "INSERT INTO area (name) VALUES (?)", name);
        }
        long areaId = Long.parseLong(one(ds, "SELECT area_id FROM area WHERE name = ?", name));
        exec(ds, "DELETE FROM area_supervisor WHERE area_id = ? AND shift_code = ?", areaId, shift);
        exec(ds, "INSERT INTO area_supervisor (area_id, shift_code, employee_id) VALUES (?, ?, ?)", areaId, shift, svId);
        for (long lineId : lineIds) {
            exec(ds, "UPDATE line SET area_id = ? WHERE line_id = ?", areaId, lineId);
        }
    }

    /** Runs one statement with parameters. */
    public static void exec(DataSource ds, String sql, Object... params) throws SQLException {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            ps.executeUpdate();
        }
    }

    /**
     * Marks present (attendance = ONE mark per person per day since 2026-12-10, attendance_mark)
     * everyone on the regular roster slots matching {@code where} (SQL on roster_assignment, e.g.
     * "roster_id = ?"), and puts them to work on those slots (allocated), as a confirmed roster would.
     */
    public static void present(DataSource ds, String where, Object... params) throws SQLException {
        exec(ds, "UPDATE attendance_mark SET attendance = 'PRESENT', source = 'MANUAL' WHERE EXISTS ("
                + "SELECT 1 FROM roster_assignment a WHERE a.employee_id = attendance_mark.employee_id "
                + "AND a.work_date = attendance_mark.work_date AND a.shift_code = attendance_mark.shift_code "
                + "AND a.kind = 'REGULAR' AND " + where.replace("roster_id", "a.roster_id")
                        .replace("employee_id", "a.employee_id").replace("work_date", "a.work_date") + ")", params);
        exec(ds, "INSERT INTO attendance_mark (work_date, shift_code, employee_id, attendance, source, marked_at) "
                + "SELECT DISTINCT a.work_date, a.shift_code, a.employee_id, 'PRESENT', 'MANUAL', CURRENT_TIMESTAMP "
                + "FROM roster_assignment a WHERE a.kind = 'REGULAR' AND " + where.replace("roster_id", "a.roster_id")
                        .replace("employee_id", "a.employee_id").replace("work_date", "a.work_date")
                + " AND NOT EXISTS (SELECT 1 FROM attendance_mark m WHERE m.employee_id = a.employee_id "
                + "AND m.work_date = a.work_date AND m.shift_code = a.shift_code)", params);
        exec(ds, "UPDATE roster_assignment SET attendance = 'PRESENT', attendance_src = 'MANUAL' "
                + "WHERE kind = 'REGULAR' AND " + where, params);
    }

    /** First column of the first row of a query, as a string (null if no row). */
    public static String one(DataSource ds, String sql, Object... params) throws SQLException {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /** A count query's result. */
    public static int count(DataSource ds, String sql, Object... params) throws SQLException {
        return Integer.parseInt(one(ds, sql, params));
    }

    /**
     * Gives a person a valid (ACTIVE, never expiring) certificate of a training (2026-12-05),
     * recorded by {@code recorderId}; e.g. "FORKLIFT" so a driver can be placed on rosters.
     */
    public static void trainingCert(DataSource ds, long employeeId, String trainingCode, long recorderId)
            throws SQLException {
        exec(ds, "INSERT INTO signature (employee_id, signed_at, image_png) VALUES (?, CURRENT_TIMESTAMP, ?)",
                recorderId, new byte[] {1});
        String sig = one(ds, "SELECT MAX(signature_id) FROM signature WHERE employee_id = ?", recorderId);
        exec(ds, "INSERT INTO training_cert (training_id, employee_id, trained_on, status, recorded_by, "
                + "recorded_at, recorder_signature_id) SELECT training_id, ?, DATE '2026-01-01', 'ACTIVE', ?, "
                + "CURRENT_TIMESTAMP, ? FROM training WHERE code = ?",
                employeeId, recorderId, Long.parseLong(sig), trainingCode);
    }

    /** A drawn signature as the signature box sends it ("data:image/png;base64,..."). */
    public static String signature() {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(600, 200,
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setColor(new java.awt.Color(16, 42, 67));
        g.setStroke(new java.awt.BasicStroke(3f));
        g.drawLine(40, 150, 200, 40);
        g.drawLine(200, 40, 320, 160);
        g.drawLine(320, 160, 540, 60);
        g.dispose();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try {
            javax.imageio.ImageIO.write(img, "png", out);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        return "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(out.toByteArray());
    }

    /** An empty (nothing drawn) signature box. */
    public static String emptySignature() {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(600, 200,
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try {
            javax.imageio.ImageIO.write(img, "png", out);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        return "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(out.toByteArray());
    }
}
