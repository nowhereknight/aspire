package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestClock;
import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.ShiftMoment;
import com.ajinusa.aspire.util.UserException;

/**
 * Overtime (Phase 8, owner 2026-11-30 / 2026-12-03): day people stay on nights from 18:30
 * to lunch (22:30); only U/O people; planned by the ending shift's SV, then the next
 * shift's; swaps confirmed by the next shift's SV; reminder 1 h before they leave, alarm
 * from then until someone else is placed.
 *
 * Plant: L1 (S1, S2), subline L1-SUB (B1). sv = day SV of area A, svNight = its night SV.
 */
class OvertimeServiceTest {

    private static final LocalDate D = LocalDate.of(2026, 11, 24);

    private DataSource ds;
    private TestClock clock;
    private RosterService rosters;
    private OvertimeService overtime;
    private long sv;
    private long svNight;
    private long tlDay;
    private long tlNight;
    private long w1;
    private long w2;
    private long n1;
    private long l1;
    private long s1;
    private long s2;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        clock = new TestClock(at(16, 0));
        rosters = new RosterService(ds, clock);
        overtime = new OvertimeService(ds, clock);
        long admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,,S1,Section 1,ST1,Station 1\n"
                + "L1,Line 1,,S2,Section 2,,\n"
                + "L1-SUB,Line 1 sub,L1,B1,Sub section,,\n"), "p.csv", admin, "UPLOAD");
        l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");
        s1 = id("SELECT section_id FROM section WHERE section_code = 'S1'");
        s2 = id("SELECT section_id FROM section WHERE section_code = 'S2'");
        sv = person("2001", "SV", null);
        svNight = person("2002", "SV", null);
        tlDay = person("2003", "TL", "DAY");
        tlNight = person("2004", "TL", "NIGHT");
        w1 = person("3001", "OPERATOR", "DAY");
        w2 = person("3002", "OPERATOR", "DAY");
        n1 = person("4001", "OPERATOR", "NIGHT");
        TestData.area(ds, "A", "DAY", sv, l1);
        TestData.area(ds, "A", "NIGHT", svNight);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlDay, l1);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlNight, l1);
    }

    private static java.time.Instant at(int hour, int minute) {
        return LocalDateTime.of(D, java.time.LocalTime.of(hour, minute)).atZone(ZoneId.systemDefault()).toInstant();
    }

    private void moveTo(int hour, int minute) {
        clock.advance(Duration.between(clock.instant(), at(hour, minute)));
    }

    private long person(String associateId, String role, String shift) throws Exception {
        long id = TestData.employee(ds, associateId, role, "ACTIVE", null);
        TestData.exec(ds, "UPDATE employee SET shift_code = ? WHERE employee_id = ?", shift, id);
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

    private void cert(long employee, long section, String level) throws Exception {
        TestData.exec(ds, "INSERT INTO certification (employee_id, section_id, level_code, status, assessed_by, "
                + "approved_on, expires_on, decided_by) VALUES (?, ?, ?, 'ACTIVE', ?, ?, ?, ?)",
                employee, section, level, tlDay, Date.valueOf(D.minusMonths(1)), Date.valueOf(D.plusMonths(6)), sv);
    }

    private ShiftMoment now() throws Exception {
        return new ClockService(ds, clock).now();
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

    /** The day roster with w1 on S1 and w2 on S2, both present. */
    private long dayRoster() throws Exception {
        long r = rosters.start(user(tlDay), l1, D, "DAY").getRosterId();
        rosters.add(user(tlDay), r, "3001", null, s1);
        rosters.add(user(tlDay), r, "3002", null, s2);
        TestData.exec(ds, "UPDATE roster_assignment SET attendance = 'PRESENT', attendance_src = 'MANUAL' "
                + "WHERE roster_id = ?", r);
        return r;
    }

    private OvertimeService.PlanSection section(OvertimeService.Plan p, long sectionId) {
        for (OvertimeService.PlanSection s : p.getSections()) {
            if (s.getSectionId() == sectionId) {
                return s;
            }
        }
        throw new AssertionError("no section " + sectionId);
    }

    @Test
    void certifiedDayPeopleStayUntilNightLunchWithReminderAndAlarm() throws Exception {
        long e = dayRoster();
        cert(w1, s1, "U");
        // A short break before lunch: overtime still runs until lunch (the longest break).
        TestData.exec(ds, "INSERT INTO shift_break (shift_code, name_en, name_es, name_ko, start_time, end_time) "
                + "VALUES ('NIGHT', 'Break 1', 'Descanso 1', '휴식 1', '20:30', '20:40')");

        // 16:00: the day SV plans; the TL and the night SV cannot yet.
        assertTrue(overtime.plan(user(sv), e).isCanPlan());
        assertFalse(overtime.plan(user(tlDay), e).isCanPlan());
        assertFalse(overtime.plan(user(svNight), e).isCanPlan());
        assertEquals("roster.notAllowed", keyOf(() -> overtime.setNeeds(user(tlDay), e, Arrays.asList(s1))));
        assertEquals(1, overtime.setNeeds(user(sv), e, Arrays.asList(s1))[0]);
        assertEquals(0, overtime.setNeeds(user(sv), e, Arrays.asList(s1))[0] + overtime.setNeeds(user(sv), e,
                Arrays.asList(s1))[1]); // nothing changed

        OvertimeService.Plan p = overtime.plan(user(sv), e);
        assertEquals("18:30", p.getFromText());
        assertEquals("22:30", p.getUntilText()); // night lunch
        assertTrue(section(p, s1).isNobody());
        assertEquals(1, section(p, s1).getCandidates().size()); // w1 only: w2 is not certified there
        assertEquals("overtime.notQualified", keyOf(() -> overtime.addStayer(user(sv), e, s1, w2)));

        overtime.addStayer(user(sv), e, s1, w1);
        long night = id("SELECT roster_id FROM roster_day WHERE work_date = ? AND shift_code = 'NIGHT'", Date.valueOf(D));
        assertEquals("0-240 PRESENT OVERTIME", TestData.one(ds, "SELECT slot_start || '-' || slot_end || ' ' || attendance "
                + "|| ' ' || source FROM roster_assignment WHERE roster_id = ? AND employee_id = ?", night, w1));
        assertFalse(section(overtime.plan(user(sv), e), s1).isNobody());
        OvertimeService.RosterFlags flags = overtime.rosterFlags(rosters.rosterDay(night), now());
        assertFalse(flags.isAny()); // night shift not running yet
        assertEquals(Long.valueOf(e), flags.getEndingRosterId());

        // 19:00: the day shift ended; now the night SV plans.
        moveTo(19, 0);
        assertFalse(overtime.plan(user(sv), e).isCanPlan());
        assertTrue(overtime.plan(user(svNight), e).isCanPlan());

        // 21:45: within the hour before they leave: reminder for the night TL/SV, page refreshes.
        moveTo(21, 45);
        flags = overtime.rosterFlags(rosters.rosterDay(night), now());
        assertTrue(flags.getBySection().get(s1).get(0).isReminder());
        assertTrue(flags.isRefresh());
        assertEquals(1, overtime.homeFlags(user(tlNight), now()).getAll().size());
        assertEquals(1, overtime.homeFlags(user(svNight), now()).getAll().size());
        assertTrue(overtime.homeFlags(user(tlDay), now()).getAll().isEmpty());

        // 22:31: they left and nobody else is on S1: alarm. Planning is over.
        moveTo(22, 31);
        assertTrue(overtime.rosterFlags(rosters.rosterDay(night), now()).getBySection().get(s1).get(0).isAlarm());
        assertEquals("overtime.over", keyOf(() -> overtime.setNeeds(user(svNight), e, Arrays.asList(s1))));

        // Someone of the night shift placed on S1 from then: the alarm stops.
        rosters.add(user(tlNight), night, "4001", null, s1);
        assertFalse(overtime.rosterFlags(rosters.rosterDay(night), now()).isAny());

        // The stayer is not copied into the next night's roster (not the night crew).
        TestData.exec(ds, "UPDATE roster_day SET status = 'CONFIRMED' WHERE roster_id = ?", night);
        long next = rosters.start(user(tlNight), l1, D.plusDays(1), "NIGHT").getRosterId();
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ? AND employee_id = ?",
                next, w1));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ? AND employee_id = ?",
                next, n1));
    }

    @Test
    void nobodyCertifiedCanStaySoANightPersonSwapsInAndTheNightSvConfirms() throws Exception {
        long e = dayRoster();
        cert(n1, s1, "U");  // night person certified on S1
        cert(w2, s2, "O");  // day person certified on S2 (where n1 starts)
        long night = rosters.start(user(tlNight), l1, D, "NIGHT").getRosterId();
        rosters.add(user(tlNight), night, "4001", null, s2);

        overtime.setNeeds(user(sv), e, Collections.singletonList(s1));
        OvertimeService.PlanSection ps = section(overtime.plan(user(sv), e), s1);
        assertTrue(ps.isNobodyCertified());
        assertEquals(1, ps.getSuggestions().size());
        OvertimeService.SwapOption opt = ps.getSuggestions().get(0);
        assertEquals(n1, opt.getPerson().getEmployeeId());
        assertEquals(Long.valueOf(s2), opt.getFromSectionId());
        assertEquals(w2, opt.getStayers().get(0).getEmployeeId());

        long swap = overtime.proposeSwap(user(sv), e, s1, n1, w2);
        assertTrue(section(overtime.plan(user(sv), e), s1).isSwapWaiting());
        assertNotNull(overtime.rosterFlags(rosters.rosterDay(night), now()).getBySection().get(s1));
        assertEquals("overtime.swapExists", keyOf(() -> overtime.proposeSwap(user(sv), e, s1, n1, null)));
        // The day SV proposes; only the night SV (or ADMIN) confirms.
        assertEquals("roster.notAllowed", keyOf(() -> overtime.decideSwap(user(sv), e, swap, true)));
        overtime.decideSwap(user(svNight), e, swap, true);

        assertEquals("0-240 SWAP", TestData.one(ds, "SELECT slot_start || '-' || slot_end || ' ' || source "
                + "FROM roster_assignment WHERE roster_id = ? AND employee_id = ? AND section_id = ?", night, n1, s1));
        assertEquals("240-720", TestData.one(ds, "SELECT slot_start || '-' || slot_end FROM roster_assignment "
                + "WHERE roster_id = ? AND employee_id = ? AND section_id = ?", night, n1, s2));
        assertEquals("0-240 OVERTIME", TestData.one(ds, "SELECT slot_start || '-' || slot_end || ' ' || source "
                + "FROM roster_assignment WHERE roster_id = ? AND employee_id = ?", night, w2));
        assertFalse(section(overtime.plan(user(sv), e), s1).isNobody());
        assertEquals("overtime.swapDecided", keyOf(() -> overtime.decideSwap(user(svNight), e, swap, false)));
    }
}
