package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestClock;
import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.util.UserException;

/**
 * TL/SV due diligence (Phase 9, owner 2026-12-03).
 *
 * Plant: L1 (S1 critical, S2), subline L1-SUB (B1), led by tlDay on days; sv = day SV of
 * area A (L1). L2 (T1) is led by tlOther and is in no area. Days (D = Tuesday):
 *  - D-3: nobody worked (not counted);
 *  - D-2: only L2 confirmed: L1 never confirmed;
 *  - D-1: L1 confirmed on time;
 *  - D:   L1 confirmed late; S2 left empty (its person marked absent after confirming),
 *         an uncertified person on critical S1.
 */
class DiligenceServiceTest {

    private static final LocalDate D = LocalDate.of(2026, 11, 24);

    private DataSource ds;
    private TestClock clock;
    private RosterService rosters;
    private DiligenceService diligence;
    private long admin;
    private long sv;
    private long tlDay;
    private long tlNight;
    private long tlOther;
    private long w1;
    private long w2;
    private long l1;
    private long l2;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        clock = new TestClock(at(D.minusDays(3), 6, 0));
        rosters = new RosterService(ds, clock);
        diligence = new DiligenceService(ds, clock);
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,,S1,Section 1,ST1,Station 1\n"
                + "L1,Line 1,,S2,Section 2,,\n"
                + "L1-SUB,Line 1 sub,L1,B1,Sub section,,\n"
                + "L2,Line 2,,T1,Other section,,\n"), "p.csv", admin, "UPLOAD");
        l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");
        l2 = id("SELECT line_id FROM line WHERE line_code = 'L2'");
        TestData.exec(ds, "UPDATE station SET critical_yn = 'Y', critical_reason = 'Test' WHERE station_code = 'ST1'");
        sv = person("2001", "SV", "DAY");
        tlDay = person("2003", "TL", "DAY");
        tlNight = person("2004", "TL", "NIGHT");
        tlOther = person("2005", "TL", "DAY");
        w1 = person("3001", "OPERATOR", "DAY");
        w2 = person("3002", "OPERATOR", "DAY");
        person("3003", "OPERATOR", "DAY");
        person("3004", "OPERATOR", "DAY");
        TestData.area(ds, "A", "DAY", sv, l1);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlDay, l1);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlNight, l1);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlOther, l2);
        // w1 is U on critical S1, so they may be placed there (owner, 2026-12-03: qualified people only).
        TestData.exec(ds, "INSERT INTO certification (employee_id, section_id, level_code, status, assessed_by, "
                + "approved_on, expires_on, decided_by) VALUES (?, ?, 'U', 'ACTIVE', ?, ?, ?, ?)",
                w1, id("SELECT section_id FROM section WHERE section_code = 'S1'"), tlDay,
                Date.valueOf(D.minusYears(1)), Date.valueOf(D.plusYears(1)), sv);
    }

    private static java.time.Instant at(LocalDate date, int hour, int minute) {
        return LocalDateTime.of(date, java.time.LocalTime.of(hour, minute)).atZone(ZoneId.systemDefault()).toInstant();
    }

    private void moveTo(LocalDate date, int hour, int minute) {
        clock.advance(Duration.between(clock.instant(), at(date, hour, minute)));
    }

    private long person(String associateId, String role, String shift) throws Exception {
        long id = TestData.employee(ds, associateId, role, "ACTIVE", null);
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = ? WHERE employee_id = ?", shift, id);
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

    private long assignment(long rosterId, long employee) throws Exception {
        return id("SELECT assignment_id FROM roster_assignment WHERE roster_id = ? AND employee_id = ?", rosterId, employee);
    }

    /** L1's day roster on a date, everyone placed and present. */
    private long l1Roster(LocalDate date) throws Exception {
        long r = rosters.start(user(tlDay), l1, date, "DAY").getRosterId();
        if (TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r) == 0) {
            rosters.add(user(tlDay), r, "3001", null, id("SELECT section_id FROM section WHERE section_code = 'S1'"));
            rosters.add(user(tlDay), r, "3002", null, id("SELECT section_id FROM section WHERE section_code = 'S2'"));
            rosters.add(user(tlDay), r, "3003", null, id("SELECT section_id FROM section WHERE section_code = 'B1'"));
        }
        TestData.present(ds, "roster_id = ?", r);
        return r;
    }

    private static List<String> names(DiligenceService.Report r) {
        List<String> out = new ArrayList<String>();
        for (DiligenceService.Row row : r.getRows()) {
            out.add(row.getAssociateId());
        }
        return out;
    }

    @Test
    void countsRostersGapsEditsAndTrainingPerLeader() throws Exception {
        // D-2: only Line 2 ran (confirmed): Line 1 was never confirmed.
        moveTo(D.minusDays(2), 6, 45);
        long r2 = rosters.start(user(admin), l2, D.minusDays(2), "DAY").getRosterId();
        rosters.add(user(admin), r2, "3004", null, id("SELECT section_id FROM section WHERE section_code = 'T1'"));
        TestData.present(ds, "roster_id = ?", r2);
        rosters.confirm(user(admin), r2);
        // D-1: on time (06:50, due 07:00).
        moveTo(D.minusDays(1), 6, 50);
        rosters.confirm(user(tlDay), l1Roster(D.minusDays(1)));
        // D: late (07:10); then w2 marked absent by hand (S2 empty), w1 not certified on critical S1.
        moveTo(D, 7, 10);
        long r = l1Roster(D);
        rosters.confirm(user(tlDay), r);
        // ... and w1's S1 certification turns out to have run out before D-1.
        TestData.exec(ds, "UPDATE certification SET expires_on = ? WHERE employee_id = ? AND section_id = ?",
                Date.valueOf(D.minusDays(2)), w1, id("SELECT section_id FROM section WHERE section_code = 'S1'"));
        moveTo(D, 9, 0);
        rosters.setAttendance(user(tlDay), assignment(r, w2), "ABSENT");
        // An assessment recorded by the TL, approved a day later by the SV.
        TestData.exec(ds, "INSERT INTO certification (employee_id, section_id, level_code, status, assessed_by, "
                + "assessed_at, decided_by, decided_at, approved_on, expires_on) VALUES (?, ?, 'U', 'ACTIVE', ?, ?, ?, ?, ?, ?)",
                w1, id("SELECT section_id FROM section WHERE section_code = 'S2'"), tlDay,
                Timestamp.valueOf(LocalDateTime.of(D.minusDays(1), java.time.LocalTime.of(10, 0))), sv,
                Timestamp.valueOf(LocalDateTime.of(D, java.time.LocalTime.of(10, 0))), Date.valueOf(D),
                Date.valueOf(D.plusYears(1)));

        moveTo(D.plusDays(1), 12, 0); // every shift of the period has ended
        DiligenceService.Report all = diligence.report(user(admin), D.minusDays(3), D);
        assertEquals(java.util.Arrays.asList("2001", "2003", "2004", "2005"), names(all)); // SVs first, then TLs
        DiligenceService.Row tl = diligence.person(user(admin), tlDay, D.minusDays(3), D);
        assertEquals(3, tl.getRostersDue()); // D-3 nobody worked
        assertEquals(1, tl.getOnTime());
        assertEquals(1, tl.getLate());
        assertEquals(1, tl.getNotConfirmed());
        assertEquals(1, tl.getEmptySpots());
        assertEquals(2, tl.getUnqualified()); // w1 on D-1 and on D (their S1 certification ran out)
        // Marking w2 absent is the person's daily attendance mark (owner, 2026-12-10), counted
        // under manual absences, not a roster edit.
        assertEquals(0, tl.getEditsAfterConfirm());
        assertEquals(1, tl.getManualAbsences());
        assertEquals(1, tl.getAssessed());
        assertTrue(tl.isAttention());

        DiligenceService.Row s = diligence.person(user(admin), sv, D.minusDays(3), D);
        assertEquals(3, s.getRostersDue());
        assertEquals(1, s.getApproved());
        assertEquals("1.0", s.getApproveDaysText());
        // The night TL had nothing due: no night shift was worked.
        assertEquals(0, diligence.person(user(admin), tlNight, D.minusDays(3), D).getRostersDue());
        // Line 2: confirmed on time on D-2 (by ADMIN), but no roster on D-1 and D although the plant worked.
        DiligenceService.Row other = diligence.person(user(admin), tlOther, D.minusDays(3), D);
        assertEquals(3, other.getRostersDue());
        assertEquals(1, other.getOnTime());
        assertEquals(2, other.getNotConfirmed());
        assertEquals(0, other.getEmptySpots());                       // no roster = nothing to check
        // A shorter period: only D-2, everything fine for Line 2.
        assertFalse(diligence.person(user(admin), tlOther, D.minusDays(2), D.minusDays(2)).isAttention());
    }

    @Test
    void noForkliftDriverPresentIsAGapForTheLinesLeader() throws Exception {
        // Owner, 2026-12-10: the driver spot is checked like a section in due diligence too.
        DriverService drivers = new DriverService(ds, clock);
        long d = person("4001", "OPERATOR", "DAY");
        drivers.addToPool(user(admin), null, d);
        TestData.trainingCert(ds, d, "FORKLIFT", admin);
        java.util.Map<String, Long> choice = new java.util.LinkedHashMap<String, Long>();
        choice.put(l1 + ":DAY", d);
        drivers.saveAssignments(user(admin), choice);

        moveTo(D, 6, 50);
        long r = l1Roster(D); // the driver is placed when the roster starts, attendance pending
        rosters.confirm(user(tlDay), r, true);
        moveTo(D.plusDays(1), 12, 0);
        DiligenceService.Row tl = diligence.person(user(admin), tlDay, D, D);
        int driverGaps = 0;
        for (DiligenceService.GapItem g : tl.getGaps()) {
            driverGaps += g.isDriver() ? 1 : 0;
        }
        assertEquals(1, driverGaps);
        assertEquals(1, tl.getEmptySpots());
        // Marked present: no gap.
        TestData.exec(ds, "INSERT INTO attendance_mark (work_date, shift_code, employee_id, attendance, marked_at) "
                + "VALUES (?, 'DAY', ?, 'PRESENT', CURRENT_TIMESTAMP)", Date.valueOf(D), d);
        assertEquals(0, diligence.person(user(admin), tlDay, D, D).getEmptySpots());
    }

    @Test
    void eachSeesOnlyWhatTheyMay() throws Exception {
        moveTo(D, 12, 0);
        LocalDate from = D.minusDays(29);
        // SV: themselves and the TL of a line in their area (not the night TL, not Line 2's).
        assertEquals(java.util.Arrays.asList("2001", "2003"), names(diligence.report(user(sv), from, D)));
        // TL: only themselves.
        assertEquals(java.util.Arrays.asList("2003"), names(diligence.report(user(tlDay), from, D)));
        assertEquals("diligence.notAllowed", keyOf(() -> diligence.person(user(sv), tlOther, from, D)));
        assertEquals("diligence.notAllowed", keyOf(() -> diligence.person(user(tlDay), sv, from, D)));
        long quality = person("1001", "QUALITY", null);
        assertEquals("diligence.notAllowed", keyOf(() -> diligence.report(user(quality), from, D)));
        // Periods: not after today, from <= to, at most 92 days.
        assertEquals("diligence.badPeriod", keyOf(() -> diligence.report(user(admin), D, D.plusDays(1))));
        assertEquals("diligence.badPeriod", keyOf(() -> diligence.report(user(admin), D, D.minusDays(1))));
        assertEquals("diligence.tooLong", keyOf(() -> diligence.report(user(admin), D.minusDays(92), D)));
    }

    @Test
    void filtersBySupervisorOrTeamLeader() throws Exception {
        moveTo(D, 12, 0);
        LocalDate from = D.minusDays(29);
        DiligenceService.Filter f = new DiligenceService.Filter();
        DiligenceService.Report all = diligence.report(user(admin), from, D, f);
        assertEquals(java.util.Arrays.asList("2001", "2003", "2004", "2005"), names(all));
        assertEquals(1, all.getSupervisors().size());
        assertEquals(3, all.getTeamLeaders().size());

        f.role = "SV";
        assertEquals(java.util.Arrays.asList("2001"), names(diligence.report(user(admin), from, D, f)));
        f.role = "TL";
        assertEquals(java.util.Arrays.asList("2003", "2004", "2005"), names(diligence.report(user(admin), from, D, f)));
        // A supervisor = them and the team leaders in their scope (owner, 2026-12-03).
        f = new DiligenceService.Filter();
        f.supervisorId = sv;
        assertEquals(java.util.Arrays.asList("2001", "2003"), names(diligence.report(user(admin), from, D, f)));
        f.role = "TL";
        assertEquals(java.util.Arrays.asList("2003"), names(diligence.report(user(admin), from, D, f)));
        // One team leader; the choices stay everyone the viewer may see.
        f = new DiligenceService.Filter();
        f.teamLeaderId = tlOther;
        DiligenceService.Report one = diligence.report(user(admin), from, D, f);
        assertEquals(java.util.Arrays.asList("2005"), names(one));
        assertEquals(3, one.getTeamLeaders().size());
        // Filters never show more than the viewer may see.
        assertTrue(diligence.report(user(sv), from, D, f).getRows().isEmpty());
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
}
