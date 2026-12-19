package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.util.Arrays;
import java.util.Collections;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.model.SignInResult.Outcome;
import com.ajinusa.aspire.util.UserException;

/** Users screens: role, shift, lines led, reports to, passwords. */
class UserServiceTest {

    private static final String PW = "a long enough password";

    private DataSource ds;
    private UserService users;
    private long adminId;
    private long personId;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        users = new UserService(ds);
        adminId = TestData.employee(ds, "1001", "ADMIN", "ACTIVE", null);
        personId = TestData.employee(ds, "2001", "OPERATOR", "ACTIVE", null);
        TestData.exec(ds, "INSERT INTO line (line_id, line_code, name) VALUES (1, 'L1', 'Line 1')");
        TestData.exec(ds, "INSERT INTO line (line_id, line_code, name) VALUES (2, 'L2', 'Line 2')");
    }

    private static final java.util.List<Long> NONE = Collections.<Long>emptyList();

    @Test
    void englishSpellingOfAKoreanNameShowsOnEnglishScreensAndKoreanOnKoreanScreens() throws Exception {
        TestData.exec(ds, "UPDATE hr_common.employee SET last_name = 'Park', first_name = 'Minsu', last_name_ko = '박', "
                + "first_name_ko = '민수' WHERE employee_id = " + personId);

        users.setEnglishName(adminId, personId, " Pak ", "Min-Soo");
        assertEquals("Pak", users.user(personId).getLastName());
        assertEquals("Min-Soo", users.user(personId).getFirstName());
        assertTrue(users.user(personId).getSpellings().isTyped());
        assertEquals("Employee 2001: name in English letters Park, Minsu -> Pak, Min-Soo (typed)",
                TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'USER_UPDATE'"));
        // Search finds the person by either spelling.
        assertEquals(1, users.search("min-soo", null, false, page()).getRows().size());
        assertEquals(1, users.search("민수", null, false, page()).getRows().size());

        // Korean screens read the Korean letters.
        com.ajinusa.aspire.dao.NameColumns.useKorean(true);
        try {
            assertEquals("박", users.user(personId).getLastName());
            assertEquals("민수", users.user(personId).getFirstName());
        } finally {
            com.ajinusa.aspire.dao.NameColumns.useKorean(false);
        }

        // Both boxes blank: back to the automatic spelling.
        users.setEnglishName(adminId, personId, "", " ");
        assertEquals("Park", users.user(personId).getLastName());
        assertEquals(false, users.user(personId).getSpellings().isTyped());

        assertEquals("user.englishNameBoth",
                assertThrows(UserException.class, () -> users.setEnglishName(adminId, personId, "Pak", ""))
                        .getMsg().getKey());
        assertEquals("user.englishNameLetters",
                assertThrows(UserException.class, () -> users.setEnglishName(adminId, personId, "박", "Minsu"))
                        .getMsg().getKey());
        // Names ADP gives in English letters are not changed here.
        assertEquals("error.invalidInput",
                assertThrows(UserException.class, () -> users.setEnglishName(adminId, adminId, "X", "Y"))
                        .getMsg().getKey());
    }

    @Test
    void usersListFiltersByDepartmentAndRole() throws Exception {
        long tl = TestData.employee(ds, "2002", "TL", "ACTIVE", null);
        TestData.exec(ds, "UPDATE hr_common.employee SET department = 'AM Assembly' WHERE employee_id IN (?, ?)", personId, tl);
        TestData.exec(ds, "UPDATE hr_common.employee SET department = 'Quality' WHERE employee_id = ?", adminId);

        assertEquals(Arrays.asList("AM Assembly", "Quality"), users.departments());
        assertEquals(2, users.search(null, null, false, "AM Assembly", null, page()).getTotal());
        assertEquals(1, users.search(null, null, false, "AM Assembly", "TL", page()).getTotal());
        assertEquals(0, users.search(null, null, false, "Quality", "TL", page()).getTotal());
        assertEquals(1, users.search(null, null, false, null, "ADMIN", page()).getTotal());
    }

    private static com.ajinusa.aspire.model.PageRequest page() {
        return com.ajinusa.aspire.model.PageRequest.parse("1", "20", "name", "asc",
                com.ajinusa.aspire.dao.EmployeeDao.USER_SORT_KEYS, "name", true);
    }

    @Test
    void roleShiftLinesAndSupervisorAreSavedAndAudited() throws Exception {
        long sv = TestData.employee(ds, "3001", "SV", "ACTIVE", null);
        users.updateProfile(adminId, personId, "TL", "DAY", Arrays.asList(1L, 2L), sv);
        assertEquals("TL", TestData.one(ds, "SELECT role_code FROM employee WHERE employee_id = ?", personId));
        assertEquals("DAY", TestData.one(ds, "SELECT shift_code FROM employee WHERE employee_id = ?", personId));
        assertEquals(2, users.lineIds(personId).size());
        String details = TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'USER_UPDATE'");
        assertTrue(details.contains("role OPERATOR -> TL") && details.contains("shift - -> DAY")
                && details.contains("lines - -> Line 1, Line 2") && details.contains("reports to - -> 3001"), details);
        assertEquals("Line 1, Line 2", users.user(personId).getLineNames());
        assertEquals(Long.valueOf(sv), users.user(personId).getSupervisorId());
        assertEquals(1, users.user(sv).getTeamSize());
        assertEquals(1, users.team(sv).size());
    }

    @Test
    void onlyTeamLeadersKeepLinesAndASupervisor() throws Exception {
        long sv = TestData.employee(ds, "3001", "SV", "ACTIVE", null);
        assertEquals("common.saved",
                users.updateProfile(adminId, personId, "TL", "DAY", Collections.singletonList(1L), sv).getKey());
        assertEquals(1, users.lineIds(personId).size());
        // Saving the same again: the message says nothing changed.
        assertEquals("user.nothingChanged",
                users.updateProfile(adminId, personId, "TL", "DAY", Collections.singletonList(1L), sv).getKey());
        // A TL becomes QUALITY: lines and supervisor are cleared, and the message says so.
        assertEquals("user.savedTlCleared",
                users.updateProfile(adminId, personId, "QUALITY", "DAY", Collections.singletonList(1L), sv).getKey());
        assertTrue(users.lineIds(personId).isEmpty());
        assertNull(users.user(personId).getSupervisor());
        // Lines or a supervisor for someone who is not a TL: refused, nothing saved (not a silent "Saved").
        assertEquals("user.linesTlOnly",
                keyOf(() -> users.updateProfile(adminId, personId, "SV", "NIGHT", Collections.singletonList(1L), null)));
        assertEquals("user.linesTlOnly", keyOf(() -> users.updateProfile(adminId, personId, "QUALITY", "DAY", NONE, sv)));
        assertEquals("QUALITY", users.user(personId).getRole());
        assertEquals("DAY", users.user(personId).getShiftCode());
    }

    @Test
    void teamLeaderWithLinesNeedsAShift() {
        assertEquals("user.tlNeedsShift",
                keyOfQuiet(() -> users.updateProfile(adminId, personId, "TL", null, Collections.singletonList(1L), null)));
    }

    @Test
    void oneActiveTeamLeaderPerLinePerShift() throws Exception {
        long other = TestData.employee(ds, "2009", "OPERATOR", "ACTIVE", null);
        users.updateProfile(adminId, other, "TL", "DAY", Collections.singletonList(1L), null);
        assertEquals("user.lineTaken",
                keyOf(() -> users.updateProfile(adminId, personId, "TL", "DAY", Collections.singletonList(1L), null)));
        // Same line on the other shift is fine.
        users.updateProfile(adminId, personId, "TL", "NIGHT", Collections.singletonList(1L), null);
        // Moving to the shift where the line is taken is refused too.
        assertEquals("user.lineTaken",
                keyOf(() -> users.updateProfile(adminId, personId, "TL", "DAY", Collections.singletonList(1L), null)));
        // Once the first TL has left, the line can be given to someone else.
        TestData.exec(ds, "UPDATE hr_common.employee SET status = 'TERMINATED' WHERE employee_id = ?", other);
        users.updateProfile(adminId, personId, "TL", "DAY", Collections.singletonList(1L), null);
    }

    @Test
    void reportsToMustBeAnActiveSupervisor() throws Exception {
        long quality = TestData.employee(ds, "3002", "QUALITY", "ACTIVE", null);
        long goneSv = TestData.employee(ds, "3003", "SV", "TERMINATED", null);
        assertEquals("error.invalidInput", keyOf(() -> users.updateProfile(adminId, personId, "TL", null, NONE, quality)));
        assertEquals("error.invalidInput", keyOf(() -> users.updateProfile(adminId, personId, "TL", null, NONE, goneSv)));
        assertEquals("error.invalidInput", keyOf(() -> users.updateProfile(adminId, personId, "TL", null, NONE, personId)));

        // A supervisor who leaves later stays on the TL until ADMIN picks another.
        long sv = TestData.employee(ds, "3004", "SV", "ACTIVE", null);
        users.updateProfile(adminId, personId, "TL", "DAY", NONE, sv);
        TestData.exec(ds, "UPDATE hr_common.employee SET status = 'TERMINATED' WHERE employee_id = ?", sv);
        users.updateProfile(adminId, personId, "TL", "NIGHT", NONE, sv);
        assertTrue(!users.user(personId).getSupervisor().isValid());
    }

    @Test
    void supervisorWithATeamKeepsTheRole() throws Exception {
        long sv = TestData.employee(ds, "3001", "SV", "ACTIVE", null);
        users.updateProfile(adminId, personId, "TL", "DAY", NONE, sv);
        assertEquals("user.svHasTeam", keyOf(() -> users.updateProfile(adminId, sv, "QUALITY", null, NONE, null)));
        users.updateProfile(adminId, personId, "TL", "DAY", NONE, null);
        users.updateProfile(adminId, sv, "QUALITY", null, NONE, null);
    }

    @Test
    void becomingAnOperatorRemovesThePassword() throws Exception {
        users.updateProfile(adminId, personId, "TL", null, NONE, null);
        users.setPassword(adminId, personId, PW, PW);
        users.updateProfile(adminId, personId, "OPERATOR", null, NONE, null);
        assertNull(TestData.one(ds, "SELECT password_hash FROM employee WHERE employee_id = ?", personId));
    }

    @Test
    void nobodyChangesTheirOwnRole() {
        UserException e = assertThrows(UserException.class,
                () -> users.updateProfile(adminId, adminId, "TL", null, NONE, null));
        assertEquals("user.ownRole", e.getMsg().getKey());
    }

    @Test
    void unknownShiftOrLineIsRefused() {
        assertThrows(UserException.class,
                () -> users.updateProfile(adminId, personId, "TL", "NOPE", NONE, null));
        assertThrows(UserException.class,
                () -> users.updateProfile(adminId, personId, "TL", "DAY", Collections.singletonList(99L), null));
        assertThrows(UserException.class,
                () -> users.updateProfile(adminId, personId, "BOSS", null, NONE, null));
    }

    @Test
    void passwordRules() throws Exception {
        users.updateProfile(adminId, personId, "SV", null, NONE, null);
        assertEquals("password.mismatch", keyOf(() -> users.setPassword(adminId, personId, PW, PW + "x")));
        assertEquals("password.tooShort", keyOf(() -> users.setPassword(adminId, personId, "short", "short")));

        long operator = TestData.employee(ds, "2002", "OPERATOR", "ACTIVE", null);
        assertEquals("user.operatorNoPassword", keyOf(() -> users.setPassword(adminId, operator, PW, PW)));
        long gone = TestData.employee(ds, "2003", "SV", "TERMINATED", null);
        assertEquals("user.terminatedNoPassword", keyOf(() -> users.setPassword(adminId, gone, PW, PW)));
    }

    @Test
    void passwordSetByAdminLetsThePersonSignInAndChangeIt() throws Exception {
        users.updateProfile(adminId, personId, "SV", null, NONE, null);
        users.setPassword(adminId, personId, PW, PW);
        AuthService auth = new AuthService(ds);
        assertEquals(Outcome.OK, auth.signIn("2001", PW, null).getOutcome());

        assertEquals("password.currentWrong",
                keyOf(() -> users.changeOwnPassword(personId, "not it at all", "a brand new password", "a brand new password")));
        users.changeOwnPassword(personId, PW, "a brand new password", "a brand new password");
        assertEquals(Outcome.FAILED, auth.signIn("2001", PW, null).getOutcome());
        assertEquals(Outcome.OK, auth.signIn("2001", "a brand new password", null).getOutcome());
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'PASSWORD_CHANGE'"));
    }

    @Test
    void commandLineToolCreatesTheFirstAdmin() throws Exception {
        try (Connection c = ds.getConnection()) {
            users.setPasswordFromTool(c, "2001", PW, "ADMIN");
        }
        assertEquals("ADMIN", TestData.one(ds, "SELECT role_code FROM employee WHERE employee_id = ?", personId));
        assertEquals(Outcome.OK, new AuthService(ds).signIn("2001", PW, null).getOutcome());
        try (Connection c = ds.getConnection()) {
            assertThrows(UserException.class, () -> users.setPasswordFromTool(c, "nobody", PW, "ADMIN"));
            assertThrows(UserException.class, () -> users.setPasswordFromTool(c, "2001", PW, "OPERATOR"));
        }
    }

    private interface Action {
        void run() throws Exception;
    }

    private static String keyOfQuiet(Action action) {
        try {
            return keyOf(action);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static String keyOf(Action action) throws Exception {
        try {
            action.run();
        } catch (UserException e) {
            return e.getMsg().getKey();
        }
        return "(no error)";
    }
}
