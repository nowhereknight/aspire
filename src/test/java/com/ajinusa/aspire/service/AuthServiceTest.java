package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestClock;
import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.SignInResult.Outcome;
import com.ajinusa.aspire.util.PasswordHasher;

/** Sign-in rules: who may sign in, the messages, and the cooldown (CLAUDE.md "Hard security rules"). */
class AuthServiceTest {

    private static final String PASSWORD = "correct horse battery";
    private static String hash;

    private DataSource ds;
    private TestClock clock;
    private AuthService auth;
    private long adminId;
    private long tlId;

    @BeforeAll
    static void hashOnce() {
        hash = PasswordHasher.hash(PASSWORD); // bcrypt is slow on purpose; hash once for all tests
    }

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        clock = new TestClock(Instant.parse("2026-11-20T14:00:00Z"));
        auth = new AuthService(ds, clock);
        adminId = TestData.employee(ds, "1001", "ADMIN", "ACTIVE", hash);
        TestData.employee(ds, "1002", "SV", "TERMINATED", hash);
        TestData.employee(ds, "1003", "OPERATOR", "ACTIVE", hash);
        TestData.employee(ds, "1004", "QUALITY", "ACTIVE", null);
        tlId = TestData.employee(ds, "1005", "TL", "ACTIVE", hash);
    }

    // ---- who may sign in

    @Test
    void rightPasswordSignsIn() throws Exception {
        assertEquals(Outcome.OK, auth.signIn("1001", PASSWORD, "10.0.0.1").getOutcome());
        assertEquals(adminId, (long) auth.signIn(" 1001 ", PASSWORD, null).getEmployeeId());
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LOGIN_OK' AND actor_id = ?", adminId));
    }

    @Test
    void wrongPasswordUnknownIdOperatorAndNoPasswordAllGetTheSameFailure() throws Exception {
        assertEquals(Outcome.FAILED, auth.signIn("1001", "wrong password!!", null).getOutcome());
        assertEquals(Outcome.FAILED, auth.signIn("9999", PASSWORD, null).getOutcome());
        assertEquals(Outcome.FAILED, auth.signIn("1003", PASSWORD, null).getOutcome()); // operator
        assertEquals(Outcome.FAILED, auth.signIn("1004", PASSWORD, null).getOutcome()); // no password set
        assertEquals(Outcome.FAILED, auth.signIn("", PASSWORD, null).getOutcome());
        assertEquals(Outcome.FAILED, auth.signIn(null, null, null).getOutcome());
        assertEquals(6, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LOGIN_FAIL'"));
        // Failed sign-ins have no actor; the password never appears in the log.
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LOGIN_FAIL' AND actor_id IS NOT NULL"));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE details LIKE ?", "%" + PASSWORD + "%"));
    }

    @Test
    void terminatedWithRightPasswordIsToldNoAccess() throws Exception {
        assertEquals(Outcome.INACTIVE, auth.signIn("1002", PASSWORD, null).getOutcome());
        // ...but a wrong password for a terminated ID gets the generic message.
        assertEquals(Outcome.FAILED, auth.signIn("1002", "wrong password!!", null).getOutcome());
    }

    // ---- "Remember me" (owner, 2026-12-21: one day)

    @Test
    void rememberedTokenSignsInForOneDayOnly() throws Exception {
        String token = auth.remember(tlId);
        // Only the hash is stored, never the token itself.
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM remember_token WHERE token_hash = ?", token));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM remember_token WHERE token_hash = ?", AuthService.hash(token)));

        assertEquals(tlId, (long) auth.signInRemembered(token, "10.0.0.1"));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LOGIN_REMEMBERED' AND actor_id = ?", tlId));
        assertNull(auth.signInRemembered("made-up-token", null));

        clock.advance(Duration.ofHours(24).plusSeconds(1));
        assertNull(auth.signInRemembered(token, null)); // a day later it no longer works
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM remember_token")); // and is forgotten
    }

    @Test
    void signOutPasswordChangeAndTerminationEndRememberedSignIns() throws Exception {
        String a = auth.remember(tlId);
        auth.forget(a); // sign-out
        assertNull(auth.signInRemembered(a, null));

        String b = auth.remember(tlId);
        try (java.sql.Connection conn = ds.getConnection()) {
            new com.ajinusa.aspire.dao.EmployeeDao().setPasswordHash(conn, tlId, hash); // password set again
        }
        assertNull(auth.signInRemembered(b, null));

        String c = auth.remember(tlId);
        TestData.exec(ds, "UPDATE hr_common.employee SET status = 'TERMINATED' WHERE employee_id = ?", tlId);
        assertNull(auth.signInRemembered(c, null));
    }

    // ---- cooldown

    @Test
    void fiveFailuresStartAFifteenMinuteCooldown() throws Exception {
        failTimes("1001", 5);
        assertEquals(Outcome.COOLDOWN, auth.signIn("1001", PASSWORD, null).getOutcome()); // even the right password
        assertEquals(15, auth.signIn("1001", PASSWORD, null).getWaitMinutes());

        clock.advance(Duration.ofMinutes(14));
        assertEquals(1, auth.signIn("1001", PASSWORD, null).getWaitMinutes());

        clock.advance(Duration.ofMinutes(1).plusSeconds(1));
        assertEquals(Outcome.OK, auth.signIn("1001", PASSWORD, null).getOutcome());
    }

    @Test
    void attemptsDuringCooldownDoNotExtendIt() throws Exception {
        failTimes("1001", 5);
        clock.advance(Duration.ofMinutes(10));
        auth.signIn("1001", "wrong password!!", null); // refused without checking: not a new failure
        clock.advance(Duration.ofMinutes(5).plusSeconds(1));
        assertEquals(Outcome.OK, auth.signIn("1001", PASSWORD, null).getOutcome());
    }

    @Test
    void fourFailuresAreNotEnough() throws Exception {
        failTimes("1001", 4);
        assertEquals(Outcome.OK, auth.signIn("1001", PASSWORD, null).getOutcome());
    }

    @Test
    void failuresSpreadOverMoreThanFifteenMinutesDoNotBlock() throws Exception {
        for (int i = 0; i < 5; i++) {
            auth.signIn("1001", "wrong password!!", null);
            clock.advance(Duration.ofMinutes(4)); // 5 failures over 16 minutes
        }
        assertEquals(Outcome.OK, auth.signIn("1001", PASSWORD, null).getOutcome());
    }

    @Test
    void successfulSignInStartsTheCountAgain() throws Exception {
        failTimes("1001", 4);
        assertEquals(Outcome.OK, auth.signIn("1001", PASSWORD, null).getOutcome());
        failTimes("1001", 4);
        assertEquals(Outcome.OK, auth.signIn("1001", PASSWORD, null).getOutcome());
    }

    @Test
    void cooldownIsPerTypedIdIgnoringCase() throws Exception {
        failTimes("ab12", 3);
        failTimes("AB12", 2);
        assertEquals(Outcome.COOLDOWN, auth.signIn("Ab12", PASSWORD, null).getOutcome());
        // Another ID is not affected.
        assertEquals(Outcome.OK, auth.signIn("1001", PASSWORD, null).getOutcome());
    }

    @Test
    void longTypedIdIsCutToTwentyCharactersInTheLog() throws Exception {
        String longId = "12345678901234567890123456789";
        assertEquals(Outcome.FAILED, auth.signIn(longId, PASSWORD, null).getOutcome());
        assertEquals("12345678901234567890",
                TestData.one(ds, "SELECT typed_id FROM audit_log WHERE action = 'LOGIN_FAIL'"));
    }

    // ---- re-check on every request

    @Test
    void loadUserOnlyReturnsPeopleWhoMayStillSignIn() throws Exception {
        assertNotNull(auth.loadUser(adminId));
        assertNull(auth.loadUser(null));
        assertNull(auth.loadUser(99999L));

        TestData.exec(ds, "INSERT INTO line (line_id, line_code, name) VALUES (7, 'L7', 'Line 7')");
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, 7)", tlId);
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = 'DAY' WHERE employee_id = ?", tlId);
        CurrentUser tl = auth.loadUser(tlId);
        assertTrue(tl.isTl());
        assertTrue(tl.getLineIds().contains(7L));

        // Terminated after signing in: the next request finds nobody.
        TestData.exec(ds, "UPDATE hr_common.employee SET status = 'TERMINATED' WHERE employee_id = ?", tlId);
        assertNull(auth.loadUser(tlId));
    }

    // ---- line scope: TL = own lines on own shift; SV = the lines of their areas, per shift

    @Test
    void lineScopeFollowsTheTeamLeadersAndTheAreas() throws Exception {
        TestData.exec(ds, "INSERT INTO line (line_id, line_code, name) VALUES (7, 'L7', 'Line 7')");
        TestData.exec(ds, "INSERT INTO line (line_id, line_code, name) VALUES (8, 'L8', 'Line 8')");
        TestData.exec(ds, "INSERT INTO line (line_id, line_code, name, parent_line_id) VALUES (9, 'L9', 'Line 9 sub', 7)");
        long svId = TestData.employee(ds, "2001", "SV", "ACTIVE", hash);
        long nightTl = TestData.employee(ds, "2002", "TL", "ACTIVE", hash);
        long otherSv = TestData.employee(ds, "2003", "SV", "ACTIVE", hash);
        long otherTl = TestData.employee(ds, "2004", "TL", "ACTIVE", hash);
        long nightSv = TestData.employee(ds, "2005", "SV", "ACTIVE", hash);
        // tlId: line 7 day shift; nightTl: lines 7 and 8 night shift; otherTl: line 8 day shift.
        // Area North (line 7, and sub 9 through it): svId day, nightSv night.
        // Area South (line 8): otherSv day, nightSv night.
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = 'DAY' WHERE employee_id = ?", tlId);
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = 'NIGHT' WHERE employee_id = ?", nightTl);
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = 'DAY' WHERE employee_id = ?", otherTl);
        TestData.area(ds, "North", "DAY", svId, 7);
        TestData.area(ds, "North", "NIGHT", nightSv);
        TestData.area(ds, "South", "DAY", otherSv, 8);
        TestData.area(ds, "South", "NIGHT", nightSv);
        // "Reports to" is the org chart only: it gives no lines.
        TestData.exec(ds, "UPDATE aspire_employee SET supervisor_id = ? WHERE employee_id = ?", otherSv, tlId);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, 7)", tlId);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, 7)", nightTl);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, 8)", nightTl);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, 8)", otherTl);

        CurrentUser tl = auth.loadUser(tlId);
        assertTrue(tl.leads(7, "DAY"));
        assertTrue(!tl.leads(7, "NIGHT"));
        assertTrue(!tl.leadsLine(8));

        CurrentUser sv = auth.loadUser(svId);
        assertTrue(sv.leads(7, "DAY") && !sv.leads(7, "NIGHT"));
        assertTrue(auth.loadUser(nightSv).leads(7, "NIGHT") && auth.loadUser(nightSv).leads(8, "NIGHT"));
        assertTrue(sv.leads(9, "DAY"));        // subline with no area of its own: follows line 7
        assertTrue(!sv.leads(8, "DAY"));       // South on days is otherSv's
        CurrentUser other = auth.loadUser(otherSv);
        assertTrue(other.leads(8, "DAY") && !other.leadsLine(7));

        // Certifications: only the TL/SV of the worker's own shift; no shift on record = either shift.
        assertTrue(tl.coversWorker(7, "DAY"));
        assertTrue(!tl.coversWorker(7, "NIGHT"));
        assertTrue(tl.coversWorker(7, null));
        assertTrue(!tl.coversWorker(8, null));
        assertTrue(!other.coversWorker(8, "NIGHT"));

        // A subline placed in another area belongs to that area's supervisor.
        TestData.exec(ds, "UPDATE line SET area_id = (SELECT area_id FROM area WHERE name = 'South') WHERE line_id = 9");
        assertTrue(auth.loadUser(otherSv).leads(9, "DAY"));
        assertTrue(!auth.loadUser(svId).leads(9, "DAY"));

        // A new supervisor for an area on a shift moves those lines with no other change.
        TestData.area(ds, "South", "DAY", svId);
        assertTrue(!auth.loadUser(otherSv).leads(8, "DAY"));
        assertTrue(auth.loadUser(svId).leads(8, "DAY"));

        // A supervisor now on another shift (e.g. moved by the ADP import) no longer
        // manages their areas on the old shift until ADMIN picks them again.
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = 'NIGHT' WHERE employee_id = ?", svId);
        assertTrue(auth.loadUser(svId).getLineIds().isEmpty());

        // Other roles have no line scope.
        assertTrue(auth.loadUser(adminId).getLineIds().isEmpty());
    }

    private void failTimes(String id, int times) throws Exception {
        for (int i = 0; i < times; i++) {
            assertEquals(Outcome.FAILED, auth.signIn(id, "wrong password!!", null).getOutcome());
            clock.advance(Duration.ofSeconds(10));
        }
    }
}
