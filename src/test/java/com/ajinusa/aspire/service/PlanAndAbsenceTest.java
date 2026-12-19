package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.StringReader;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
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
import com.ajinusa.aspire.model.RosterSection;
import com.ajinusa.aspire.util.UserException;

/**
 * Phase 11 (owner, 2026-12-05): weekend / holiday plan and planned absences.
 */
class PlanAndAbsenceTest {

    private static final LocalDate FRI = LocalDate.of(2026, 11, 27);
    private static final LocalDate SAT = LocalDate.of(2026, 11, 28);
    private static final LocalDate MON = LocalDate.of(2026, 11, 30);

    private DataSource ds;
    private TestClock clock;
    private RosterService rosters;
    private PlanService plans;
    private AbsenceService absences;
    private long admin;
    private long sv;
    private long tlDay;
    private long w2;
    private long night;
    private long l1;
    private long l2;
    private long s2;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        // Friday 12:00: the day shift of Friday is running.
        clock = new TestClock(LocalDateTime.of(2026, 11, 27, 12, 0).atZone(ZoneId.systemDefault()).toInstant());
        rosters = new RosterService(ds, clock);
        plans = new PlanService(ds, clock);
        absences = new AbsenceService(ds, clock);
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,,S2,Section 2,,\n"
                + "L2,Line 2,,T1,Other section,,\n"), "p.csv", admin, "UPLOAD");
        l1 = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'L1'"));
        l2 = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'L2'"));
        s2 = Long.parseLong(TestData.one(ds, "SELECT section_id FROM section WHERE section_code = 'S2'"));
        sv = person("2001", "SV", null);
        tlDay = person("2003", "TL", "DAY");
        w2 = person("3002", "OPERATOR", "DAY");
        night = person("3101", "OPERATOR", "NIGHT");
        TestData.area(ds, "A", "DAY", sv, l1); // the SV runs Line 1 on days (not Line 2)
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlDay, l1);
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

    private String status(LocalDate date, long line) throws Exception {
        return TestData.one(ds, "SELECT status FROM roster_day WHERE work_date = ? AND shift_code = 'DAY' AND line_id = ?",
                java.sql.Date.valueOf(date), line);
    }

    private interface Action {
        void run() throws Exception;
    }

    private static String keyOf(Action a) throws Exception {
        try {
            a.run();
        } catch (UserException e) {
            return e.getMsg().getKey();
        }
        fail("expected a refusal");
        return null;
    }

    // ---------------------------------------------------------------- weekend / holiday plan

    @Test
    void onADayOffOnlyThePlannedLinesStart() throws Exception {
        // Only an SV (their areas' lines, their shift) or ADMIN plans; only days off.
        assertEquals("roster.notAllowed", keyOf(() -> plans.savePlan(user(tlDay), SAT, "DAY", Collections.singleton(l1))));
        assertEquals("plan.notDayOff", keyOf(() -> plans.savePlan(user(sv), FRI, "DAY", Collections.singleton(l1))));
        assertEquals(1, plans.plan(user(sv), SAT, "DAY").getLines().size());   // Line 1 only
        assertEquals(2, plans.plan(user(admin), SAT, "DAY").getLines().size());

        assertEquals(1, plans.savePlan(user(sv), SAT, "DAY", Collections.singleton(l1)).getChanged());
        assertEquals(2, rosters.startShiftRosters(SAT, "DAY"));
        assertEquals("DRAFT", status(SAT, l1));     // planned: started as usual
        assertEquals("NOT_RUN", status(SAT, l2));   // not planned: "won't start now", no alarms

        // Un-planned while nobody is marked present: its roster follows ("won't start now").
        plans.savePlan(user(sv), SAT, "DAY", Collections.<Long>emptySet());
        assertEquals("NOT_RUN", status(SAT, l1));
        // Planned again: it starts (as "Line started").
        PlanService.SaveResult r = plans.savePlan(user(sv), SAT, "DAY", Collections.singleton(l1));
        assertEquals(1, r.getStarted());
        assertEquals("DRAFT", status(SAT, l1));
        // A working day starts every line as before.
        assertEquals(2, rosters.startShiftRosters(FRI.plusDays(7), "DAY"));
        assertEquals("DRAFT", status(FRI.plusDays(7), l2));
    }

    @Test
    void holidaysAndShutdownsWorkLikeAWeekend() throws Exception {
        java.util.List<String> both = java.util.Arrays.asList("DAY", "NIGHT");
        assertEquals("roster.notAllowed", keyOf(() -> plans.addHolidays(user(sv), MON, null, both, "HOLIDAY", "x")));
        assertEquals("plan.pickReason", keyOf(() -> plans.addHolidays(user(admin), MON, null, both, "PARTY", null)));
        assertEquals("plan.otherNeedsNote", keyOf(() -> plans.addHolidays(user(admin), MON, null, both, "OTHER", " ")));
        assertEquals("plan.pickShift", keyOf(() -> plans.addHolidays(user(admin), MON, null,
                Collections.<String>emptyList(), "HOLIDAY", null)));
        assertEquals("plan.past", keyOf(() -> plans.addHolidays(user(admin), FRI.minusDays(1), null, both, "HOLIDAY", null)));
        assertEquals(4, plans.addHolidays(user(admin), MON, MON.plusDays(1), both, "SHUTDOWN", "Inventory").getAdded());
        assertEquals(0, plans.addHolidays(user(admin), MON, null, both, "HOLIDAY", null).getAdded()); // already there
        assertTrue(plans.isDayOff(MON, "DAY"));
        assertTrue(plans.isDayOff(MON, "NIGHT"));
        assertEquals("plan.rangeTooLong", keyOf(() -> plans.addHolidays(user(admin), MON, MON.plusDays(60), both, "HOLIDAY", null)));
        assertEquals(2, rosters.startShiftRosters(MON, "DAY"));
        assertEquals("NOT_RUN", status(MON, l1));
        assertEquals("NOT_RUN", status(MON, l2));
        assertTrue(plans.nextDaysOff(5, "DAY").contains(MON));
        plans.removeHoliday(user(admin), MON.plusDays(1), "DAY");
        assertFalse(plans.isDayOff(MON.plusDays(1), "DAY"));
        assertTrue(plans.isDayOff(MON.plusDays(1), "NIGHT"), "only that shift went back to normal");
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'PLANT_DAY_OFF'"));
    }

    @Test
    void productionCanBeCancelledForOneShiftEvenWhileItRuns() throws Exception {
        // Friday 12:00, the day shift is running: both lines have started rosters.
        assertEquals(2, rosters.startShiftRosters(FRI, "DAY"));
        // Someone is marked present on Line 1: that roster is left running (named), Line 2 stops.
        String rosterL1 = TestData.one(ds, "SELECT roster_id FROM roster_day WHERE work_date = ? AND shift_code = 'DAY' "
                + "AND line_id = ?", java.sql.Date.valueOf(FRI), l1);
        TestData.exec(ds, "INSERT INTO roster_assignment (roster_id, work_date, shift_code, employee_id, section_id, slot_end, "
                + "attendance, updated_by) VALUES (?, ?, 'DAY', ?, ?, 720, 'PRESENT', ?)",
                Long.parseLong(rosterL1), java.sql.Date.valueOf(FRI), w2, s2, admin);
        TestData.present(ds, "roster_id = ?", Long.parseLong(rosterL1));    // the daily mark (2026-12-10)
        PlanService.OffResult r = plans.addHolidays(user(admin), FRI, null, Collections.singletonList("DAY"), "WEATHER",
                "Snow storm");
        assertEquals(1, r.getAdded());
        assertEquals(Collections.singletonList("Line 1"), r.getLeftRunning());
        assertEquals("DRAFT", status(FRI, l1));
        assertEquals("NOT_RUN", status(FRI, l2));
        assertTrue(plans.isDayOff(FRI, "DAY"));
        assertEquals("WEATHER", plans.plan(user(admin), FRI, "DAY").getOff().getReasonCode());
        assertFalse(plans.isDayOff(FRI.plusDays(7), "DAY"), "only that date");
        // Back to normal production: the day is a working day again.
        plans.removeHoliday(user(admin), FRI, "DAY");
        assertFalse(plans.isDayOff(FRI, "DAY"));
    }

    @Test
    void theNightShiftWeekendIsFridayAndSaturdayNights() throws Exception {
        LocalDate sun = SAT.plusDays(1);
        assertTrue(plans.isDayOff(FRI, "NIGHT"));
        assertTrue(plans.isDayOff(SAT, "NIGHT"));
        assertFalse(plans.isDayOff(sun, "NIGHT"));  // Sunday night = a working shift
        assertFalse(plans.isDayOff(FRI, "DAY"));
        assertTrue(plans.isDayOff(sun, "DAY"));
        // Friday night, nothing planned: both lines "won't start now".
        assertEquals(2, rosters.startShiftRosters(FRI, "NIGHT"));
        assertEquals("NOT_RUN", TestData.one(ds,
                "SELECT status FROM roster_day WHERE work_date = ? AND shift_code = 'NIGHT' AND line_id = ?",
                java.sql.Date.valueOf(FRI), l2));
    }

    @Test
    void theCalendarSaysNormalOrListsTheRunningLines() throws Exception {
        // ADMIN plans 2 lines: Monday = working day (both run = normal); Saturday: 1 of 2 planned = listed.
        plans.savePlan(user(admin), SAT, "DAY", Collections.singleton(l2));
        PlanService.Calendar cal = plans.calendar(user(admin), "week", SAT, Collections.singletonList("DAY"));
        assertEquals(7, cal.getDays().size());
        PlanService.CalDay fri = cal.getDays().get(5);
        PlanService.CalDay sat = cal.getDays().get(6);
        PlanService.CalDay sun = cal.getDays().get(0);
        assertTrue(fri.getEntries().get(0).isNormal());
        assertFalse(sat.getEntries().get(0).isNormal());
        assertEquals("Line 2", sat.getEntries().get(0).getSummary());
        assertTrue(sun.getEntries().isEmpty());              // nothing runs: nothing shown
        assertEquals(6, plans.calendar(user(admin), "month", SAT, null).getWeeks().size() + 1); // Nov 2026: 5 rows (Nov 1 - Dec 5)

        // Summary order (owner): LQ2 > NX4a > MQ4a Dash > CVa > MVa, then A-Z.
        List<String> names = new java.util.ArrayList<String>(java.util.Arrays.asList(
                "MVa DASH", "Zeta", "Cva QTR", "MQ4a RAIL ROOF", "MQ4a/MX5a DASH No. 1", "NX4a/NX4a OB", "LQ2 RR FLR", "Alpha"));
        PlanService.sortByPriority(names);
        assertEquals(java.util.Arrays.asList("LQ2 RR FLR", "NX4a/NX4a OB", "MQ4a/MX5a DASH No. 1", "Cva QTR",
                "MVa DASH", "Alpha", "MQ4a RAIL ROOF", "Zeta"), names);
    }

    // ---------------------------------------------------------------- planned absences

    /** Times in minutes from the shift start (slots every 4 h: 240 = 10:30, 480 = 14:30 on days). */
    private AbsenceService.Request req(long who, String kind, LocalDate date, Integer from, Integer to) {
        AbsenceService.Request r = new AbsenceService.Request();
        r.pickId = who;
        r.kind = kind;
        r.dateFrom = date;
        r.fromMin = from;
        r.toMin = to;
        r.reason = "DOCTOR";
        return r;
    }

    @Test
    void aPlannedAbsenceLeavesTheSpotEmptyThen() throws Exception {
        long r = rosters.start(user(tlDay), l1, FRI, "DAY").getRosterId();
        rosters.add(user(tlDay), r, "3002", null, s2);
        rosters.setAttendance(user(tlDay), Long.parseLong(TestData.one(ds,
                "SELECT assignment_id FROM roster_assignment WHERE employee_id = ?", w2)), "PRESENT");
        RosterSection b = rosters.view(user(tlDay), l1, FRI, "DAY").getSections().get(0);
        assertFalse(b.isEmptySpot());

        // Only SV and ADMIN record; only the 4-hour slots inside the shift; no past dates.
        assertEquals("roster.notAllowed", keyOf(() -> absences.record(user(tlDay), req(w2, "LATE", FRI, null, 240))));
        assertEquals("absence.badTimes", keyOf(() -> absences.record(user(sv), req(w2, "LATE", FRI, null, 150))));  // 09:00
        assertEquals("absence.badTimes", keyOf(() -> absences.record(user(sv), req(w2, "LATE", FRI, null, 720))));  // the end
        assertEquals("absence.badTimes", keyOf(() -> absences.record(user(sv), req(w2, "OUT", FRI, 480, 240))));
        assertEquals("absence.past", keyOf(() -> absences.record(user(sv), req(w2, "LATE", FRI.minusDays(1), null, 240))));
        assertEquals("absence.otherShift", keyOf(() -> absences.record(user(sv), req(night, "LATE", FRI, null, 240))));
        // The excuse comes from the list; "Other" needs the text.
        AbsenceService.Request noReason = req(w2, "LATE", FRI, null, 240);
        noReason.reason = null;
        assertEquals("absence.pickReason", keyOf(() -> absences.record(user(sv), noReason)));
        AbsenceService.Request other = req(w2, "LATE", FRI, null, 240);
        other.reason = "OTHER";
        assertEquals("absence.otherNeedsNote", keyOf(() -> absences.record(user(sv), other)));
        other.note = "School meeting";

        absences.record(user(sv), other);
        assertEquals("absence.overlap", keyOf(() -> absences.record(user(sv), req(w2, "LATE", FRI, null, 480))));
        b = rosters.view(user(tlDay), l1, FRI, "DAY").getSections().get(0);
        assertTrue(b.isEmptySpot());                    // nobody counted 06:30-10:30
        assertEquals("06:30-10:30", b.getEmptyTimes().get(0).getFromText() + "-" + b.getEmptyTimes().get(0).getToText());
        assertEquals(1, b.getEmptyTimes().size());
        assertEquals("10:30", b.getEntries().get(0).getAbsences().get(0).getToText());
        assertEquals("OTHER", b.getEntries().get(0).getAbsences().get(0).getReasonCode());
        assertEquals("School meeting", b.getEntries().get(0).getAbsences().get(0).getNote());

        // Cancelled: counted again (kept as CANCELLED, audited).
        List<com.ajinusa.aspire.model.PlannedAbsence> list = absences.list(user(tlDay));
        assertEquals(1, list.size());
        absences.cancel(user(sv), list.get(0).getAbsenceId());
        assertFalse(rosters.view(user(tlDay), l1, FRI, "DAY").getSections().get(0).isEmptySpot());
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM planned_absence WHERE status = 'CANCELLED'"));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'ABSENCE_CANCEL'"));

        // Out and back = one slot long: 10:30 (240) -> back at 14:30 (480), whatever "back" says.
        absences.record(user(sv), req(w2, "OUT", FRI, 240, 720));
        assertEquals("480", TestData.one(ds, "SELECT to_min FROM planned_absence WHERE kind = 'OUT' AND status = 'ACTIVE'"));
    }

    @Test
    void wholeDaysOffAreLeftOffTheCopiedCrew() throws Exception {
        long r = rosters.start(user(tlDay), l1, FRI, "DAY").getRosterId();
        rosters.add(user(tlDay), r, "3002", null, s2);
        AbsenceService.Request days = req(w2, "DAYS", MON, null, null);
        days.dateTo = MON.plusDays(2);
        absences.record(user(admin), days);
        assertEquals("absence.overlap", keyOf(() -> absences.record(user(admin), req(w2, "EARLY", MON.plusDays(1), 480, null))));
        RosterService.StartResult next = rosters.start(user(tlDay), l1, MON, "DAY");
        assertEquals(0, next.getCopied());
        assertEquals(1, next.getSkipped());
        // The day after the absence: back on the crew.
        assertEquals(1, rosters.start(user(tlDay), l1, MON.plusDays(3), "DAY").getCopied());
    }
}
