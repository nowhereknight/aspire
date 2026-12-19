package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestClock;
import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.Warning;
import com.ajinusa.aspire.util.UserException;

/**
 * Warnings (owner, 2026-12-05): an SV issues disciplinary / negligence warnings on a fixed
 * ladder (verbal, 1st, 2nd, 3rd, termination); attendance warnings come from HR's CSV and have
 * their own ladder; warnings count for WARNING_COUNT_MONTHS. Serving = the worker signs (agrees
 * or not) or refuses with a reason, and the SV signs.
 */
class WarningServiceTest {

    private DataSource ds;
    private TestClock clock;
    private WarningService warnings;
    private CertificationService certs;
    private long admin;
    private long hr;
    private long svDay;
    private long svNight;
    private long tl;
    private long quality;
    private long w1;
    private long w2;
    private long nightWorker;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        clock = new TestClock(LocalDateTime.of(2026, 12, 5, 9, 0).atZone(ZoneId.systemDefault()).toInstant());
        warnings = new WarningService(ds, clock);
        certs = new CertificationService(ds, clock);
        admin = person("1000", "ADMIN", null);
        hr = person("1100", "HR", null);
        svDay = person("2001", "SV", "DAY");
        svNight = person("2002", "SV", "NIGHT");
        tl = person("2003", "TL", "DAY");
        quality = person("2005", "QUALITY", null);
        w1 = person("3001", "OPERATOR", "DAY");
        w2 = person("3002", "OPERATOR", null);
        nightWorker = person("3003", "OPERATOR", "NIGHT");
    }

    private long person(String associateId, String role, String shift) throws Exception {
        long id = TestData.employee(ds, associateId, role, "ACTIVE", null);
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = ? WHERE employee_id = ?", shift, id);
        return id;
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

    private WarningService.Request request(long employee, String kind, LocalDate incident) {
        WarningService.Request r = new WarningService.Request();
        r.pickId = employee;
        r.kind = kind;
        r.incidentDate = incident;
        r.reason = "Left the station without telling the team leader.";
        r.plan = "Tell the team leader before leaving the station.";
        return r;
    }

    /** Serves a warning (worker refuses, SV signs), so the person can get the next one. */
    private long served(long warningId) throws Exception {
        WarningService.Serve s = new WarningService.Serve();
        s.plan = "Plan.";
        s.refused = true;
        s.refusalReason = "Did not want to sign.";
        s.svSignatureId = certs.saveSignature(user(svDay), TestData.signature());
        warnings.serve(user(svDay), warningId, s);
        return warningId;
    }

    private String level(long warningId) throws Exception {
        return TestData.one(ds, "SELECT level_code FROM warning WHERE warning_id = ?", warningId);
    }

    @Test
    void theLadderIsFixedAndCountsOnlyRecentWarningsOfItsOwnKind() throws Exception {
        LocalDate d = LocalDate.of(2026, 12, 1);
        // (Each is served before the next: no new warning while one waits to be served.)
        assertEquals("VERBAL", level(served(warnings.issue(user(svDay), request(w1, Warning.DISCIPLINARY, d)))));
        // Disciplinary and negligence share one ladder.
        assertEquals("FIRST", level(served(warnings.issue(user(svDay), request(w1, Warning.NEGLIGENCE, d)))));
        assertEquals("SECOND", level(served(warnings.issue(user(svDay), request(w1, Warning.DISCIPLINARY, d)))));
        assertEquals("THIRD", level(served(warnings.issue(user(svDay), request(w1, Warning.DISCIPLINARY, d)))));
        long t = warnings.issue(user(svDay), request(w1, Warning.DISCIPLINARY, d));
        assertEquals("TERMINATION", level(t));
        assertEquals("TERMINATION", warnings.nextLevel(w1, Warning.DISCIPLINARY, d)); // stays there
        // Attendance has its own ladder.
        assertEquals("VERBAL", warnings.nextLevel(w1, Warning.ATTENDANCE, d));
        // Another person starts at the bottom.
        assertEquals("VERBAL", warnings.nextLevel(w2, Warning.DISCIPLINARY, d));

        // Only warnings of the last WARNING_COUNT_MONTHS (12) count.
        assertEquals("VERBAL", warnings.nextLevel(w1, Warning.DISCIPLINARY, d.plusMonths(13)));
        TestData.exec(ds, "UPDATE app_setting SET setting_value = '24' WHERE setting_key = 'WARNING_COUNT_MONTHS'");
        assertEquals("TERMINATION", warnings.nextLevel(w1, Warning.DISCIPLINARY, d.plusMonths(13)));

        // A cancelled warning does not count.
        long other = warnings.issue(user(svDay), request(w2, Warning.DISCIPLINARY, d));
        assertEquals("warning.cancelNoteRequired", keyOf(() -> warnings.cancel(user(hr), other, " ")));
        assertEquals("warning.notAllowed", keyOf(() -> warnings.cancel(user(svDay), other, "Wrong person")));
        warnings.cancel(user(hr), other, "Wrong person");
        assertEquals("VERBAL", warnings.nextLevel(w2, Warning.DISCIPLINARY, d));
        assertEquals("cert.changed", keyOf(() -> warnings.cancel(user(admin), other, "Again")));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'WARNING_CANCEL'"));
    }

    @Test
    void onlySupervisorsIssueToTeamMembersOfTheirShift() throws Exception {
        LocalDate d = LocalDate.of(2026, 12, 1);
        assertEquals("warning.notAllowed", keyOf(() -> warnings.issue(user(tl), request(w1, Warning.DISCIPLINARY, d))));
        assertEquals("warning.notAllowed", keyOf(() -> warnings.issue(user(hr), request(w1, Warning.DISCIPLINARY, d))));
        assertEquals("warning.otherShift",
                keyOf(() -> warnings.issue(user(svDay), request(nightWorker, Warning.DISCIPLINARY, d))));
        assertEquals("warning.self", keyOf(() -> warnings.issue(user(svDay), request(svDay, Warning.DISCIPLINARY, d))));
        assertEquals("warning.onlyTeamMembers",
                keyOf(() -> warnings.issue(user(svDay), request(quality, Warning.DISCIPLINARY, d))));
        // Attendance warnings come from HR's file only.
        assertEquals("warning.pickKind", keyOf(() -> warnings.issue(user(svDay), request(w1, Warning.ATTENDANCE, d))));
        assertEquals("warning.badDate",
                keyOf(() -> warnings.issue(user(svDay), request(w1, Warning.DISCIPLINARY, d.plusDays(10)))));
        WarningService.Request noPlan = request(w1, Warning.DISCIPLINARY, d);
        noPlan.plan = "  ";
        assertEquals("warning.planRequired", keyOf(() -> warnings.issue(user(svDay), noPlan)));
        // A TL of the shift, and a person with no shift on record: fine.
        warnings.issue(user(svDay), request(tl, Warning.NEGLIGENCE, d));
        long id = warnings.issue(user(svDay), request(w2, Warning.DISCIPLINARY, d));

        // Who sees: the SV their shift's people (and no-shift people), HR and ADMIN everyone,
        // nobody else.
        assertEquals(2, warnings.list(user(svDay)).size());
        assertEquals(1, warnings.list(user(svNight)).size()); // w2 has no shift
        assertEquals(2, warnings.list(user(hr)).size());
        assertEquals(2, warnings.list(user(admin)).size());
        assertEquals("warning.notAllowed", keyOf(() -> warnings.list(user(tl))));
        assertEquals("warning.notAllowed", keyOf(() -> warnings.find(user(quality), id)));
        assertEquals(2, warnings.toServeCount(user(svDay)));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'WARNING_ADD' AND entity_id = ?", w2));
    }

    @Test
    void aWarningNotServedYetCanBeEditedOrDeleted() throws Exception {
        LocalDate d = LocalDate.of(2026, 12, 1);
        served(warnings.issue(user(svDay), request(w1, Warning.DISCIPLINARY, d)));
        long second = warnings.issue(user(svDay), request(w1, Warning.DISCIPLINARY, d));
        assertEquals("FIRST", level(second));
        assertTrue(warnings.find(user(svDay), second).isCanChange());
        assertEquals("warning.notAllowed", keyOf(() -> warnings.delete(user(svNight), second))); // a day person's

        // Edit: the level is worked out again, leaving this warning itself out (still FIRST, not SECOND).
        WarningService.Request r = request(w1, Warning.NEGLIGENCE, LocalDate.of(2026, 12, 2));
        r.reason = "Did not wear safety glasses.";
        warnings.update(user(svDay), second, r);
        Warning w = warnings.find(user(hr), second);
        assertEquals(Warning.NEGLIGENCE, w.getKind());
        assertEquals("FIRST", w.getLevelCode());
        assertEquals("Did not wear safety glasses.", w.getReason());
        r.reason = " ";
        assertEquals("warning.reasonRequired", keyOf(() -> warnings.update(user(svDay), second, r)));
        assertEquals("warning.notAllowed", keyOf(() -> warnings.update(user(tl), second, request(w1, Warning.NEGLIGENCE, d))));

        // Delete it: the ladder no longer counts it (the next one is FIRST again).
        warnings.delete(user(hr), second);
        assertEquals("0", TestData.one(ds, "SELECT COUNT(*) FROM warning WHERE warning_id = ?", second));
        assertEquals("1", TestData.one(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'WARNING_DELETE'"));
        assertEquals("1", TestData.one(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'WARNING_UPDATE'"));
        long third = served(warnings.issue(user(svDay), request(w1, Warning.DISCIPLINARY, d)));
        assertEquals("FIRST", level(third));

        // Served: no more edits or deletes.
        assertTrue(!warnings.find(user(hr), third).isCanChange());
        assertEquals("warning.servedNoChange", keyOf(() -> warnings.delete(user(admin), third)));
        assertEquals("warning.servedNoChange", keyOf(() -> warnings.update(user(svDay), third, request(w1, Warning.NEGLIGENCE, d))));
    }

    @Test
    void noNewWarningWhileOneWaitsAndWarningsAreServedInOrder() throws Exception {
        LocalDate d = LocalDate.of(2026, 12, 1);
        long first = warnings.issue(user(svDay), request(w1, Warning.DISCIPLINARY, d));
        // Owner, 2026-12-07: a new one is refused while the first waits to be served.
        assertEquals("warning.previousNotServed", keyOf(() -> warnings.issue(user(svDay), request(w1, Warning.NEGLIGENCE, d))));
        // HR's file can still add one (attendance); it is served only after the first.
        TestData.exec(ds, "INSERT INTO warning (employee_id, kind, level_code, incident_date, reason, status, source, "
                + "created_at) VALUES (?, 'ATTENDANCE', 'VERBAL', ?, 'Late', 'TO_SERVE', 'HR_IMPORT', CURRENT_TIMESTAMP)",
                w1, java.sql.Date.valueOf(d));
        long second = Long.parseLong(TestData.one(ds, "SELECT MAX(warning_id) FROM warning"));
        Warning w = warnings.find(user(svDay), second);
        assertEquals(Long.valueOf(first), w.getOlderToServeId());
        assertTrue(!w.isCanServe());
        WarningService.Serve s = new WarningService.Serve();
        s.plan = "Plan.";
        s.refused = true;
        s.refusalReason = "Did not want to sign.";
        s.svSignatureId = certs.saveSignature(user(svDay), TestData.signature());
        assertEquals("warning.servePreviousFirst", keyOf(() -> warnings.serve(user(svDay), second, s)));
        // Once the first is dealt with (here cancelled), the second can be served.
        warnings.cancel(user(hr), first, "Entered twice.");
        assertNull(warnings.find(user(svDay), second).getOlderToServeId());
        warnings.serve(user(svDay), second, s);
        assertTrue(warnings.find(user(hr), second).isServed());
        // Nothing waits any more: a new one can be added.
        warnings.issue(user(svDay), request(w1, Warning.NEGLIGENCE, d));
    }

    @Test
    void servingNeedsTheWorkersSignatureOrAReasonAndTheSupervisorsSignature() throws Exception {
        LocalDate d = LocalDate.of(2026, 12, 1);
        long id = warnings.issue(user(svDay), request(w1, Warning.DISCIPLINARY, d));
        long svSig = certs.saveSignature(user(svDay), TestData.signature());

        WarningService.Serve s = new WarningService.Serve();
        s.plan = "Tell the team leader before leaving the station.";
        s.svSignatureId = svSig;
        assertEquals("warning.pickAgree", keyOf(() -> warnings.serve(user(svDay), id, s)));
        s.agrees = "N";
        assertEquals("warning.workerSignRequired", keyOf(() -> warnings.serve(user(svDay), id, s)));
        s.workerSignature = TestData.signature();
        s.svSignatureId = null;
        assertEquals("cert.signRequired", keyOf(() -> warnings.serve(user(svDay), id, s)));
        s.svSignatureId = certs.saveSignature(user(svNight), TestData.signature()); // someone else's
        assertEquals("cert.signatureBad", keyOf(() -> warnings.serve(user(svDay), id, s)));
        assertEquals("warning.notAllowed", keyOf(() -> warnings.serve(user(hr), id, s)));
        s.svSignatureId = svSig;
        s.comment = "I was called to the office.";
        warnings.serve(user(svDay), id, s);

        Warning w = warnings.find(user(hr), id);
        assertTrue(w.isServed());
        assertEquals("N", w.getWorkerAgrees());
        assertNotNull(warnings.workerSignature(user(hr), id));
        assertEquals("cert.changed", keyOf(() -> warnings.serve(user(svDay), id, s))); // served once

        // Refusing to sign: a reason is needed, then no worker signature is kept.
        long id2 = warnings.issue(user(svDay), request(w1, Warning.NEGLIGENCE, d)); // the first is served
        WarningService.Serve r = new WarningService.Serve();
        r.plan = "Check the parts at the start of the shift.";
        r.refused = true;
        r.svSignatureId = svSig;
        assertEquals("warning.refusalReasonRequired", keyOf(() -> warnings.serve(user(svDay), id2, r)));
        r.refusalReason = "Says it was not their fault.";
        warnings.serve(user(svDay), id2, r);
        Warning w2row = warnings.find(user(svDay), id2);
        assertTrue(w2row.isWorkerRefused());
        assertNull(warnings.workerSignature(user(svDay), id2));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'WARNING_SERVE'"));
    }

    @Test
    void hrsFileMakesOneAttendanceWarningPerRowOnce() throws Exception {
        WarningImportService imports = new WarningImportService(ds, clock);
        String csv = "Associate ID,Payroll Name,Incident Date,Type,Description\n"
                + "3001,\"Doe, John\",11/20/2026,Tardy,Clocked in 7:10\n"
                + "3001,\"Doe, John\",2026-11-25,Absence,No call no show\n"
                + "9999,\"Nobody, X\",2026-11-25,Absence,\n"
                + "3002,\"Roe, Ann\",bad date,Tardy,\n";
        WarningImportService.Result r = imports.importCsv(new StringReader(csv), "att.csv", hr);
        assertEquals("PARTIAL", r.getStatus());
        assertEquals(2, r.getCreated());
        assertEquals(2, r.getSkipped()); // unknown ID, bad date
        // Oldest first: the tardy is verbal, the absence the 1st written warning.
        assertEquals("VERBAL", TestData.one(ds, "SELECT level_code FROM warning WHERE incident_date = DATE '2026-11-20'"));
        assertEquals("FIRST", TestData.one(ds, "SELECT level_code FROM warning WHERE incident_date = DATE '2026-11-25'"));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM warning WHERE kind = 'ATTENDANCE' AND status = 'TO_SERVE' "
                + "AND source = 'HR_IMPORT'"));
        // The SV of the day shift serves them; their own disciplinary ladder is untouched.
        assertEquals(2, warnings.toServeCount(user(svDay)));
        assertEquals("VERBAL", warnings.nextLevel(w1, Warning.DISCIPLINARY, LocalDate.of(2026, 12, 1)));

        // The same file again creates nothing.
        WarningImportService.Result again = imports.importCsv(new StringReader(csv), "att.csv", hr);
        assertEquals(0, again.getCreated());
        assertEquals(2, again.getAlreadyHad());
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM warning"));

        // A file without the needed columns is refused.
        assertEquals("FAILED", imports.importCsv(new StringReader("Name,When\nx,y\n"), "x.csv", hr).getStatus());
        // The sample lists active operators in the expected columns.
        String sample = imports.sampleCsv();
        assertTrue(sample.startsWith("Associate ID,Payroll Name,Incident Date,Type,Description"));
        assertTrue(sample.contains("3001"));
    }
}
