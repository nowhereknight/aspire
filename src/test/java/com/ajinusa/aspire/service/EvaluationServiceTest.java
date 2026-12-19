package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestClock;
import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.Questionnaire;
import com.ajinusa.aspire.util.UserException;

/**
 * End-of-shift questionnaires for new employees (hired within NEW_EMPLOYEE_DAYS and
 * not yet U/O on the section): FIRST = ratings + grade (a pending assessment),
 * FOLLOWUP = move up (a pending assessment at the next level) or stay; the roster
 * cannot be confirmed while any is open (ADMIN may).
 *
 * Plant: L1 with S1 (stations ST1, ST2) and S2. tlDay leads L1 on DAY, reports to sv.
 * newbie hired 10 days before DAY1; veteran hired long ago; newU new but already U on S1.
 */
class EvaluationServiceTest {

    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 23);
    private static final List<String> GOOD = Arrays.asList("GOOD", "GOOD", "OK", "NEEDS_WORK");

    private DataSource ds;
    private TestClock clock;
    private RosterService rosters;
    private EvaluationService evals;
    private CertificationService certs;
    private long admin;
    private long sv;
    private long tlDay;
    private long quality;
    private long newbie;
    private long veteran;
    private long newU;
    private long l1;
    private long s1;
    private long s2;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        clock = new TestClock(Instant.parse("2026-11-23T14:00:00Z"));
        rosters = new RosterService(ds, clock);
        evals = new EvaluationService(ds, clock);
        certs = new CertificationService(ds, clock);
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,S1,Section 1,ST1,Station 1\n"
                + "L1,Line 1,S1,Section 1,ST2,Station 2\n"
                + "L1,Line 1,S2,Section 2,,\n"), "p.csv", admin, "UPLOAD");
        l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");
        s1 = id("SELECT section_id FROM section WHERE section_code = 'S1'");
        s2 = id("SELECT section_id FROM section WHERE section_code = 'S2'");
        sv = person("2001", "SV", null, null);
        tlDay = person("2002", "TL", "DAY", null);
        quality = person("2003", "QUALITY", null, null);
        newbie = person("3001", "OPERATOR", "DAY", DAY1.minusDays(10));
        veteran = person("3002", "OPERATOR", "DAY", DAY1.minusDays(400));
        newU = person("3003", "OPERATOR", "DAY", DAY1.minusDays(5));
        TestData.area(ds, "A", "DAY", sv, l1);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlDay, l1);
        TestData.exec(ds, "INSERT INTO certification (employee_id, section_id, level_code, status, assessed_by, "
                + "approved_on, expires_on, decided_by) VALUES (?, ?, 'U', 'ACTIVE', ?, ?, ?, ?)",
                newU, s1, tlDay, Date.valueOf(DAY1.minusDays(1)), Date.valueOf(DAY1.plusYears(1)), sv);
    }

    private long person(String associateId, String role, String shift, LocalDate hired) throws Exception {
        long id = TestData.employee(ds, associateId, role, "ACTIVE", null);
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = ? WHERE employee_id = ?", shift, id);
        TestData.exec(ds, "UPDATE hr_common.employee SET hire_date = ? WHERE employee_id = ?",
                hired == null ? null : Date.valueOf(hired), id);
        return id;
    }

    private long id(String sql, Object... params) throws Exception {
        return Long.parseLong(TestData.one(ds, sql, params));
    }

    private CurrentUser user(long employeeId) throws Exception {
        try (Connection c = ds.getConnection()) {
            return new EmployeeDao().loadCurrentUser(c, employeeId);
        }
    }

    private interface Action {
        void run() throws Exception;
    }

    private static String keyOf(Action action) throws Exception {
        try {
            action.run();
        } catch (UserException e) {
            return e.getMsg().getKey();
        }
        return "(no error)";
    }

    /**
     * Confirms the roster; every section needs someone first (owner, 2026-11-30), so the
     * veteran (not new: no questionnaire) is put on S2 if nobody is there.
     */
    private void confirmFilled(long r) throws Exception {
        if (TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ? AND section_id = ?", r, s2) == 0) {
            rosters.add(user(tlDay), r, "3002", null, s2);
        }
        // Nobody may be "Attendance pending" when the line starts (owner, 2026-12-10).
        TestData.present(ds, "roster_id = ? AND employee_id <> ?", r, newbie);
        rosters.confirm(user(tlDay), r);
    }

    /** A roster for that day with newbie on S1. */
    private long rosterWithNewbie(LocalDate day) throws Exception {
        long r = rosters.start(user(tlDay), l1, day, "DAY").getRosterId();
        if (TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ? AND employee_id = ?",
                r, newbie) == 0) {
            rosters.add(user(tlDay), r, "3001", null, s1);
        }
        // Everyone is absent until marked present (owner, 2026-11-30): the TL marks the newbie.
        long a = id("SELECT assignment_id FROM roster_assignment WHERE roster_id = ? AND employee_id = ?", r, newbie);
        if (!"PRESENT".equals(TestData.one(ds, "SELECT attendance FROM roster_assignment WHERE assignment_id = ?", a))) {
            rosters.setAttendance(user(tlDay), a, "PRESENT");
        }
        return r;
    }

    private void approvePending() throws Exception {
        long certId = id("SELECT cert_id FROM certification WHERE employee_id = ? AND status = 'PENDING'", newbie);
        // Both sign (owner, 2026-12-01): the TL signs the questionnaire's assessment, then the SV approves.
        certs.signAsTl(user(tlDay), certId, certs.saveSignature(user(tlDay), TestData.signature()));
        certs.approve(user(sv), certId, null, certs.saveSignature(user(sv), TestData.signature()));
    }

    // ---------------------------------------------------------------- who

    @Test
    void onlyNewEmployeesNotYetQualifiedAndNotAbsentGetOne() throws Exception {
        long r = rosterWithNewbie(DAY1);
        TestData.exec(ds, "UPDATE section SET max_people = 2 WHERE section_id IN (?, ?)", s1, s2);
        rosters.add(user(tlDay), r, "3002", null, s2); // veteran: hired long ago
        rosters.add(user(tlDay), r, "3003", null, s1); // new, but already U on S1
        TestData.present(ds, "roster_id = ?", r);
        long absent = person("3004", "OPERATOR", "DAY", DAY1.minusDays(3));
        rosters.add(user(tlDay), r, "3004", null, s2); // new, but never marked present = absent

        List<Questionnaire> list = evals.forRoster(r);
        assertEquals(1, list.size());
        assertEquals(newbie, list.get(0).getEmployeeId());
        assertTrue(list.get(0).isFirst());

        // The setting decides who is "new".
        TestData.exec(ds, "UPDATE app_setting SET setting_value = '5' WHERE setting_key = 'NEW_EMPLOYEE_DAYS'");
        assertTrue(evals.forRoster(r).isEmpty());
    }

    // ---------------------------------------------------------------- first, follow-up

    @Test
    void firstQuestionnaireRecordsRatingsAndAPendingAssessment() throws Exception {
        long r = rosterWithNewbie(DAY1);
        assertEquals("cert.rateAll", keyOf(() -> evals.answerFirst(user(tlDay), r, newbie, s1,
                Arrays.asList("GOOD", "BAD", "OK", "OK"), "L", null)));
        assertEquals("eval.notAllowed", keyOf(() -> evals.answerFirst(user(quality), r, newbie, s1, GOOD, "L", null)));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM shift_evaluation"));

        evals.answerFirst(user(tlDay), r, newbie, s1, GOOD, "L", "Learning fast");
        assertEquals("L", TestData.one(ds, "SELECT level_code FROM certification WHERE employee_id = ? AND status = 'PENDING'", newbie));
        assertTrue(TestData.one(ds, "SELECT assessment_note FROM certification WHERE employee_id = ?", newbie)
                .startsWith("End-of-shift questionnaire 2026-11-23 DAY: Learning fast"));
        assertEquals("NEEDS_WORK", TestData.one(ds, "SELECT rating_standard FROM shift_evaluation"));
        // The ratings travel with the assessment the supervisor approves.
        assertEquals("NEEDS_WORK", TestData.one(ds, "SELECT rating_standard FROM certification WHERE employee_id = ?", newbie));
        Questionnaire q = evals.forRoster(r).get(0);
        assertTrue(q.isAnswered());
        assertEquals("L", q.getAnsweredLevel());
        assertEquals("eval.alreadyAnswered", keyOf(() -> evals.answerFirst(user(tlDay), r, newbie, s1, GOOD, "L", null)));
    }

    @Test
    void laterShiftsAskToMoveUpOrStay() throws Exception {
        long r1 = rosterWithNewbie(DAY1);
        evals.answerFirst(user(tlDay), r1, newbie, s1, GOOD, "L", null);
        approvePending(); // now certified L
        confirmFilled(r1);

        // Next day (pre-filled from day 1): a follow-up from L.
        long r2 = rosterWithNewbie(DAY1.plusDays(1));
        Questionnaire q = evals.forRoster(r2).get(0);
        assertFalse(q.isFirst());
        assertEquals("L", q.getCurrentLevel());
        assertEquals("U", q.getNextLevel());
        assertEquals("eval.decide", keyOf(() -> evals.answerFollowUp(user(tlDay), r2, newbie, s1, GOOD, "MAYBE", null)));
        // Follow-ups are rated too (owner, 2026-11-30: every assessment is rated).
        assertEquals("cert.rateAll", keyOf(() -> evals.answerFollowUp(user(tlDay), r2, newbie, s1, null, "MOVE_UP", null)));
        evals.answerFollowUp(user(tlDay), r2, newbie, s1, GOOD, "MOVE_UP", "Ready");
        assertEquals("U", TestData.one(ds, "SELECT level_code FROM certification WHERE employee_id = ? AND status = 'PENDING'", newbie));
        assertEquals("NEEDS_WORK", TestData.one(ds, "SELECT rating_standard FROM certification WHERE employee_id = ? AND status = 'PENDING'", newbie));
        confirmFilled(r2);

        // Day 3: U still waiting for the SV, so only "stay" is possible.
        long r3 = rosterWithNewbie(DAY1.plusDays(2));
        Questionnaire q3 = evals.forRoster(r3).get(0);
        assertEquals("U", q3.getPendingLevel());
        assertEquals("eval.pendingWaiting", keyOf(() -> evals.answerFollowUp(user(tlDay), r3, newbie, s1, GOOD, "MOVE_UP", null)));
        evals.answerFollowUp(user(tlDay), r3, newbie, s1, GOOD, "STAY", null);
        assertEquals("STAY", TestData.one(ds, "SELECT decision FROM shift_evaluation WHERE roster_id = ?", r3));
        assertEquals("L", TestData.one(ds, "SELECT level_code FROM shift_evaluation WHERE roster_id = ?", r3));
        confirmFilled(r3);

        // Once U is approved there is nothing more to ask on that section.
        approvePending();
        long r4 = rosterWithNewbie(DAY1.plusDays(3));
        assertTrue(evals.forRoster(r4).isEmpty());
    }

    // ---------------------------------------------------------------- confirming the roster

    @Test
    void rosterIsConfirmedAtTheStartAndQuestionnairesAreAnsweredLater() throws Exception {
        // Owner, 2026-11-30: rosters are confirmed in the first 30 minutes of the shift,
        // so open end-of-shift questionnaires no longer hold up confirming.
        long r = rosterWithNewbie(DAY1);
        confirmFilled(r);
        RosterService.RosterView v = rosters.view(user(tlDay), l1, DAY1, "DAY");
        assertTrue(v.getDay().isConfirmed());
        assertEquals(1, v.getQuestionnaires());
        assertEquals(1, v.getQuestionnairesOpen()); // still flagged until answered
        evals.answerFirst(user(tlDay), r, newbie, s1, GOOD, "I", null);
        assertEquals(0, rosters.view(user(tlDay), l1, DAY1, "DAY").getQuestionnairesOpen());
        assertNull(TestData.one(ds, "SELECT eval_id FROM shift_evaluation WHERE roster_id = ? AND kind = 'FOLLOWUP'", r));
    }
}
