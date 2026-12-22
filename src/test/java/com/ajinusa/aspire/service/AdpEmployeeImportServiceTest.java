package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Collections;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.model.EmployeeImportResult;
import com.ajinusa.aspire.model.SignInResult.Outcome;
import com.ajinusa.aspire.util.PasswordHasher;

/** ADP employee import: upsert by Associate ID, terminations, shift column, privacy. */
class AdpEmployeeImportServiceTest {

    /** Same columns as the real ADP report used by the uniform app (FAKE data). */
    private static final String HEADER = "Associate ID,Payroll Name,Position Status,Hire Date,Birth Date,"
            + "Home Department Description,Tax ID (SSN),Worker Category\n";

    private DataSource ds;
    private AdpEmployeeImportService importer;
    private long adminId;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        importer = new AdpEmployeeImportService(ds);
        adminId = TestData.employee(ds, "9001", "ADMIN", "ACTIVE", null);
    }

    private EmployeeImportResult run(String csv) throws Exception {
        return importer.importCsv(new StringReader(csv), "adp.csv", adminId, "UPLOAD");
    }

    @Test
    void newEmployeesAreAddedAsOperators() throws Exception {
        EmployeeImportResult r = run(HEADER
                + "1001,\"Test, Alpha\",Active,03/11/2019,01/15/1990,AM Assembly,1111,Floor\n"
                + "57,\"López, José María\",Active,7/4/2026,,Quality,,Floor\n"     // ID without leading zeros
                + "1004,\"Test, Delta\",Retired,01/08/2018,12/01/1960,PM Assembly,4444,Floor\n");
        assertEquals("OK", r.getStatus(), String.valueOf(r.getProblems()));
        assertEquals(3, r.getAdded());
        assertEquals("OPERATOR", TestData.one(ds, "SELECT role_code FROM employee WHERE associate_id = '1001'"));
        assertEquals("José María", TestData.one(ds, "SELECT first_name FROM employee WHERE associate_id = '0057'"));
        assertEquals("López", TestData.one(ds, "SELECT last_name FROM employee WHERE associate_id = '0057'"));
        assertEquals("2026-07-04",
                TestData.one(ds, "SELECT TO_CHAR(hire_date, 'YYYY-MM-DD') FROM employee WHERE associate_id = '0057'"));
        assertEquals("AM Assembly", TestData.one(ds, "SELECT department FROM employee WHERE associate_id = '1001'"));
        assertEquals("TERMINATED", TestData.one(ds, "SELECT status FROM employee WHERE associate_id = '1004'"));
        assertEquals(3, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'EMPLOYEE_ADDED'"));
    }

    @Test
    void aPersonAjinConnectAlreadyHasIsJoinedNotAddedTwice() throws Exception {
        // AJIN Connect's import added 1001 to the shared table first, with its own role and password.
        TestData.exec(ds, "INSERT INTO hr_common.employee (associate_id, last_name, first_name, status, "
                + "department, password_hash) VALUES ('1001', 'Old', 'Name', 'ACTIVE', 'Office', 'bcrypt-from-ajin')");
        String shared = TestData.one(ds, "SELECT employee_id FROM hr_common.employee WHERE associate_id = '1001'");
        TestData.exec(ds, "INSERT INTO hr_common.employee_role (employee_id, app_code, role_code) "
                + "VALUES (?, 'HRGA', 'HR_ADMIN')", Long.parseLong(shared));
        // One list of employees: already an ASPIRE employee (an operator) before ASPIRE's import saw them.
        assertEquals("OPERATOR", TestData.one(ds, "SELECT role_code FROM employee WHERE associate_id = '1001'"));

        EmployeeImportResult r = run(HEADER + "1001,\"Test, Alpha\",Active,03/11/2019,,AM Assembly,,\n");
        assertEquals("OK", r.getStatus(), String.valueOf(r.getProblems()));
        assertEquals(1, r.getAdded()); // new to ASPIRE's import
        assertEquals("DAY", TestData.one(ds, "SELECT shift_code FROM employee WHERE associate_id = '1001'"));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM hr_common.employee WHERE associate_id = '1001'"));
        assertEquals(shared, TestData.one(ds, "SELECT employee_id FROM employee WHERE associate_id = '1001'"));
        // Shared details follow the file; the one password stays; ASPIRE gives its own role only.
        assertEquals("Alpha", TestData.one(ds, "SELECT first_name FROM employee WHERE associate_id = '1001'"));
        assertEquals("AM Assembly", TestData.one(ds, "SELECT department FROM employee WHERE associate_id = '1001'"));
        assertEquals("bcrypt-from-ajin", TestData.one(ds, "SELECT password_hash FROM employee WHERE associate_id = '1001'"));
        assertEquals("OPERATOR", TestData.one(ds, "SELECT role_code FROM employee WHERE associate_id = '1001'"));
        assertEquals("HR_ADMIN", TestData.one(ds, "SELECT role_code FROM hr_common.employee_role "
                + "WHERE employee_id = ? AND app_code = 'HRGA'", Long.parseLong(shared)));
    }

    @Test
    void someoneOnlyAjinConnectAddedCanBeGivenShiftRoleAndLook() throws Exception {
        TestData.exec(ds, "INSERT INTO hr_common.employee (associate_id, last_name, first_name, status) "
                + "VALUES ('4321', 'Only', 'Ajin', 'ACTIVE')");
        long id = Long.parseLong(TestData.one(ds, "SELECT employee_id FROM employee WHERE associate_id = '4321'"));
        try (Connection c = ds.getConnection()) {
            com.ajinusa.aspire.dao.EmployeeDao dao = new com.ajinusa.aspire.dao.EmployeeDao();
            dao.updateProfile(c, id, "TL", "NIGHT", null);
            dao.setHomeStyle(c, id, "2");
        }
        assertEquals("TL", TestData.one(ds, "SELECT role_code FROM employee WHERE employee_id = ?", id));
        assertEquals("NIGHT", TestData.one(ds, "SELECT shift_code FROM employee WHERE employee_id = ?", id));
        assertEquals("2", TestData.one(ds, "SELECT home_style FROM employee WHERE employee_id = ?", id));
    }

    @Test
    void anAspireRoleChangeLeavesAjinConnectRolesAlone() throws Exception {
        long id = TestData.employee(ds, "1001", "OPERATOR", "ACTIVE", null);
        TestData.exec(ds, "INSERT INTO hr_common.employee_role (employee_id, app_code, role_code) "
                + "VALUES (?, 'HRGA', 'MANAGER')", id);
        try (Connection c = ds.getConnection()) {
            new com.ajinusa.aspire.dao.EmployeeDao().updateProfile(c, id, "QUALITY", "DAY", null);
        }
        assertEquals("QUALITY", TestData.one(ds, "SELECT role_code FROM employee WHERE employee_id = ?", id));
        assertEquals("DAY", TestData.one(ds, "SELECT shift_code FROM employee WHERE employee_id = ?", id));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM hr_common.employee_role "
                + "WHERE employee_id = ? AND app_code = 'ASPIRE'", id));
        assertEquals("MANAGER", TestData.one(ds, "SELECT role_code FROM hr_common.employee_role "
                + "WHERE employee_id = ? AND app_code = 'HRGA'", id));
    }

    @Test
    void koreanNamesGetAnEnglishSpellingAndATypedOneIsKept() throws Exception {
        run(HEADER + "1001,\"박, 민수\",Active,03/11/2019,,AM Assembly,,\n"
                + "1002,\"Smith, John\",Active,03/11/2019,,AM Assembly,,\n");
        String q = "SELECT last_name || '|' || first_name || '|' || COALESCE(last_name_ko, '-') || '|' "
                + "|| COALESCE(first_name_ko, '-') || '|' || name_en_typed_yn FROM employee WHERE associate_id = ?";
        assertEquals("Park|Minsu|박|민수|N", TestData.one(ds, q, "1001"));
        assertEquals("Smith|John|-|-|N", TestData.one(ds, q, "1002"));

        // ADMIN types the person's own spelling; the next import keeps it.
        long id = Long.parseLong(TestData.one(ds, "SELECT employee_id FROM employee WHERE associate_id = '1001'"));
        new UserService(ds).setEnglishName(adminId, id, "Pak", "Min-Soo");
        EmployeeImportResult again = run(HEADER + "1001,\"박, 민수\",Active,03/11/2019,,AM Assembly,,\n");
        assertEquals(1, again.getUnchanged());
        assertEquals("Pak|Min-Soo|박|민수|Y", TestData.one(ds, q, "1001"));

        // ADP changes the Korean name: the automatic spelling of the new name is used.
        run(HEADER + "1001,\"박, 민호\",Active,03/11/2019,,AM Assembly,,\n");
        assertEquals("Park|Minho|박|민호|N", TestData.one(ds, q, "1001"));

        // ADP now gives the name in English letters: ADP's spelling, no Korean one.
        run(HEADER + "1001,\"Park, Minho\",Active,03/11/2019,,AM Assembly,,\n");
        assertEquals("Park|Minho|-|-|N", TestData.one(ds, q, "1001"));
    }

    @Test
    void birthDateAndSsnAreNeverStoredOrLogged() throws Exception {
        run(HEADER + "1001,\"Test, Alpha\",Active,03/11/2019,01/15/1990,AM Assembly,987654321,Floor\n"
                + "XX!,\"Bad, Row\",Active,03/11/2019,02/02/1980,AM Assembly,123456789,Floor\n");
        // Search every text column of every table for the fake SSNs and birth dates.
        for (String secret : new String[] {"987654321", "123456789", "01/15/1990", "1990-01-15", "02/02/1980"}) {
            assertEquals(0, countEverywhere(secret), "found " + secret);
        }
    }

    @Test
    void secondImportUpdatesTerminatesAndRehires() throws Exception {
        run(HEADER + "1001,\"Test, Alpha\",Active,03/11/2019,,AM Assembly,,\n"
                + "1002,\"Test, Bravo\",Active,07/26/2021,,PM Assembly,,\n"
                + "1003,\"Test, Charlie\",Terminated,11/02/2020,,Maintenance,,\n"
                + "1004,\"Test, Delta\",Active,01/08/2018,,Quality,,\n");
        EmployeeImportResult r = run(HEADER
                + "1001,\"Test, Alpha\",Active,03/11/2019,,Maintenance,,\n"     // department changed
                + "1002,\"Test, Bravo\",Terminated,07/26/2021,,PM Assembly,,\n" // left
                + "1003,\"Test, Charlie\",Active,11/02/2020,,Maintenance,,\n"   // came back
                + "1004,\"Test, Delta\",Active,01/08/2018,,Quality,,\n");       // same
        assertEquals("OK", r.getStatus());
        assertEquals(0, r.getAdded());
        assertEquals(1, r.getUpdated());
        assertEquals(1, r.getTerminated());
        assertEquals(1, r.getRehired());
        assertEquals(1, r.getUnchanged());
        assertEquals("Maintenance", TestData.one(ds, "SELECT department FROM employee WHERE associate_id = '1001'"));
        assertEquals("TERMINATED", TestData.one(ds, "SELECT status FROM employee WHERE associate_id = '1002'"));
        assertEquals("ACTIVE", TestData.one(ds, "SELECT status FROM employee WHERE associate_id = '1003'"));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'EMPLOYEE_TERMINATED'"));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'EMPLOYEE_REHIRED'"));
    }

    @Test
    void importNeverTouchesRolePasswordOrLines() throws Exception {
        // Maintenance says nothing about the shift, so the one ADMIN picks stays.
        run(HEADER + "1001,\"Test, Alpha\",Active,03/11/2019,,Maintenance,,\n");
        long id = Long.parseLong(TestData.one(ds, "SELECT employee_id FROM employee WHERE associate_id = '1001'"));
        TestData.exec(ds, "INSERT INTO line (line_id, line_code, name) VALUES (1, 'L1', 'Line 1')");
        long sv = TestData.employee(ds, "3001", "SV", "ACTIVE", null);
        new UserService(ds).updateProfile(adminId, id, "TL", "NIGHT", Collections.singletonList(1L), sv);
        new UserService(ds).setPassword(adminId, id, "a long enough password", "a long enough password");

        run(HEADER + "1001,\"Test, Alpha Renamed\",Active,03/11/2019,,Maintenance,,\n");
        assertEquals("TL",TestData.one(ds, "SELECT role_code FROM employee WHERE employee_id = ?", id));
        assertEquals("NIGHT", TestData.one(ds, "SELECT shift_code FROM employee WHERE employee_id = ?", id));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM leader_line WHERE employee_id = ?", id));
        assertEquals(String.valueOf(sv),
                TestData.one(ds, "SELECT supervisor_id FROM employee WHERE employee_id = ?", id));
        assertTrue(PasswordHasher.matches("a long enough password",
                TestData.one(ds, "SELECT password_hash FROM employee WHERE employee_id = ?", id)));
        assertEquals("Alpha Renamed", TestData.one(ds, "SELECT first_name FROM employee WHERE employee_id = ?", id));
    }

    @Test
    void terminatedSupervisorCanNoLongerSignIn() throws Exception {
        run(HEADER + "1001,\"Test, Alpha\",Active,03/11/2019,,AM Assembly,,\n");
        long id = Long.parseLong(TestData.one(ds, "SELECT employee_id FROM employee WHERE associate_id = '1001'"));
        new UserService(ds).updateProfile(adminId, id, "SV", null, Collections.<Long>emptyList(), null);
        new UserService(ds).setPassword(adminId, id, "a long enough password", "a long enough password");
        AuthService auth = new AuthService(ds);
        assertEquals(Outcome.OK, auth.signIn("1001", "a long enough password", null).getOutcome());

        run(HEADER + "1001,\"Test, Alpha\",Terminated,03/11/2019,,AM Assembly,,\n");
        assertEquals(Outcome.INACTIVE, auth.signIn("1001", "a long enough password", null).getOutcome());
        assertNull(auth.loadUser(id)); // also signed out of an open session on the next click
    }

    @Test
    void badRowsAreSkippedAndReportedGoodRowsSaved() throws Exception {
        EmployeeImportResult r = run(HEADER
                + "1001,\"Test, Alpha\",Active,03/11/2019,,AM Assembly,,\n"
                + ",\"No, Id\",Active,03/11/2019,,AM Assembly,,\n"              // row 3
                + "1003,NoComma,Active,03/11/2019,,AM Assembly,,\n"             // row 4
                + "1004,\"Test, Delta\",,03/11/2019,,AM Assembly,,\n"           // row 5
                + "1005,\"Test, Echo\",Active,2019-03-11,,AM Assembly,,\n"      // row 6
                + "1001,\"Test, Again\",Active,03/11/2019,,AM Assembly,,\n");   // row 7 duplicate
        assertEquals("PARTIAL", r.getStatus());
        assertEquals(6, r.getRowsRead());
        assertEquals(5, r.getSkipped());
        String all = String.join("\n", r.getProblems());
        assertTrue(all.contains("Row 3: Associate ID is missing"), all);
        assertTrue(all.contains("Row 4 (ID 1003): Payroll Name must be"), all);
        assertTrue(all.contains("Row 5 (ID 1004): Position Status is empty"), all);
        assertTrue(all.contains("Row 6 (ID 1005): Hire Date \"2019-03-11\" is not a date"), all);
        assertTrue(all.contains("Row 7 (ID 1001): the same Associate ID appears earlier"), all);
        assertEquals("Alpha", TestData.one(ds, "SELECT first_name FROM employee WHERE associate_id = '1001'"));
    }

    @Test
    void wrongFileFailsAndSavesNothing() throws Exception {
        EmployeeImportResult r = run("Line code,Line name\nFA1,Front axle\n");
        assertEquals("FAILED", r.getStatus());
        assertTrue(r.getProblems().get(0).startsWith("Missing column(s): Associate ID, Payroll Name"));
        assertEquals("FAILED", TestData.one(ds, "SELECT status FROM adp_import"));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM employee")); // only the admin
        assertEquals("FAILED", run("").getStatus());
        assertEquals("FAILED", run(HEADER).getStatus());
    }

    @Test
    void departmentSetsTheShift() throws Exception {
        String q = "SELECT shift_code FROM employee WHERE associate_id = ?";
        EmployeeImportResult r = run(HEADER
                + "1001,\"Test, Alpha\",Active,,,AM Assembly,,\n"
                + "1002,\"Test, Bravo\",Active,,,pm  assembly,,\n"   // upper/lower case and spaces do not matter
                + "1003,\"Test, Charlie\",Active,,,Quality,,\n");     // says nothing: no shift
        assertEquals("OK", r.getStatus(), String.valueOf(r.getProblems()));
        assertEquals("DAY", TestData.one(ds, q, "1001"));
        assertEquals("NIGHT", TestData.one(ds, q, "1002"));
        assertNull(TestData.one(ds, q, "1003"));
        assertEquals(0, r.getShiftsChanged()); // new employees are not "changes"

        // ADMIN gives Quality a shift; Quality keeps it. ADMIN's change for AM Assembly is overruled.
        long charlie = Long.parseLong(TestData.one(ds, "SELECT employee_id FROM employee WHERE associate_id = '1003'"));
        long alpha = Long.parseLong(TestData.one(ds, "SELECT employee_id FROM employee WHERE associate_id = '1001'"));
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = 'NIGHT' WHERE employee_id IN (?, ?)", charlie, alpha);
        r = run(HEADER + "1001,\"Test, Alpha\",Active,,,AM Assembly,,\n"
                + "1003,\"Test, Charlie\",Active,,,Quality,,\n"
                + "1002,\"Test, Bravo\",Active,,,AM Assembly,,\n");   // moved to days in ADP
        assertEquals("DAY", TestData.one(ds, q, "1001"));
        assertEquals("NIGHT", TestData.one(ds, q, "1003"));
        assertEquals("DAY", TestData.one(ds, q, "1002"));
        assertEquals(2, r.getShiftsChanged());
        assertTrue(TestData.one(ds, "SELECT message FROM adp_import WHERE import_id = ?", r.getImportId())
                .contains("2 shift(s) changed from the department"));
    }

    @Test
    void aLeaderMovedToTheOtherShiftIsReported() throws Exception {
        run(HEADER + "2001,\"Test, Leader\",Active,,,AM Assembly,,\n"
                + "2002,\"Test, Super\",Active,,,AM Assembly,,\n");
        long tl = Long.parseLong(TestData.one(ds, "SELECT employee_id FROM employee WHERE associate_id = '2001'"));
        long sv = Long.parseLong(TestData.one(ds, "SELECT employee_id FROM employee WHERE associate_id = '2002'"));
        TestData.exec(ds, "INSERT INTO line (line_id, line_code, name) VALUES (1, 'L1', 'Line 1')");
        UserService users = new UserService(ds);
        users.updateProfile(adminId, sv, "SV", "DAY", Collections.<Long>emptyList(), null);
        users.updateProfile(adminId, tl, "TL", "DAY", Collections.singletonList(1L), null);
        TestData.area(ds, "Dash", "DAY", sv, 1L);
        assertTrue(scope(sv).leads(1L, "DAY"));

        // ADP moves both to PM Assembly: shifts follow, ADMIN gets a note for each.
        EmployeeImportResult r = run(HEADER + "2001,\"Test, Leader\",Active,,,PM Assembly,,\n"
                + "2002,\"Test, Super\",Active,,,PM Assembly,,\n");
        String notes = String.join("\n", r.getNotes());
        assertTrue(notes.contains("Row 2 (ID 2001): shift DAY -> NIGHT") && notes.contains("Line leaders"), notes);
        assertTrue(notes.contains("Row 3 (ID 2002): shift DAY -> NIGHT") && notes.contains("Areas screen"), notes);
        // The supervisor no longer manages the day shift of their old area, nor the night one.
        assertFalse(scope(sv).leadsLine(1L));
        assertEquals(2, new AreaService(ds).view().getMissingSupervisors()); // DAY (moved) + NIGHT (nobody)
        // The team leader's line now counts on nights.
        assertTrue(scope(tl).leads(1L, "NIGHT") && !scope(tl).leads(1L, "DAY"));
    }

    /** The person with their line scope (no password needed). */
    private com.ajinusa.aspire.model.CurrentUser scope(long employeeId) throws Exception {
        try (Connection c = ds.getConnection()) {
            return new com.ajinusa.aspire.dao.EmployeeDao().loadCurrentUser(c, employeeId);
        }
    }

    @Test
    void everyRunIsLoggedAsEmployeesImport() throws Exception {
        EmployeeImportResult r = run(HEADER + "1001,\"Test, Alpha\",Active,03/11/2019,,AM Assembly,,\n");
        assertEquals("EMPLOYEES", TestData.one(ds, "SELECT import_kind FROM adp_import WHERE import_id = ?", r.getImportId()));
        assertEquals("OK", TestData.one(ds, "SELECT status FROM adp_import WHERE import_id = ?", r.getImportId()));
        assertTrue(TestData.one(ds, "SELECT message FROM adp_import").contains("1 added"));
        assertEquals(1, TestData.count(ds,
                "SELECT COUNT(*) FROM audit_log WHERE action = 'ADP_EMPLOYEE_IMPORT' AND actor_id = ?", adminId));
    }

    @Test
    void signInFindsAnIdTypedWithoutLeadingZeros() throws Exception {
        run(HEADER + "57,\"Test, Short\",Active,03/11/2019,,AM Assembly,,\n");
        long id = Long.parseLong(TestData.one(ds, "SELECT employee_id FROM employee WHERE associate_id = '0057'"));
        new UserService(ds).updateProfile(adminId, id, "TL", null, Collections.<Long>emptyList(), null);
        new UserService(ds).setPassword(adminId, id, "a long enough password", "a long enough password");
        assertEquals(Outcome.OK, new AuthService(ds).signIn("57", "a long enough password", null).getOutcome());
        assertEquals(Outcome.OK, new AuthService(ds).signIn("0057", "a long enough password", null).getOutcome());
        assertFalse(new AuthService(ds).signIn("570", "a long enough password", null).getOutcome() == Outcome.OK);
    }

    /** Number of text cells in the whole database that contain the given text. */
    private int countEverywhere(String text) throws Exception {
        int found = 0;
        try (Connection c = ds.getConnection(); Statement st = c.createStatement();
             ResultSet cols = st.executeQuery(
                     "SELECT table_name, column_name FROM information_schema.columns "
                     + "WHERE table_schema = 'PUBLIC' AND data_type LIKE '%CHARACTER%'")) {
            java.util.List<String[]> all = new java.util.ArrayList<String[]>();
            while (cols.next()) {
                all.add(new String[] {cols.getString(1), cols.getString(2)});
            }
            for (String[] tc : all) {
                found += TestData.count(ds, "SELECT COUNT(*) FROM " + tc[0] + " WHERE " + tc[1] + " LIKE ?",
                        "%" + text + "%");
            }
        }
        return found;
    }

    @Test
    void positionIdsAreKeptForTheClockInReport() throws Exception {
        String header = "Associate ID,Position ID,Payroll Name,Position Status,Hire Date,Home Department Description\n";
        EmployeeImportResult r = run(header
                + "1001,hk0000072,\"Test, Alpha\",Active,03/11/2019,AM Assembly\n"
                + "1002,,\"Test, Bravo\",Active,03/11/2019,AM Assembly\n");
        assertEquals("OK", r.getStatus(), String.valueOf(r.getProblems()));
        assertEquals("HK0000072", TestData.one(ds, "SELECT a.position_id FROM aspire_employee a "
                + "JOIN employee e ON e.employee_id = a.employee_id WHERE e.associate_id = '1001'"));
        assertNull(TestData.one(ds, "SELECT a.position_id FROM aspire_employee a "
                + "JOIN employee e ON e.employee_id = a.employee_id WHERE e.associate_id = '1002'"));

        // Blank later = kept; the position moves to another person = the first one loses it, with a note.
        r = run(header
                + "1001,,\"Test, Alpha\",Active,03/11/2019,AM Assembly\n"
                + "1002,HK0000072,\"Test, Bravo\",Active,03/11/2019,AM Assembly\n");
        assertEquals("OK", r.getStatus(), String.valueOf(r.getProblems()));
        assertEquals(1, r.getUpdated());
        assertTrue(r.getNotes().toString().contains("was on another employee"), r.getNotes().toString());
        assertEquals("1002", TestData.one(ds, "SELECT e.associate_id FROM aspire_employee a "
                + "JOIN employee e ON e.employee_id = a.employee_id WHERE a.position_id = 'HK0000072'"));

        // The same Position ID twice in one file: the second row is skipped.
        r = run(header
                + "1003,HK0000999,\"Test, Charlie\",Active,03/11/2019,AM Assembly\n"
                + "1004,HK0000999,\"Test, Delta\",Active,03/11/2019,AM Assembly\n");
        assertEquals("PARTIAL", r.getStatus());
        assertTrue(r.getProblems().get(0).contains("same Position ID"), r.getProblems().toString());
    }
}