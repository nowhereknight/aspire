package com.ajinusa.aspire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Runs the db scripts on H2 (MySQL mode) and checks the seed data and the
 * database-level safety rules. Test rows are inserted with fixed SQL here
 * only; the app itself always uses PreparedStatement parameters.
 */
class SchemaTest {

    private Connection con;

    @BeforeEach
    void setUp() throws Exception {
        con = TestDb.create().getConnection();
        // Minimal plant + people: line 1, section 1, employees 1 (operator) and 2 (SV).
        exec("INSERT INTO line (line_id, line_code, name) VALUES (1, 'L1', 'Line 1')");
        exec("INSERT INTO section (section_id, line_id, section_code, name) VALUES (1, 1, 'S1', 'Section 1')");
        // People: the shared row (hr_common, with AJIN Connect), ASPIRE's own row and the ASPIRE role.
        exec("INSERT INTO hr_common.employee (employee_id, associate_id, last_name, first_name, status) "
                + "VALUES (1, '1001', 'Lopez', 'Ana', 'ACTIVE')");
        exec("INSERT INTO hr_common.employee (employee_id, associate_id, last_name, first_name, status) "
                + "VALUES (2, '1002', 'Kim', 'Min', 'ACTIVE')");
        exec("INSERT INTO aspire_employee (employee_id) VALUES (1)");
        exec("INSERT INTO aspire_employee (employee_id) VALUES (2)");
        exec("INSERT INTO hr_common.employee_role (employee_id, app_code, role_code) VALUES (2, 'ASPIRE', 'SV')");
    }

    @AfterEach
    void tearDown() throws Exception {
        con.close();
    }

    // ---- seed data ----------------------------------------------------

    @Test
    void seedDataIsLoaded() throws Exception {
        assertEquals(18, count("app_setting")); // + ATTENDANCE_ABSENT_MINUTES (2026-12-21) // + ROSTER_MIN_START_PERCENT (2026-12-10) // + ROSTER_CONFIRM_MINUTES (2026-11-30), VERSATILITY_O/L/I_PERCENT (2026-12-03), ABSENCE_SLOT_HOURS, WARNING_COUNT_MONTHS (2026-12-05)
        assertEquals(5, count("training")); // Forklift, CO2 welding, brazing inspection, aluminum buffing, CO2 inspecting
        assertEquals(2, count("shift"));
        assertEquals(2, count("shift_break"));
        assertEquals(4, count("skill_level"));
        assertEquals(4, count("void_reason"));
    }

    @Test
    void koreanAndSpanishTextSurvives() throws Exception {
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT name_es, name_ko FROM shift WHERE shift_code = 'DAY'")) {
            rs.next();
            assertEquals("Turno de día", rs.getString(1));
            assertEquals("주간", rs.getString(2));
        }
    }

    @Test
    void onlyUAndOCountAsQualified() throws Exception {
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT level_code FROM skill_level WHERE qualified_yn = 'Y' ORDER BY level_rank")) {
            rs.next();
            assertEquals("U", rs.getString(1));
            rs.next();
            assertEquals("O", rs.getString(1));
            assertFalse(rs.next());
        }
    }

    // ---- roster: copied date/shift must match the roster_day ------------

    @Test
    void rosterAssignmentMatchingItsRosterIsAccepted() throws Exception {
        insertRosterDay();
        exec("INSERT INTO roster_assignment (roster_id, work_date, shift_code, employee_id, section_id, slot_end, updated_by) "
                + "VALUES (1, DATE '2026-11-20', 'DAY', 1, 1, 720, 2)");
    }

    @Test
    void rosterAssignmentWithWrongDateIsRefused() throws Exception {
        insertRosterDay();
        expectFailure("FK_RA_ROSTER",
                "INSERT INTO roster_assignment (roster_id, work_date, shift_code, employee_id, section_id, slot_end, updated_by) "
                        + "VALUES (1, DATE '2026-11-21', 'DAY', 1, 1, 720, 2)");
    }

    @Test
    void rosterAssignmentWithWrongShiftIsRefused() throws Exception {
        insertRosterDay();
        expectFailure("FK_RA_ROSTER",
                "INSERT INTO roster_assignment (roster_id, work_date, shift_code, employee_id, section_id, slot_end, updated_by) "
                        + "VALUES (1, DATE '2026-11-20', 'NIGHT', 1, 1, 720, 2)");
    }

    @Test
    void slotMustEndAfterItStarts() throws Exception {
        // One person may have several slots in a shift (rotations); the service keeps
        // them from overlapping. The database refuses an empty or backwards slot.
        insertRosterDay();
        expectFailure("CK_RA_SLOT",
                "INSERT INTO roster_assignment (roster_id, work_date, shift_code, employee_id, section_id, "
                        + "slot_start, slot_end, updated_by) VALUES (1, DATE '2026-11-20', 'DAY', 1, 1, 300, 300, 2)");
    }

    // ---- certification status checks ------------------------------------

    @Test
    void rejectedWithDeciderTimeAndNoteIsAccepted() throws Exception {
        exec(certInsert(1, "REJECTED", "2, CURRENT_TIMESTAMP, 'Cycle time too slow'", "NULL, NULL", "NULL"));
    }

    @Test
    void rejectedWithoutNoteIsRefused() throws Exception {
        expectFailure("CK_CERT_REJECT",
                certInsert(1, "REJECTED", "2, CURRENT_TIMESTAMP, NULL", "NULL, NULL", "NULL"));
    }

    @Test
    void supersededWithLinkIsAccepted() throws Exception {
        exec(certInsert(1, "ACTIVE", "2, CURRENT_TIMESTAMP, NULL", "DATE '2026-11-20', DATE '2027-11-20'", "NULL"));
        exec(certInsert(2, "SUPERSEDED", "2, CURRENT_TIMESTAMP, NULL", "DATE '2025-11-20', DATE '2026-11-20'", "1"));
    }

    @Test
    void supersededWithoutLinkIsRefused() throws Exception {
        expectFailure("CK_CERT_SUPERSEDE",
                certInsert(1, "SUPERSEDED", "2, CURRENT_TIMESTAMP, NULL", "DATE '2025-11-20', DATE '2026-11-20'", "NULL"));
    }

    @Test
    void activeWithoutDatesIsRefused() throws Exception {
        expectFailure("CK_CERT_ACTIVE_DATES",
                certInsert(1, "ACTIVE", "2, CURRENT_TIMESTAMP, NULL", "NULL, NULL", "NULL"));
    }

    // ---- helpers ----------------------------------------------------------

    private void insertRosterDay() throws SQLException {
        exec("INSERT INTO roster_day (roster_id, work_date, shift_code, line_id, created_by) "
                + "VALUES (1, DATE '2026-11-20', 'DAY', 1, 2)");
    }

    /** Builds a certification insert for employee 1, section 1, level U, assessed by SV 2. */
    private static String certInsert(int certId, String status, String decided, String dates, String supersededBy) {
        return "INSERT INTO certification (cert_id, employee_id, section_id, level_code, status, assessed_by, "
                + "decided_by, decided_at, decision_note, approved_on, expires_on, superseded_by_id) "
                + "VALUES (" + certId + ", 1, 1, 'U', '" + status + "', 2, "
                + decided + ", " + dates + ", " + supersededBy + ")";
    }

    private void exec(String sql) throws SQLException {
        try (Statement st = con.createStatement()) {
            st.execute(sql);
        }
    }

    private int count(String table) throws SQLException {
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    /** The statement must fail, and the error must name the expected rule. */
    private void expectFailure(String constraintName, String sql) {
        SQLException e = assertThrows(SQLException.class, () -> exec(sql),
                "Expected the database to refuse this (" + constraintName + "): " + sql);
        assertTrue(e.getMessage().toUpperCase().contains(constraintName),
                "Wrong rule triggered: " + e.getMessage());
    }
}
