package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestClock;
import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.DriverSpot;
import com.ajinusa.aspire.model.ShiftBreak;
import com.ajinusa.aspire.util.UserException;

/**
 * Forklift drivers (owner, 2026-12-04): a pool kept by ADMIN, one driver per main line +
 * shift (one driver may serve several lines), spares = drivers with no line on their shift.
 * On the roster the driver is checked like a section and an absent driver is replaced by a
 * spare from a time, on every line that driver serves that the user runs.
 *
 * Plant: L1 (S1), L2 (T1). tlDay leads L1 on DAY. Drivers: d1 (DAY, drives for L1 and L2),
 * d2 (DAY, spare), d3 (NIGHT, spare of the other shift).
 */
class DriverServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 24);

    private DataSource ds;
    private TestClock clock;
    private DriverService drivers;
    private RosterService rosters;
    private long admin;
    private long tlDay;
    private long w1;
    private long d1;
    private long d2;
    private long d3;
    private long l1;
    private long l2;
    private long s1;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        // 09:00 on the day shift (06:30-18:30; lunch 10:30-11:15).
        clock = new TestClock(LocalDateTime.of(2026, 11, 24, 9, 0).atZone(ZoneId.systemDefault()).toInstant());
        drivers = new DriverService(ds, clock);
        rosters = new RosterService(ds, clock);
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,,S1,Section 1,,\n"
                + "L2,Line 2,,T1,Other section,,\n"), "p.csv", admin, "UPLOAD");
        l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");
        l2 = id("SELECT line_id FROM line WHERE line_code = 'L2'");
        s1 = id("SELECT section_id FROM section WHERE section_code = 'S1'");
        tlDay = person("2003", "TL", "DAY");
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlDay, l1);
        w1 = person("3001", "OPERATOR", "DAY");
        d1 = person("4001", "OPERATOR", "DAY");
        d2 = person("4002", "OPERATOR", "DAY");
        d3 = person("4003", "OPERATOR", "NIGHT");
        for (long d : new long[] {d1, d2, d3}) {
            drivers.addToPool(user(admin), null, d);
            // Drivers need a valid forklift training to be placed (2026-12-05).
            TestData.trainingCert(ds, d, "FORKLIFT", admin);
        }
        Map<String, Long> choices = new LinkedHashMap<String, Long>();
        choices.put(l1 + ":DAY", d1);
        choices.put(l2 + ":DAY", d1);
        assertEquals(2, drivers.saveAssignments(user(admin), choices));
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

    private DriverSpot spot(long line) throws Exception {
        List<DriverSpot> spots = rosters.view(user(admin), line, DAY, "DAY").getDrivers();
        assertEquals(1, spots.size());
        return spots.get(0);
    }

    private long row(long rosterId, long employee) throws Exception {
        return id("SELECT driver_row_id FROM roster_driver WHERE roster_id = ? AND employee_id = ?", rosterId, employee);
    }

    @Test
    void adminKeepsThePoolAndTheDriverOfEachLine() throws Exception {
        assertEquals("drivers.alreadyInPool", keyOf(() -> drivers.addToPool(user(admin), "4001", null)));
        assertEquals("roster.notAllowed", keyOf(() -> drivers.addToPool(user(tlDay), "3001", null)));
        // A driver of the day shift cannot drive for a line on nights.
        Map<String, Long> night = new LinkedHashMap<String, Long>();
        night.put(l1 + ":NIGHT", d1);
        assertEquals("drivers.badChoice", keyOf(() -> drivers.saveAssignments(user(admin), night)));
        // Someone not in the pool cannot be picked either.
        Map<String, Long> notDriver = new LinkedHashMap<String, Long>();
        notDriver.put(l1 + ":DAY", w1);
        assertEquals("drivers.badChoice", keyOf(() -> drivers.saveAssignments(user(admin), notDriver)));
        // Saving the same again changes nothing.
        Map<String, Long> same = new LinkedHashMap<String, Long>();
        same.put(l1 + ":DAY", d1);
        assertEquals(0, drivers.saveAssignments(user(admin), same));

        DriverService.Admin a = drivers.admin();
        Map<Long, DriverService.PoolRow> byId = new LinkedHashMap<Long, DriverService.PoolRow>();
        for (DriverService.PoolRow p : a.getPool()) {
            byId.put(p.getDriver().getEmployeeId(), p);
        }
        assertEquals(Arrays.asList("Line 1", "Line 2"), byId.get(d1).getLines()); // one driver, two lines
        assertTrue(byId.get(d2).isSpare() && byId.get(d3).isSpare());
        assertEquals(2, a.getChoices().get("DAY").size()); // d1 and d2 can be picked on days
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'DRIVER_POOL' "
                + "AND entity_id = ?", d1));

        // Taken out of the pool: off their lines too.
        drivers.removeFromPool(user(admin), d1);
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM line_driver"));
    }

    @Test
    void theDriverIsPlacedWhenTheRosterStartsAndCheckedLikeASection() throws Exception {
        long r = rosters.start(user(tlDay), l1, DAY, "DAY").getRosterId();
        DriverSpot s = spot(l1);
        assertEquals(1, s.getRows().size());
        assertTrue(s.getRows().get(0).isNotMarked());   // attendance pending, like everyone
        assertTrue(s.isEmptySpot());                    // nobody PRESENT: red
        assertFalse(s.isUnplaced());                    // but placed: may confirm
        RosterService.RosterView v = rosters.view(user(tlDay), l1, DAY, "DAY");
        assertEquals(1, v.getAbsentCount());            // the pending driver
        assertTrue(rosters.overview(user(tlDay), DAY, "DAY").get(0).isAlert());

        // Present: no longer red. The mark counts on every roster of the day.
        drivers.setAttendance(user(tlDay), row(r, d1), "PRESENT");
        assertFalse(drivers.setAttendance(user(tlDay), row(r, d1), "PRESENT")); // nothing changed
        assertFalse(spot(l1).isEmptySpot());

        // No driver placed at all: listed as a gap when starting the line (owner, 2026-12-10; not
        // counted in the percent: 3001 pending = 0 % covered, so it cannot start yet).
        rosters.add(user(tlDay), r, "3001", null, s1);
        drivers.remove(user(tlDay), row(r, d1));
        assertTrue(spot(l1).isUnplaced());
        RosterService.Coverage cov = rosters.view(user(tlDay), l1, DAY, "DAY").getCoverage();
        assertEquals("driver", cov.getGapList().get(cov.getGapList().size() - 1)[1]);
        assertEquals("roster.coverageTooLow", keyOf(() -> rosters.confirm(user(tlDay), r)));
        // "Place <driver>" puts them back; doing it twice changes nothing.
        assertTrue(drivers.placeAssigned(user(tlDay), r, l1));
        assertFalse(drivers.placeAssigned(user(tlDay), r, l1));
        assertFalse(spot(l1).isEmptySpot());            // the driver's daily mark stayed (owner, 2026-12-10)
        assertEquals("roster.coverageTooLow", keyOf(() -> rosters.confirm(user(tlDay), r)));  // 3001 pending
        TestData.present(ds, "roster_id = ?", r);
        rosters.confirm(user(tlDay), r);

        // Not running that day: the driver stays on the paused roster (owner, 2026-12-10: only
        // "Clear roster" empties a roster).
        long r2 = rosters.start(user(admin), l2, DAY, "DAY").getRosterId();
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_driver WHERE roster_id = ?", r2));
        rosters.markNotRunning(user(admin), l2, DAY, "DAY");
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_driver WHERE roster_id = ?", r2));
    }

    @Test
    void aDriverWithoutAValidForkliftTrainingIsNotPlaced() throws Exception {
        // d1's forklift certificate expired before the work date (2026-12-05).
        TestData.exec(ds, "UPDATE training_cert SET expires_on = DATE '2026-11-01' WHERE employee_id = ?", d1);
        long r = rosters.start(user(tlDay), l1, DAY, "DAY").getRosterId();
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM roster_driver WHERE roster_id = ?", r));
        assertEquals("drivers.noTraining", keyOf(() -> drivers.placeAssigned(user(tlDay), r, l1)));
        // Renewed: "Place" works again.
        TestData.trainingCert(ds, d1, "FORKLIFT", admin);
        TestData.exec(ds, "UPDATE training_cert SET status = 'SUPERSEDED' WHERE employee_id = ? "
                + "AND expires_on IS NOT NULL", d1);
        assertTrue(drivers.placeAssigned(user(tlDay), r, l1));
    }

    @Test
    void anAbsentDriverIsReplacedByASpareFromATimeOnTheirLines() throws Exception {
        long r1 = rosters.start(user(tlDay), l1, DAY, "DAY").getRosterId();
        long r2 = rosters.start(user(admin), l2, DAY, "DAY").getRosterId();
        // d1 is marked absent on Line 1: absent on Line 2 as well (one person).
        drivers.setAttendance(user(tlDay), row(r1, d1), "ABSENT");
        assertTrue(spot(l2).getRows().get(0).isMarkedAbsent());

        // Spares = drivers of the shift with no line (d2); not d3 (nights), not d1 (has lines).
        List<Long> spares = new ArrayList<Long>();
        for (com.ajinusa.aspire.dao.DriverDao.Driver d : drivers.spares(rosters.rosterDay(r1))) {
            spares.add(d.getEmployeeId());
        }
        assertEquals(Arrays.asList(d2), spares);
        assertEquals("drivers.notASpare", keyOf(() -> drivers.replace(user(tlDay), row(r1, d1), "09:00", d3)));
        assertEquals("roster.badTimes", keyOf(() -> drivers.replace(user(tlDay), row(r1, d1), "05:00", d2)));

        // The TL of Line 1 replaces: only Line 1 (Line 2 is not theirs).
        DriverService.Replaced done = drivers.replace(user(tlDay), row(r1, d1), "09:00", d2);
        assertEquals("Line 1", done.getLinesText());
        DriverSpot s = spot(l1);
        assertEquals(2, s.getRows().size());
        assertTrue(s.getRows().get(1).isSpare() && s.getRows().get(1).isPresent());
        assertEquals(1, s.getEmptyTimes().size()); // no driver 06:30-09:00, then the spare
        assertEquals("06:30-09:00", s.getEmptyTimes().get(0).getFromText() + "-" + s.getEmptyTimes().get(0).getToText());
        assertEquals(1, spot(l2).getRows().size());

        // ADMIN runs Line 2 too: the spare takes it from 10:00.
        assertEquals("Line 2", drivers.replace(user(admin), row(r2, d1), "10:00", d2).getLinesText());
        assertEquals(2, spot(l2).getRows().size());
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'ROSTER_DRIVER' "
                + "AND details LIKE '%replaced by spare%'"));
    }

    @Test
    void aDriverPlacedLaterKeepsTheMarkTheyAlreadyHave() throws Exception {
        // Owner, 2026-12-04: lines sharing a driver (shared crew). d1 is marked present on
        // Line 1; Line 2's roster starts afterwards: d1 is present there at once, not "pending".
        long r1 = rosters.start(user(tlDay), l1, DAY, "DAY").getRosterId();
        assertNotNull(spot(l1).getNowGap()); // 09:00, attendance pending: no driver present now
        drivers.setAttendance(user(tlDay), row(r1, d1), "PRESENT");
        assertNull(spot(l1).getNowGap());
        rosters.start(user(admin), l2, DAY, "DAY");
        DriverSpot s2 = spot(l2);
        assertTrue(s2.getRows().get(0).isPresent());
        assertFalse(s2.isEmptySpot());
    }

    @Test
    void aSharedCrewRosterHasOneDriverCard() throws Exception {
        // Owner, 2026-12-04: Line 2 shares its crew with Line 1 (one roster); both lines have d1
        // as their driver. One card, one row, not one per line.
        new StructureService(ds).setCrewWith(admin, l2, l1);
        long r = rosters.start(user(admin), l1, DAY, "DAY").getRosterId();
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_driver WHERE roster_id = ?", r));
        DriverSpot s = spot(l1);
        assertEquals(l1, s.getLineId());
        assertEquals(1, s.getRows().size());
        drivers.setAttendance(user(admin), row(r, d1), "PRESENT");
        assertFalse(spot(l1).isEmptySpot());
    }

    @Test
    void aPresentDriverWhoLeavesStopsAtTheTime() throws Exception {
        long r1 = rosters.start(user(tlDay), l1, DAY, "DAY").getRosterId();
        drivers.setAttendance(user(tlDay), row(r1, d1), "PRESENT");
        drivers.replace(user(tlDay), row(r1, d1), "12:00", d2);
        DriverSpot s = spot(l1);
        assertEquals("12:00", s.getRows().get(0).getToText()); // d1 drove until noon
        assertFalse(s.isEmptySpot());
    }

    @Test
    void uncoveredSkipsBreaks() {
        List<ShiftBreak> breaks = Arrays.asList(new ShiftBreak(1, "DAY", null, "10:30", "11:15", true, 240, 285));
        List<int[]> slots = new ArrayList<int[]>();
        slots.add(new int[] {0, 150});
        List<int[]> gaps = DriverService.uncovered(slots, 720, breaks);
        assertEquals(2, gaps.size());
        assertEquals(150, gaps.get(0)[0]);
        assertEquals(240, gaps.get(0)[1]);
        assertEquals(285, gaps.get(1)[0]);
        assertEquals(720, gaps.get(1)[1]);
        assertTrue(DriverService.uncovered(Arrays.asList(new int[] {0, 720}), 720, breaks).isEmpty());
    }
}
