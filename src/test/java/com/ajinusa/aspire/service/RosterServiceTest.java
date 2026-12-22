package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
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
import com.ajinusa.aspire.model.RosterEntry;
import com.ajinusa.aspire.model.RosterSection;
import com.ajinusa.aspire.util.UserException;

/**
 * Daily roster rules (CLAUDE.md "Daily roster"): one roster per main line + date + shift,
 * pre-fill from the last confirmed one, one assignment per person per date + shift,
 * flags, confirmation, audited edits after confirmation, who may edit.
 *
 * Plant: L1 (S1 critical, needs 1 qualified, stations ST1 + ST2 (rosters never pick stations); S2), subline L1-SUB (B1),
 * L2 (T1). tlDay leads L1 on DAY (reports to sv); tlNight leads L1 on NIGHT.
 */
class RosterServiceTest {

    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 23);
    private static final LocalDate DAY2 = LocalDate.of(2026, 11, 24);

    private DataSource ds;
    private RosterService rosters;
    private long admin;
    private long sv;
    private long tlDay;
    private long tlNight;
    private long quality;
    private long w1;
    private long w2;
    private long w3;
    private long l1;
    private long l2;
    private long s1;
    private long s2;
    private long b1;
    private long t1;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        rosters = new RosterService(ds, new TestClock(Instant.parse("2026-11-24T14:00:00Z")));
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,,S1,Section 1,ST1,Station 1\n"
                + "L1,Line 1,,S1,Section 1,ST2,Station 2\n"
                + "L1,Line 1,,S2,Section 2,,\n"
                + "L1-SUB,Line 1 sub,L1,B1,Sub section,,\n"
                + "L2,Line 2,,T1,Other section,,\n"), "p.csv", admin, "UPLOAD");
        l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");
        l2 = id("SELECT line_id FROM line WHERE line_code = 'L2'");
        s1 = id("SELECT section_id FROM section WHERE section_code = 'S1'");
        s2 = id("SELECT section_id FROM section WHERE section_code = 'S2'");
        b1 = id("SELECT section_id FROM section WHERE section_code = 'B1'");
        t1 = id("SELECT section_id FROM section WHERE section_code = 'T1'");
        TestData.exec(ds, "UPDATE section SET min_qualified = 1 WHERE section_id = ?", s1);
        // A critical station makes its section critical (owner, 2026-11-24).
        TestData.exec(ds, "UPDATE station SET critical_yn = 'Y' WHERE station_code = 'ST1'");

        sv = person("2001", "SV", null);
        tlDay = person("2003", "TL", "DAY");
        tlNight = person("2004", "TL", "NIGHT");
        quality = person("2005", "QUALITY", null);
        w1 = person("3001", "OPERATOR", "DAY");
        w2 = person("3002", "OPERATOR", "DAY");
        w3 = person("3003", "OPERATOR", "DAY");
        TestData.area(ds, "A", "DAY", sv, l1);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlDay, l1);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlNight, l1);
        // Only qualified people may be placed on a critical section (owner, 2026-12-03): w1 is
        // U on S1 (the person the tests put there); w2 and w3 are not.
        cert(w1, s1, "U", LocalDate.of(2027, 6, 1));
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

    // ---------------------------------------------------------------- confirmation deadline

    @Test
    void rostersMustBeConfirmedWithinTheFirstMinutesOfTheShift() throws Exception {
        // Owner, 2026-11-30: confirmed within ROSTER_CONFIRM_MINUTES (30) of the shift start.
        LocalDate d = LocalDate.of(2026, 11, 25);
        TestClock clock = new TestClock(java.time.LocalDateTime.of(2026, 11, 25, 6, 45)
                .atZone(java.time.ZoneId.systemDefault()).toInstant());
        RosterService rs = new RosterService(ds, clock);

        RosterService.RosterView v = rs.view(user(tlDay), l1, d, "DAY");
        assertFalse(v.isLate()); // 06:45: still time
        assertEquals("07:00", v.getDueText());

        clock.advance(java.time.Duration.ofMinutes(20)); // 07:05, not even started
        assertTrue(rs.view(user(tlDay), l1, d, "DAY").isLate());
        assertTrue(rs.overview(user(tlDay), d, "DAY").get(0).isLate());
        com.ajinusa.aspire.model.ShiftMoment now = new ClockService(ds, clock).now();
        assertEquals(1, rs.lateRosters(user(tlDay), now).size());   // TL of the line on days
        assertEquals(1, rs.lateRosters(user(sv), now).size());      // SV of its area on days
        assertTrue(rs.lateRosters(user(tlNight), now).isEmpty());   // not their shift
        assertTrue(rs.lateRosters(user(admin), now).isEmpty());     // alarm is for the line's TL and SV

        // Confirming late still works, and the record says it was late.
        long r = rs.start(user(tlDay), l1, d, "DAY").getRosterId();
        fillAll(rs, r);
        allPresent(r);
        rs.confirm(user(tlDay), r);
        assertFalse(rs.view(user(tlDay), l1, d, "DAY").isLate());
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'ROSTER_CONFIRM'")
                .contains("LATE: due 2026-11-25 07:00"));

        // The setting moves the deadline.
        TestData.exec(ds, "UPDATE app_setting SET setting_value = '90' WHERE setting_key = 'ROSTER_CONFIRM_MINUTES'");
        assertEquals("08:00", rs.view(user(tlDay), l1, d.plusDays(1), "DAY").getDueText());
    }

    // ---------------------------------------------------------------- empty spots, certify pop-up

    @Test
    void anEmptySectionOrAnAbsentPersonRaisesAnAlert() throws Exception {
        // Owner, 2026-11-30: alert when any spot is absent or empty.
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        rosters.add(user(tlDay), r, "3001", null, s1);
        // Not marked present yet: absent, so S1 is an empty spot too.
        RosterService.RosterView v = rosters.view(user(tlDay), l1, DAY1, "DAY");
        assertTrue(block(v, s1).isEmptySpot());
        assertEquals(1, v.getAbsentCount());
        assertTrue(block(v, s1).getEntries().get(0).isNotMarked());
        rosters.setAttendance(user(tlDay), id("SELECT assignment_id FROM roster_assignment WHERE employee_id = ?", w1), "PRESENT");
        v = rosters.view(user(tlDay), l1, DAY1, "DAY");
        assertFalse(block(v, s1).isEmptySpot());
        // S2 and the subline's B1 have nobody: empty all shift except lunch (the line stops).
        assertTrue(block(v, s2).isEmptySpot() && block(v, b1).isEmptySpot());
        List<RosterSection.Shortage> gaps = block(v, s2).getEmptyTimes();
        assertEquals("06:30-10:30", gaps.get(0).getFromText() + "-" + gaps.get(0).getToText());
        assertEquals("11:15-18:30", gaps.get(1).getFromText() + "-" + gaps.get(1).getToText());
        assertEquals(2, v.getEmptyCount());
        assertEquals(0, v.getAbsentCount());

        // Marked absent: the spot counts as empty again, and the absence is an alert too.
        rosters.setAttendance(user(tlDay), id("SELECT assignment_id FROM roster_assignment WHERE employee_id = ?", w1), "ABSENT");
        v = rosters.view(user(tlDay), l1, DAY1, "DAY");
        assertEquals(3, v.getEmptyCount());
        assertEquals(1, v.getAbsentCount());
        RosterService.OverviewRow row = rosters.overview(user(tlDay), DAY1, "DAY").get(0);
        assertTrue(row.isAlert());
        assertEquals(3, row.getEmptyCount());
        assertEquals(1, row.getAbsentCount());
    }

    @Test
    void peopleAddedWithoutCertificationAreOfferedAnAssessment() throws Exception {
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        long a1 = rosters.add(user(tlDay), r, "3001", null, s2); // no certification on S2
        // Critical sections take qualified people only (owner, 2026-12-03): no pop-up there.
        assertEquals("roster.criticalNotQualified", keyOf(() -> rosters.add(user(tlDay), r, "3002", null, s1)));
        long a3 = rosters.add(user(tlDay), r, "3003", null, b1); // certification expired before the work date
        assertEquals(w1, a1);
        cert(w3, b1, "U", DAY1.minusDays(1));
        List<long[]> added = Arrays.asList(new long[] {a1, s2}, new long[] {a3, b1});
        List<RosterService.ToCertify> offer = rosters.toCertify(r, added);
        assertEquals(2, offer.size());
        assertEquals(w1, offer.get(0).getEmployeeId());
        assertEquals("Section 2", offer.get(0).getSectionName());
        assertFalse(offer.get(0).isPending());
        assertEquals(w3, offer.get(1).getEmployeeId());
        // Certified (not expired): no pop-up either.
        cert(w1, s2, "L", LocalDate.of(2027, 6, 1));
        assertEquals(1, rosters.toCertify(r, added).size());
        TestData.exec(ds, "UPDATE certification SET expires_on = ? WHERE employee_id = ? AND section_id = ?",
                java.sql.Date.valueOf(DAY1.minusDays(1)), w1, s2); // expired again: offered again

        // An assessment already waiting: shown as waiting, nothing to record now.
        TestData.exec(ds, "INSERT INTO certification (employee_id, section_id, level_code, status, assessed_by) "
                + "VALUES (?, ?, 'I', 'PENDING', ?)", w1, s2, tlDay);
        assertTrue(rosters.toCertify(r, added).get(0).isPending());

        // Certifications belong to the person, not the roster: removing them keeps it.
        rosters.remove(user(tlDay), id("SELECT assignment_id FROM roster_assignment WHERE employee_id = ?", w1));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM certification WHERE employee_id = ? AND section_id = ?", w1, s2));
    }

    @Test
    void onlyQualifiedPeopleArePlacedOnACriticalSection() throws Exception {
        // Owner, 2026-12-03: a critical section takes U or O only (active, not expired).
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        assertEquals("roster.criticalNotQualified", keyOf(() -> rosters.add(user(tlDay), r, "3002", null, s1))); // none
        cert(w2, s1, "L", LocalDate.of(2027, 6, 1));
        assertEquals("roster.criticalNotQualified", keyOf(() -> rosters.add(user(tlDay), r, "3002", null, s1))); // L
        cert(w3, s1, "U", DAY1.minusDays(1));
        assertEquals("roster.criticalNotQualified", keyOf(() -> rosters.add(user(tlDay), r, "3003", null, s1))); // expired
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r));

        // Not critical: anyone. Moving them onto S1 is refused just the same.
        rosters.add(user(tlDay), r, "3002", null, s2);
        assertEquals("roster.criticalNotQualified",
                keyOf(() -> rosters.update(user(tlDay), assignment(w2), s1, "06:30", "18:30")));
        rosters.add(user(tlDay), r, "3001", null, s1);                       // U (setUp): fine
        rosters.add(user(tlDay), r, "3003", null, b1);
        allPresent(r);
        rosters.confirm(user(tlDay), r);

        // Copying to the next day: someone no longer qualified on S1 is left off.
        setS1Expiry(w1, DAY2.minusDays(1));
        RosterService.StartResult next = rosters.start(user(tlDay), l1, DAY2, "DAY");
        assertEquals(2, next.getCopied());
        assertEquals(1, next.getSkipped());
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ? AND employee_id = ?",
                next.getRosterId(), w1));
    }

    @Test
    void aSectionWhoseStationNeedsATrainingTakesOnlyTrainedUOPeople() throws Exception {
        // Owner, 2026-12-05: a station of S2 needs CO2 welding; the section's worker must hold it
        // (valid) AND be U/O on the section, like a critical section.
        TestData.exec(ds, "INSERT INTO station (section_id, station_code, name) VALUES (?, 'ST3', 'Station 3')", s2);
        TestData.exec(ds, "INSERT INTO station_training (station_id, training_id) SELECT st.station_id, "
                + "t.training_id FROM station st, training t WHERE st.station_code = 'ST3' AND t.code = 'CO2_WELDING'");
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        assertEquals("roster.trainedNotQualified", keyOf(() -> rosters.add(user(tlDay), r, "3002", null, s2)));
        cert(w2, s2, "U", LocalDate.of(2027, 6, 1));
        assertEquals("roster.missingTraining", keyOf(() -> rosters.add(user(tlDay), r, "3002", null, s2)));
        assertTrue(rosters.findPeople("", r, s2).isEmpty()); // the pool = U/O AND trained: nobody yet
        TestData.trainingCert(ds, w2, "CO2_WELDING", admin);
        assertEquals(1, rosters.findPeople("", r, s2).size());
        rosters.add(user(tlDay), r, "3002", null, s2);
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ? AND employee_id = ?", r, w2));
    }

    @Test
    void aCriticalSectionsBoxOffersOnlyItsCertifiedPeople() throws Exception {
        // Owner, 2026-12-03: the pool = people certified U/O there; none free = "certify someone first".
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        cert(w2, s1, "L", LocalDate.of(2027, 6, 1));                       // L: not in the pool
        List<RosterService.PickPerson> pool = rosters.findPeople("", r, s1); // nothing typed: whole pool
        assertEquals(1, pool.size());
        assertEquals(w1, pool.get(0).getPerson().getEmployeeId());
        assertTrue(rosters.findPeople("3002", r, s1).isEmpty());           // typed, but not certified
        assertEquals(1, rosters.findPeople("3002", r, s2).size());         // not critical: anyone
        assertTrue(rosters.findPeople("", r, s2).isEmpty());               // ...after typing
        assertEquals(1, block(rosters.view(user(tlDay), l1, DAY1, "DAY"), s1).getCertifiedFree());
        assertEquals(-1, block(rosters.view(user(tlDay), l1, DAY1, "DAY"), s2).getCertifiedFree());

        // w1 is busy elsewhere (on S2): still listed, greyed out, and nobody certified is free.
        rosters.add(user(tlDay), r, "3001", null, s2);
        assertTrue(rosters.findPeople("", r, s1).get(0).isBusy());
        assertTrue(block(rosters.view(user(tlDay), l1, DAY1, "DAY"), s1).isNoneCertified());

        // Shared crews, a line's tab: only crew members certified there (w1); w2 greyed out.
        rosters.add(user(tlDay), r, "3002", null, b1);
        List<RosterService.PickPerson> crewPool = rosters.findCrew("", r, l1, s1);
        assertEquals(1, crewPool.size());
        assertEquals(w1, crewPool.get(0).getPerson().getEmployeeId());
        List<RosterService.PickPerson> typed = rosters.findCrew("3002", r, l1, s1);
        assertEquals("crew.pickNotCertified", typed.get(0).getBusyKey());
        assertEquals(1, block(rosters.view(user(tlDay), l1, DAY1, "DAY"), s1).getCrewCertified());
    }

    @Test
    void theListShowsOnlyPeopleOfTheRostersShift() throws Exception {
        // Owner, 2026-12-04: only the shift I am at (people with no shift on record too).
        long night = person("3101", "OPERATOR", "NIGHT");
        long noShift = person("3102", "OPERATOR", null);
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        List<Long> ids = new ArrayList<Long>();
        for (RosterService.PickPerson p : rosters.findPeople("31", r, s2)) {
            ids.add(p.getPerson().getEmployeeId());
        }
        assertEquals(Arrays.asList(noShift), ids);
        // No roster ("Certify T/M"): the shift given.
        assertEquals(2, rosters.findPeople("31", null, null, null).size());
        assertEquals(night, rosters.findPeople("3101", null, null, "NIGHT").get(0).getPerson().getEmployeeId());
        assertTrue(rosters.findPeople("3101", null, null, "DAY").isEmpty());
        // An exact ID typed in the box still works (the TL's exception).
        assertEquals(night, rosters.add(user(tlDay), r, "3101", null, s2));
    }

    /** Someone on every section (S1 w1, S2 w2, B1 w3) so the roster can be confirmed. */
    private void fillAll(RosterService rs, long r) throws Exception {
        rs.add(user(tlDay), r, "3001", null, s1);
        rs.add(user(tlDay), r, "3002", null, s2);
        rs.add(user(tlDay), r, "3003", null, b1);
    }

    /** The TL marks everyone on the roster present (everyone starts absent, owner 2026-11-30). */
    private void allPresent(long rosterId) throws Exception {
        TestData.present(ds, "roster_id = ?", rosterId);
    }

    /** An ACTIVE certification put straight into the table (the rules are tested elsewhere). */
    private void cert(long employee, long section, String level, LocalDate expires) throws Exception {
        TestData.exec(ds, "INSERT INTO certification (employee_id, section_id, level_code, status, assessed_by, "
                + "approved_on, expires_on, decided_by) VALUES (?, ?, ?, 'ACTIVE', ?, ?, ?, ?)",
                employee, section, level, tlDay, Date.valueOf(expires.minusYears(1)), Date.valueOf(expires), sv);
    }

    /** Moves the expiry of a person's ACTIVE certification on S1. */
    private void setS1Expiry(long employee, LocalDate expires) throws Exception {
        TestData.exec(ds, "UPDATE certification SET expires_on = ? WHERE employee_id = ? AND section_id = ? "
                + "AND status = 'ACTIVE'", Date.valueOf(expires), employee, s1);
    }

    private long assignment(long employee) throws Exception {
        return id("SELECT assignment_id FROM roster_assignment WHERE employee_id = ?", employee);
    }

    private RosterSection block(RosterService.RosterView v, long sectionId) {
        for (RosterSection s : v.getSections()) {
            if (s.getSection().getSectionId() == sectionId) {
                return s;
            }
        }
        throw new AssertionError("no section " + sectionId);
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

    // ---------------------------------------------------------------- start and add

    @Test
    void startsEmptyAndListsTheSectionsOfTheLineAndItsSublines() throws Exception {
        RosterService.StartResult r = rosters.start(user(tlDay), l1, DAY1, "DAY");
        assertEquals(0, r.getCopied());
        assertFalse(r.isCopiedFromEarlier());
        RosterService.RosterView v = rosters.view(user(tlDay), l1, DAY1, "DAY");
        assertEquals("DRAFT", v.getDay().getStatus());
        assertEquals(3, v.getSections().size()); // S1, S2, and B1 of the subline
        assertTrue(block(v, b1).isSubline());
        assertEquals("roster.exists", keyOf(() -> rosters.start(user(tlDay), l1, DAY1, "DAY")));
        // Sublines have no roster of their own.
        long sub = id("SELECT line_id FROM line WHERE line_code = 'L1-SUB'");
        assertEquals("error.notFound.text", keyOf(() -> rosters.start(user(tlDay), sub, DAY1, "DAY")));
    }

    @Test
    void onePlacePerPersonPerRosterButSeveralRostersAllowed() throws Exception {
        long r1 = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        rosters.add(user(tlDay), r1, "3001", null, s1);
        assertEquals("roster.alreadyHere", keyOf(() -> rosters.add(user(tlDay), r1, "3001", null, s2)));
        // Owner, 2026-12-04: the same person may be on another line's roster at the same time.
        long r2 = rosters.start(user(admin), l2, DAY1, "DAY").getRosterId();
        rosters.add(user(admin), r2, "3001", null, t1);
        assertEquals("2", TestData.one(ds, "SELECT COUNT(*) FROM roster_assignment WHERE employee_id = ?", w1));
        // A section of another line is refused; unknown or terminated people too.
        assertEquals("error.invalidInput", keyOf(() -> rosters.add(user(tlDay), r1, "3002", null, t1)));
        assertEquals("roster.noSuchEmployee", keyOf(() -> rosters.add(user(tlDay), r1, "9999", null, s2)));
        TestData.exec(ds, "UPDATE hr_common.employee SET status = 'TERMINATED' WHERE employee_id = ?", w3);
        assertEquals("roster.noSuchEmployee", keyOf(() -> rosters.add(user(tlDay), r1, "3003", null, s2)));
        assertEquals("roster.typeId", keyOf(() -> rosters.add(user(tlDay), r1, "  ", null, s2)));
    }

    @Test
    void peopleAreAddedByIdNameOrPickFromTheList() throws Exception {
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        // Two people at a time on S1 and S2 ("+ Add second person", owner 2026-12-03).
        TestData.exec(ds, "UPDATE section SET max_people = 2 WHERE section_id IN (?, ?)", s1, s2);
        cert(w2, s1, "O", LocalDate.of(2027, 6, 1)); // S1 is critical: qualified people only
        // Test people are named "Test<ID>, Person".
        rosters.add(user(tlDay), r, "test3001", null, s1);                   // part of a name, one match
        rosters.add(user(tlDay), r, "3002 · Test3002, Person", null, s1); // what the list fills in
        rosters.add(user(tlDay), r, "anything", w3, s2);                      // picked from the list
        assertEquals(3, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r));

        UserException several = expect(() -> rosters.add(user(tlDay), r, "Person", null, s2));
        assertEquals("roster.severalMatch", several.getMsg().getKey());
        assertEquals("roster.noSuchEmployee", keyOf(() -> rosters.add(user(tlDay), r, "Nobody", null, s2)));
        TestData.exec(ds, "UPDATE hr_common.employee SET status = 'TERMINATED' WHERE employee_id = ?", sv);
        assertEquals("roster.noSuchEmployee", keyOf(() -> rosters.add(user(tlDay), r, "x", sv, s2)));
    }

    @Test
    void typeAheadListsActiveMatchesByIdOrName() throws Exception {
        assertEquals(3, rosters.findPeople("300", null).size());       // 3001, 3002, 3003
        assertEquals(1, rosters.findPeople("TEST3002", null).size());  // name, any case
        TestData.exec(ds, "UPDATE hr_common.employee SET status = 'TERMINATED' WHERE employee_id = ?", w3);
        assertEquals(2, rosters.findPeople("300", null).size());
        assertTrue(rosters.findPeople("  ", null).isEmpty());
        assertTrue(rosters.findPeople("person", null).size() <= RosterService.PICK_LIMIT);
    }

    @Test
    void peopleAlreadyOnARosterThatDayAndShiftAreNotOffered() throws Exception {
        long r1 = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        long r2 = rosters.start(user(admin), l2, DAY1, "DAY").getRosterId();
        rosters.add(user(tlDay), r1, "3001", null, s1);
        rosters.add(user(admin), r2, "3002", null, t1);
        // Not pickable for another section of the same roster (listed after the free people,
        // greyed). On another line's roster: still pickable, with a note (owner, 2026-12-04).
        assertEquals("[3002, 3003]", ids(rosters.findPeople("300", r1)));
        assertEquals("[3001, 3003]", ids(rosters.findPeople("300", r2)));
        List<RosterService.PickPerson> listed = rosters.findPeople("300", r1);
        assertEquals(3, listed.size());
        assertEquals("3001", listed.get(2).getPerson().getAssociateId());     // busy here: last
        for (RosterService.PickPerson p : listed) {
            if ("3001".equals(p.getPerson().getAssociateId())) {
                assertTrue(p.isBusyHere());
                assertEquals("Line 1", p.getBusyLine());
            } else if ("3002".equals(p.getPerson().getAssociateId())) {
                assertFalse(p.isBusy());
                assertEquals("Line 2", p.getAlsoLine());
            } else {
                assertNull(p.getAlsoLine());
            }
        }
        // Another day is a different question: everyone is free there. (Another shift lists
        // only that shift's people, owner 2026-12-04: these three work days.)
        long next = rosters.start(user(tlDay), l1, DAY2, "DAY").getRosterId();
        rosters.clear(user(tlDay), next); // it copied 3001 from DAY1 (owner, 2026-12-05)
        assertEquals("[3001, 3002, 3003]", ids(rosters.findPeople("300", next)));
        long night = rosters.start(user(tlNight), l1, DAY1, "NIGHT").getRosterId();
        assertEquals("[]", ids(rosters.findPeople("300", night)));

        // Typing a name that matches several people not on THIS roster: pick from the list.
        assertEquals("roster.severalMatch", keyOf(() -> rosters.add(user(tlDay), r1, "test300", null, s2)));
        // Someone on another line's roster is added here too.
        rosters.add(user(tlDay), r1, "test3002", null, s2);
        assertEquals(String.valueOf(w2), TestData.one(ds,
                "SELECT employee_id FROM roster_assignment WHERE roster_id = ? AND section_id = ?", r1, s2));
    }

    @Test
    void attendanceIsOneMarkPerPersonWhateverTheRoster() throws Exception {
        // Owner, 2026-12-10: attendance is a daily flag. On two rosters (not confirmed yet), one
        // mark shows on both; nobody is "absent elsewhere" until a line is confirmed (started).
        LocalDate d = LocalDate.of(2026, 11, 25);
        TestClock clock = new TestClock(java.time.LocalDateTime.of(2026, 11, 25, 8, 0)
                .atZone(java.time.ZoneId.systemDefault()).toInstant());
        RosterService rs = new RosterService(ds, clock);
        long r1 = rs.start(user(tlDay), l1, d, "DAY").getRosterId();
        long r2 = rs.start(user(admin), l2, d, "DAY").getRosterId();
        rs.add(user(tlDay), r1, "3001", null, s1);
        rs.add(user(admin), r2, "3001", null, t1);
        long on1 = id("SELECT assignment_id FROM roster_assignment WHERE roster_id = ?", r1);
        rs.setAttendance(user(tlDay), on1, "PRESENT");
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM attendance_mark WHERE employee_id = ?", w1));
        assertTrue(block(rs.view(user(tlDay), l1, d, "DAY"), s1).getEntries().get(0).isPresent());
        assertTrue(block(rs.view(user(admin), l2, d, "DAY"), t1).getEntries().get(0).isPresent());
        // Marked absent from Line 2 = absent on Line 1 too (one person, one mark).
        long on2 = id("SELECT assignment_id FROM roster_assignment WHERE roster_id = ?", r2);
        rs.setAttendance(user(admin), on2, "ABSENT");
        assertTrue(block(rs.view(user(tlDay), l1, d, "DAY"), s1).getEntries().get(0).isPlantAbsent());
        assertEquals(1, rs.view(user(tlDay), l1, d, "DAY").getAbsentCount());
        // "Working here" needs the person marked present first.
        assertEquals("roster.markPresentFirst", keyOf(() -> rs.workHere(user(tlDay), on1)));
    }

    @Test
    void attendanceStillPendingAtSixFortyFiveIsMarkedAbsent() throws Exception {
        // Owner, 2026-12-21: pending people past 6:45 (15 min after the 6:30 start) are absent.
        LocalDate d = LocalDate.of(2026, 11, 25);
        TestClock clock = new TestClock(java.time.LocalDateTime.of(2026, 11, 25, 6, 40)
                .atZone(java.time.ZoneId.systemDefault()).toInstant());
        RosterService rs = new RosterService(ds, clock);
        long r = rs.start(user(tlDay), l1, d, "DAY").getRosterId();
        rs.add(user(tlDay), r, "3001", null, s1);
        rs.add(user(tlDay), r, "3002", null, s2);
        rs.setAttendance(user(tlDay), id("SELECT assignment_id FROM roster_assignment WHERE roster_id = ? AND employee_id = ?", r, w1), "PRESENT");

        assertEquals(0, rs.markPendingAbsent(d, "DAY")); // 6:40: not yet
        clock.advance(java.time.Duration.ofMinutes(5));
        assertEquals(1, rs.markPendingAbsent(d, "DAY")); // 6:45: the pending one
        assertEquals("ABSENT/AUTO", TestData.one(ds, "SELECT CONCAT(attendance, '/', source) FROM attendance_mark "
                + "WHERE employee_id = ?", w2));
        assertEquals("PRESENT/MANUAL", TestData.one(ds, "SELECT CONCAT(attendance, '/', source) FROM attendance_mark "
                + "WHERE employee_id = ?", w1));
        assertEquals(0, rs.markPendingAbsent(d, "DAY")); // only once
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'ATTENDANCE_MARK' "
                + "AND actor_id IS NULL AND details LIKE '%attendance deadline%'"));
        // The TL can still mark them present.
        rs.setAttendance(user(tlDay), id("SELECT assignment_id FROM roster_assignment WHERE roster_id = ? AND employee_id = ?", r, w2), "PRESENT");
        assertEquals("PRESENT", TestData.one(ds, "SELECT attendance FROM attendance_mark WHERE employee_id = ?", w2));
    }

    @Test
    void assessedFromTheRosterIsMarkedPresent() throws Exception {
        // Owner, 2026-12-04: a TL who adds someone and assesses them has them there = present.
        LocalDate d = LocalDate.of(2026, 11, 25);
        TestClock clock = new TestClock(java.time.LocalDateTime.of(2026, 11, 25, 8, 0)
                .atZone(java.time.ZoneId.systemDefault()).toInstant());
        RosterService rs = new RosterService(ds, clock);
        long r = rs.start(user(tlDay), l1, d, "DAY").getRosterId();
        rs.add(user(tlDay), r, "3001", null, s1);
        long a = id("SELECT assignment_id FROM roster_assignment WHERE roster_id = ?", r);
        long emp = id("SELECT employee_id FROM roster_assignment WHERE assignment_id = ?", a);
        assertFalse(rs.markPresentAfterAssess(user(tlDay), r, emp, s2)); // not placed on that section
        assertTrue(rs.markPresentAfterAssess(user(tlDay), r, emp, s1));
        assertEquals("PRESENT", TestData.one(ds, "SELECT attendance FROM attendance_mark WHERE employee_id = ?", emp));
        assertFalse(rs.markPresentAfterAssess(user(tlDay), r, emp, s1)); // already present

        // The TL's own "Absent" mark wins.
        rs.setAttendance(user(tlDay), a, "ABSENT");
        assertFalse(rs.markPresentAfterAssess(user(tlDay), r, emp, s1));
        assertEquals("ABSENT", TestData.one(ds, "SELECT attendance FROM attendance_mark WHERE employee_id = ?", emp));
    }

    @Test
    void anOptionalSectionMayBeLeftEmpty() throws Exception {
        // Owner, 2026-12-04: optional sections: no empty-spot alarm, no block on confirm.
        LocalDate d = LocalDate.of(2026, 11, 25);
        TestClock clock = new TestClock(java.time.LocalDateTime.of(2026, 11, 25, 8, 0)
                .atZone(java.time.ZoneId.systemDefault()).toInstant());
        RosterService rs = new RosterService(ds, clock);
        rs.start(user(tlDay), l1, d, "DAY");
        assertTrue(block(rs.view(user(tlDay), l1, d, "DAY"), s2).isEmptySpot());
        StructureService structure = new StructureService(ds);
        boolean critical = "Y".equals(TestData.one(ds, "SELECT CASE WHEN EXISTS (SELECT 1 FROM station "
                + "WHERE section_id = ? AND active_yn = 'Y' AND critical_yn = 'Y') THEN 'Y' ELSE 'N' END FROM dual", s2));
        if (critical) {
            assertEquals("structure.optionalCritical", keyOf(() -> structure.updateSection(admin, s2, null, "3", true, true)));
            TestData.exec(ds, "UPDATE station SET critical_yn = 'N', buffing_yn = 'N', welding_yn = 'N', taping_yn = 'N', "
                    + "co2_yn = 'N' WHERE section_id = ?", s2);
        }
        assertTrue(structure.updateSection(admin, s2, null,
                TestData.one(ds, "SELECT min_qualified FROM section WHERE section_id = ?", s2), true, true));
        RosterSection b = block(rs.view(user(tlDay), l1, d, "DAY"), s2);
        assertFalse(b.isEmptySpot());
        assertFalse(b.isUnplaced());
        // A station of an optional section cannot be made critical.
        if ("0".equals(TestData.one(ds, "SELECT COUNT(*) FROM station WHERE section_id = ?", s2))) {
            structure.createStation(admin, s2, "Optional test station");
        }
        long st = id("SELECT MIN(station_id) FROM station WHERE section_id = ?", s2);
        assertEquals("structure.optionalNoCritical",
                keyOf(() -> structure.saveStation(admin, st, true, false, false, false, "reason", null)));
        TestData.exec(ds, "UPDATE section SET optional_yn = 'N' WHERE section_id = ?", s2);
    }

    @Test
    void aStoppedLineIsNotCheckedUntilItRestarts() throws Exception {
        // Owner, 2026-12-04: "Stop line" from a time; no checks while stopped; restart later.
        LocalDate d = LocalDate.of(2026, 11, 25);
        TestClock clock = new TestClock(java.time.LocalDateTime.of(2026, 11, 25, 8, 0)
                .atZone(java.time.ZoneId.systemDefault()).toInstant());
        RosterService rs = new RosterService(ds, clock);
        long r = rs.start(user(tlDay), l1, d, "DAY").getRosterId();
        RosterSection s = block(rs.view(user(tlDay), l1, d, "DAY"), s2);
        assertEquals("06:30-10:30", s.getEmptyTimes().get(0).getFromText() + "-" + s.getEmptyTimes().get(0).getToText());

        rs.stopLine(user(tlDay), r, null); // now = 08:00
        assertEquals("90", TestData.one(ds, "SELECT from_min FROM roster_stop WHERE roster_id = ?", r));
        RosterService.RosterView v = rs.view(user(tlDay), l1, d, "DAY");
        assertTrue(v.isStopped());
        s = block(v, s2);
        assertEquals(1, s.getEmptyTimes().size()); // only 06:30-08:00 left
        assertEquals("06:30-08:00", s.getEmptyTimes().get(0).getFromText() + "-" + s.getEmptyTimes().get(0).getToText());
        assertEquals("roster.alreadyStopped", keyOf(() -> rs.stopLine(user(tlDay), r, "09:00")));

        rs.restartLine(user(tlDay), r, "12:00");
        v = rs.view(user(tlDay), l1, d, "DAY");
        assertFalse(v.isStopped());
        assertEquals("12:00", v.getStops().get(0).getTo());
        assertEquals("12:00", block(v, s2).getEmptyTimes().get(1).getFromText());
        assertEquals("roster.notStopped", keyOf(() -> rs.restartLine(user(tlDay), r, null)));
        assertEquals("roster.badStopTime", keyOf(() -> rs.stopLine(user(tlDay), r, "20:00")));
        assertEquals("roster.stopOverlaps", keyOf(() -> rs.stopLine(user(tlDay), r, "09:00")));
        assertEquals("roster.notAllowed", keyOf(() -> rs.stopLine(user(tlNight), r, "13:00")));
        assertEquals("2", TestData.one(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'ROSTER_STOP'"));
    }

    /** The people that can be picked (not busy on a roster). */
    private static String ids(List<RosterService.PickPerson> rows) {
        List<String> out = new java.util.ArrayList<String>();
        for (RosterService.PickPerson r : rows) {
            if (!r.isBusy()) {
                out.add(r.getPerson().getAssociateId());
            }
        }
        java.util.Collections.sort(out);
        return out.toString();
    }

    private static UserException expect(Action action) throws Exception {
        try {
            action.run();
        } catch (UserException e) {
            return e;
        }
        throw new AssertionError("expected a UserException");
    }

    // ---------------------------------------------------------------- who may edit

    @Test
    void onlyTheLeadersOfTheLineOnThatShiftAndAdminEdit() throws Exception {
        assertEquals("roster.notAllowed", keyOf(() -> rosters.start(user(tlNight), l1, DAY1, "DAY")));
        assertEquals("roster.notAllowed", keyOf(() -> rosters.start(user(quality), l1, DAY1, "DAY")));
        assertEquals("roster.notAllowed", keyOf(() -> rosters.start(user(tlDay), l2, DAY1, "DAY")));
        long r = rosters.start(user(sv), l1, DAY1, "DAY").getRosterId(); // the SV of the day TL
        rosters.add(user(tlDay), r, "3001", null, s1);
        rosters.start(user(tlNight), l1, DAY1, "NIGHT");
        assertFalse(rosters.view(user(quality), l1, DAY1, "DAY").isCanEdit());
        assertTrue(rosters.view(user(admin), l1, DAY1, "DAY").isCanEdit());
    }

    @Test
    void overviewShowsTheLinesEachPersonLeads() throws Exception {
        rosters.start(user(tlDay), l1, DAY1, "DAY");
        List<RosterService.OverviewRow> tl = rosters.overview(user(tlDay), DAY1, "DAY");
        assertEquals(1, tl.size());
        assertEquals("DRAFT", tl.get(0).getDay().getStatus());
        assertTrue(rosters.overview(user(tlDay), DAY1, "NIGHT").isEmpty());
        List<RosterService.OverviewRow> q = rosters.overview(user(quality), DAY1, "DAY");
        assertEquals(2, q.size()); // both main lines, read only
        assertFalse(q.get(0).isCanEdit());
        assertNull(q.get(1).getDay()); // Line 2 not started
        assertEquals("DAY", rosters.defaultShift(user(tlDay)));
        assertEquals("NIGHT", rosters.defaultShift(user(tlNight)));
    }

    // ---------------------------------------------------------------- flags

    @Test
    void flagsFollowCertificationsAndAttendance() throws Exception {
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        rosters.add(user(tlDay), r, "3001", null, s1);
        allPresent(r);
        // Placed while qualified; the certification then runs out before the work date.
        setS1Expiry(w1, DAY1.minusDays(1));
        RosterService.RosterView v = rosters.view(user(tlDay), l1, DAY1, "DAY");
        RosterEntry e = block(v, s1).getEntries().get(0);
        assertTrue(e.isNotCertified());
        assertTrue(block(v, s1).isUnderstaffed());          // critical, needs 1 qualified
        assertFalse(block(v, s2).isUnderstaffed());         // not critical

        setS1Expiry(w1, LocalDate.of(2027, 6, 1));          // renewed
        v = rosters.view(user(tlDay), l1, DAY1, "DAY");
        assertTrue(block(v, s1).getEntries().get(0).isQualified());
        assertFalse(block(v, s1).isUnderstaffed());
        assertEquals(2, v.getRedCount());                   // S2 and B1 empty (alert since 2026-11-30)
        // A minimum of 3 on a one-person section: the roster asks for its 1 place only
        // (owner, 2026-12-04; the 3 is the certified headcount per shift).
        TestData.exec(ds, "UPDATE section SET min_qualified = 3 WHERE section_id = ?", s1);
        try {
            v = rosters.view(user(tlDay), l1, DAY1, "DAY");
            assertFalse(block(v, s1).isUnderstaffed());
        } finally {
            TestData.exec(ds, "UPDATE section SET min_qualified = 1 WHERE section_id = ?", s1);
        }

        rosters.setAttendance(user(tlDay), assignment(w1), "ABSENT");
        v = rosters.view(user(tlDay), l1, DAY1, "DAY");
        assertTrue(block(v, s1).isUnderstaffed());           // the only qualified one is absent
        assertEquals(5, v.getRedCount());                   // understaffed + absent + S1, S2, B1 empty

        rosters.add(user(tlDay), r, "3002", null, s2);
        cert(w2, s2, "L", LocalDate.of(2027, 6, 1));
        rosters.add(user(tlDay), r, "3003", null, b1);
        cert(w3, b1, "U", LocalDate.of(2026, 11, 1));          // expired before the roster date
        rosters.setAttendance(user(tlDay), assignment(w2), "PRESENT");
        rosters.setAttendance(user(tlDay), assignment(w3), "PRESENT");
        v = rosters.view(user(tlDay), l1, DAY1, "DAY");
        assertTrue(block(v, s2).getEntries().get(0).isNeedsSupervision());
        RosterEntry expired = block(v, b1).getEntries().get(0);
        assertTrue(expired.isExpired() && expired.isNotCertified());
        assertEquals(2, v.getYellowCount());
        assertEquals(1, v.getEmptyCount()); // only S1 (its one person is absent)
    }

    // ---------------------------------------------------------------- confirm and edits after

    @Test
    void onlyPeopleMarkedPresentCountAndLaterEditsAreAudited() throws Exception {
        // Owner, 2026-11-30: everyone is absent unless the TL marks them present.
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        rosters.add(user(tlDay), r, "3001", null, s1);
        rosters.add(user(tlDay), r, "3002", null, s2);
        assertEquals("ABSENT", TestData.one(ds, "SELECT attendance FROM roster_assignment WHERE employee_id = ?", w1));
        assertEquals("NONE", TestData.one(ds, "SELECT attendance_src FROM roster_assignment WHERE employee_id = ?", w1));
        rosters.setAttendance(user(tlDay), assignment(w1), "PRESENT");
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'ROSTER_EDIT'"));
        assertEquals("PRESENT/MANUAL", TestData.one(ds, "SELECT attendance || '/' || source FROM attendance_mark "
                + "WHERE employee_id = ?", w1));                                // the person's one daily mark
        // "Attendance pending" -> Mark absent: the TL's mark is recorded (owner, 2026-12-01).
        rosters.setAttendance(user(tlDay), assignment(w2), "ABSENT");
        assertEquals("ABSENT/MANUAL", TestData.one(ds, "SELECT attendance || '/' || source FROM attendance_mark "
                + "WHERE employee_id = ?", w2));
        assertFalse(block(rosters.view(user(tlDay), l1, DAY1, "DAY"), s2).getEntries().get(0).isNotMarked());

        // Owner, 2026-12-10: the line starts with at least 50 % of its spots covered (someone present).
        // 1 of 3 (S1; S2 absent, B1 empty) = 33 %: refused.
        assertEquals("roster.coverageTooLow", keyOf(() -> rosters.confirm(user(tlDay), r)));
        assertEquals("Line 1 sub: Sub section", rosters.view(user(tlDay), l1, DAY1, "DAY").getUnplacedText());
        rosters.add(user(tlDay), r, "3003", null, b1);
        assertEquals("roster.coverageTooLow", keyOf(() -> rosters.confirm(user(tlDay), r)));   // B1 pending
        rosters.setAttendance(user(tlDay), assignment(w3), "PRESENT");
        // 2 of 3 = 66 %: may start, but only once the person says OK to the gap (S2: w2 absent).
        assertEquals("roster.confirmGapsAsk", keyOf(() -> rosters.confirm(user(tlDay), r)));
        RosterService.Coverage cov = rosters.view(user(tlDay), l1, DAY1, "DAY").getCoverage();
        assertEquals(66, cov.getPercent());
        assertEquals("absent", cov.getGapList().get(0)[1]);
        long w4 = person("3004", "OPERATOR", "DAY");
        rosters.add(user(tlDay), r, "3004", null, s2);                        // marked absent: the place is free
        rosters.setAttendance(user(tlDay), assignment(w4), "PRESENT");

        rosters.confirm(user(tlDay), r);
        assertEquals("CONFIRMED", TestData.one(ds, "SELECT status FROM roster_day WHERE roster_id = ?", r));
        assertEquals("PRESENT", TestData.one(ds, "SELECT attendance FROM roster_assignment WHERE employee_id = ?", w1));
        assertEquals("ABSENT", TestData.one(ds, "SELECT attendance FROM roster_assignment WHERE employee_id = ?", w2));
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'ROSTER_CONFIRM'")
                .contains("confirmed, line started, 4 people (3 working here"));
        assertEquals("roster.alreadyConfirmed", keyOf(() -> rosters.confirm(user(tlDay), r)));

        // A change of section and a removal after confirmation: allowed, each audited.
        assertEquals("roster.sectionFull", keyOf(() -> rosters.update(user(tlDay), assignment(w1), s2, "06:30", "18:30")));
        rosters.setAttendance(user(tlDay), assignment(w4), "ABSENT");          // marked absent: the place is free
        rosters.update(user(tlDay), assignment(w1), s2, "06:30", "18:30");
        rosters.remove(user(tlDay), assignment(w2));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'ROSTER_EDIT'"));
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'ROSTER_EDIT' "
                + "AND details LIKE '%removed%'").contains("Employee 3002 removed (regular 06:30-18:30, was ABSENT)"));
    }

    @Test
    void aSectionHoldsOnePersonUnlessItTakesASecond() throws Exception {
        // Owner, 2026-12-03: one person per section; "+ Add second person" on the section page.
        StructureService structure = new StructureService(ds);
        cert(w2, s1, "U", LocalDate.of(2027, 6, 1)); // S1 is critical: qualified people only
        cert(w3, s1, "U", LocalDate.of(2027, 6, 1));
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        rosters.add(user(tlDay), r, "3001", null, s1);
        assertTrue(block(rosters.view(user(tlDay), l1, DAY1, "DAY"), s1).isFull());
        assertEquals("roster.sectionFull", keyOf(() -> rosters.add(user(tlDay), r, "3002", null, s1)));

        assertTrue(structure.setSectionMaxPeople(admin, s1, 2));
        assertFalse(structure.setSectionMaxPeople(admin, s1, 2));               // nothing changed
        rosters.add(user(tlDay), r, "3002", null, s1);
        assertEquals("roster.sectionFullTwo", keyOf(() -> rosters.add(user(tlDay), r, "3003", null, s1)));

        // Back to one: nobody is taken off, but nobody new fits until a place is free.
        assertTrue(structure.setSectionMaxPeople(admin, s1, 1));
        assertEquals("roster.sectionFull", keyOf(() -> rosters.add(user(tlDay), r, "3003", null, s1)));
        rosters.setAttendance(user(tlDay), assignment(w1), "ABSENT");
        rosters.setAttendance(user(tlDay), assignment(w2), "ABSENT");
        rosters.add(user(tlDay), r, "3003", null, s1);                           // absent people free the place
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'SECTION_UPDATE'"
                + " AND details LIKE '%people at a time 2 -> 1%'"));
    }

    @Test
    void someoneAddedNextToAStayerGetsTheRestOfTheShift() {
        // A person staying on overtime holds the section 0..240: the next one gets 240..720.
        RosterEntry stayer = new RosterEntry(1, 1, 1, "3001", "Test", "Person", 1, 0, 240,
                "REGULAR", "PRESENT", "MANUAL", "OVERTIME");
        int[] free = RosterService.freeStretch(java.util.Collections.singletonList(stayer), 720, 1);
        assertEquals(240, free[0]);
        assertEquals(720, free[1]);
        RosterEntry allDay = new RosterEntry(2, 1, 2, "3002", "Test", "Person", 1, 0, 720,
                "REGULAR", "ABSENT", "NONE", "MANUAL");                        // attendance pending: holds it
        assertNull(RosterService.freeStretch(java.util.Collections.singletonList(allDay), 720, 1));
    }

    // ---------------------------------------------------------------- time slots

    @Test
    void slotsStayInsideTheShiftAndTheLineAndNeverOverlap() throws Exception {
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        rosters.add(user(tlDay), r, "3001", null, s2);
        long a = assignment(w1);
        assertEquals("06:30", rosters.entry(user(tlDay), a).getEntry().getFromText());
        assertTrue(rosters.entry(user(tlDay), a).getEntry().isWholeShift());

        rosters.update(user(tlDay), a, b1, "06:30", "12:00");      // to the subline, morning only
        assertEquals(String.valueOf(b1), TestData.one(ds, "SELECT section_id FROM roster_assignment WHERE assignment_id = ?", a));
        assertEquals("330", TestData.one(ds, "SELECT slot_end FROM roster_assignment WHERE assignment_id = ?", a));
        assertEquals("error.invalidInput", keyOf(() -> rosters.update(user(tlDay), a, t1, "06:30", "12:00")));
        assertEquals("roster.badTimes", keyOf(() -> rosters.update(user(tlDay), a, s2, "05:00", "12:00")));
        assertEquals("roster.badTimes", keyOf(() -> rosters.update(user(tlDay), a, s2, "12:00", "10:00")));
        assertEquals("roster.badTimes", keyOf(() -> rosters.update(user(tlDay), a, s2, "6:3O", "12:00")));

        // The afternoon is free, the whole shift is not.
        assertEquals("roster.alreadyHere", keyOf(() -> rosters.add(user(tlDay), r, "3001", null, s1)));
        assertEquals("roster.notAllowed", keyOf(() -> rosters.remove(user(tlNight), a)));
    }

    @Test
    void rotationSplitsTheSlotMovesThePersonAndBringsSomeoneElse() throws Exception {
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        rosters.add(user(tlDay), r, "3001", null, s1);
        allPresent(r);
        long a = assignment(w1);

        assertEquals("roster.badRotateTime", keyOf(() -> rosters.rotate(user(tlDay), a, "05:00", s2, null, null)));
        // S1 is critical: w2 (not certified there) cannot take it; nothing changes.
        assertEquals("roster.criticalNotQualified", keyOf(() -> rosters.rotate(user(tlDay), a, "09:00", s2, "3002", null)));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r));

        // From 09:00 w1 works on S2 and w2 (qualified then; expired later, see below) takes S1.
        cert(w2, s1, "U", LocalDate.of(2027, 6, 1));
        rosters.rotate(user(tlDay), a, "09:00", s2, "3002", null);
        setS1Expiry(w2, DAY1.minusDays(1));
        assertEquals(3, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r));
        assertEquals("150", TestData.one(ds, "SELECT slot_end FROM roster_assignment WHERE assignment_id = ?", a));
        assertEquals(String.valueOf(s2), TestData.one(ds, "SELECT section_id FROM roster_assignment "
                + "WHERE employee_id = ? AND slot_start = 150", w1));
        assertEquals(String.valueOf(s1), TestData.one(ds, "SELECT section_id FROM roster_assignment "
                + "WHERE employee_id = ? AND slot_start = 150", w2));

        // S1 (critical, 1 qualified) is short from 09:00, except at lunch (10:30-11:15) when the line stops.
        RosterService.RosterView v = rosters.view(user(tlDay), l1, DAY1, "DAY");
        List<RosterSection.Shortage> short1 = block(v, s1).getShortages();
        assertEquals(2, short1.size());
        assertEquals("09:00-10:30", short1.get(0).getFromText() + "-" + short1.get(0).getToText());
        assertEquals("11:15-18:30", short1.get(1).getFromText() + "-" + short1.get(1).getToText());
        assertEquals(2, v.getHeadcount()); // w1 and w2: two people, three slots

        // The replacement must be free at that time.
        long a2 = id("SELECT assignment_id FROM roster_assignment WHERE employee_id = ? AND slot_start = 150", w1);
        assertEquals("roster.alreadyHere", keyOf(() -> rosters.rotate(user(tlDay), a2, "15:00", null, "3002", null)));
        // Leaving the line at 15:00.
        rosters.rotate(user(tlDay), a2, "15:00", null, null, null);
        assertEquals("510", TestData.one(ds, "SELECT slot_end FROM roster_assignment WHERE assignment_id = ?", a2));
    }

    // ---------------------------------------------------------------- lunch cover

    @Test
    void coverPlannerSuggestsCertifiedPeopleFromStoppedLinesAndAcceptMakesTheLineRun() throws Exception {
        long w4 = person("3004", "OPERATOR", "DAY");
        long w5 = person("3005", "OPERATOR", "DAY");
        long brk = id("SELECT break_id FROM shift_break WHERE shift_code = 'DAY'");
        // Line 1: w1 on S1 (critical), w2 on S2.
        long r1 = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        rosters.add(user(tlDay), r1, "3001", null, s1);
        rosters.add(user(tlDay), r1, "3002", null, s2);
        // Line 2 stops at lunch: w3 (U on S1), w4 (L on S2), w5 (U on S2), w5 worked S2 before.
        long r2 = rosters.start(user(admin), l2, DAY1, "DAY").getRosterId();
        TestData.exec(ds, "UPDATE section SET max_people = 2 WHERE section_id = ?", t1);
        rosters.add(user(admin), r2, "3003", null, t1);
        rosters.add(user(admin), r2, "3004", null, t1);
        // A third person on T1 (a roster from before the one-person rule): copied in directly.
        TestData.exec(ds, "INSERT INTO roster_assignment (roster_id, work_date, shift_code, employee_id, section_id, "
                + "slot_start, slot_end, kind, attendance, attendance_src, source) SELECT roster_id, work_date, "
                + "shift_code, ?, section_id, slot_start, slot_end, kind, attendance, attendance_src, source "
                + "FROM roster_assignment WHERE employee_id = ?", w5, w4);
        allPresent(r1); // only people marked present count (and can cover)
        allPresent(r2);
        cert(w3, s1, "U", LocalDate.of(2027, 6, 1));
        cert(w4, s2, "L", LocalDate.of(2027, 6, 1));
        cert(w5, s2, "U", LocalDate.of(2027, 6, 1));

        assertEquals("roster.notAllowed", keyOf(() -> rosters.coverPlan(user(tlNight), r1, brk, null)));
        RosterService.CoverPlan plan = rosters.coverPlan(user(tlDay), r1, brk, null);
        assertFalse(plan.isRunning());
        assertEquals(1, plan.getLenders().size());
        assertEquals(3, plan.getLenders().get(0).getPresent());
        assertEquals(2, plan.getSuggestions().size());             // S1 and S2 had a crew; B1 none
        assertTrue(plan.getSuggestions().get(0).isCritical());     // critical first
        assertEquals(Long.valueOf(w3), plan.getSuggestions().get(0).getEmployeeId());
        assertEquals(Long.valueOf(w5), plan.getSuggestions().get(1).getEmployeeId()); // U before L
        assertEquals("Line 2", plan.getSuggestions().get(1).getFromLine());
        // No lending line chosen: nobody to suggest.
        assertEquals(0, rosters.coverPlan(user(tlDay), r1, brk, new ArrayList<Long>()).getFilled());

        // Before accepting: running at lunch without cover makes S1 short at lunch.
        rosters.setRunning(user(tlDay), r1, brk, true); // w1 is U on S1 (setUp)
        RosterSection s1Block = block(rosters.view(user(tlDay), l1, DAY1, "DAY"), s1);
        assertEquals(1, s1Block.getShortages().size());
        assertEquals("10:30", s1Block.getShortages().get(0).getFromText());

        Map<Long, List<Long>> picks = new LinkedHashMap<Long, List<Long>>();
        picks.put(s1, Arrays.asList(w3));
        picks.put(s2, Arrays.asList(w5));
        rosters.acceptCover(user(tlDay), r1, brk, picks);
        RosterService.RosterView v = rosters.view(user(tlDay), l1, DAY1, "DAY");
        assertTrue(v.getBreaks().get(0).isRunning());
        assertEquals(2, v.getBreaks().get(0).getCoverCount());
        assertTrue(block(v, s1).getShortages().isEmpty());
        assertEquals("Line 2", block(v, s1).getCovers().get(0).getHomeLineName());
        // Line 2's roster says where its people are at lunch.
        RosterService.RosterView v2 = rosters.view(user(admin), l2, DAY1, "DAY");
        assertTrue(block(v2, t1).getEntries().get(0).getNotes().get(0).startsWith("Line 1 10:30-11:15"));
        // Nobody covers two places at once; the next plan does not offer them again.
        assertEquals("roster.alreadyHere", keyOf(() -> rosters.acceptCover(user(tlDay), r1, brk, picks)));
        assertEquals(0, rosters.coverPlan(user(tlDay), r1, brk, null).getSuggestions().size());
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'ROSTER_COVER'")
                .contains("cover 3003 on S1, 3005 on S2"));
    }

    // ---------------------------------------------------------------- pre-fill

    @Test
    void newDayIsPrefilledFromTheLastRoster() throws Exception {
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        // An empty roster is never copied (the line did not work with anyone).
        assertNull(rosters.view(user(tlDay), l1, DAY2, "DAY").getPrefillFrom());
        rosters.add(user(tlDay), r, "3001", null, s1);
        long w4 = person("3004", "OPERATOR", "DAY");
        cert(w4, s1, "U", LocalDate.of(2027, 6, 1)); // S1 is critical: qualified people only
        rosters.add(user(tlDay), r, "3002", null, s2);
        rosters.add(user(tlDay), r, "3003", null, b1);
        // A swap during the shift (owner, 2026-12-05: "unless workers have been swapped"):
        // w1 goes from S1 to B1 at 10:00, w4 takes S1, w3 (on B1) leaves the line.
        rosters.rotate(user(tlDay), assignment(w3), "10:00", null, null, null);
        rosters.rotate(user(tlDay), assignment(w1), "10:00", b1, "3004", null);

        // Owner, 2026-12-05: no confirming; the last roster with people is copied, draft or not.
        assertEquals(DAY1, rosters.view(user(tlDay), l1, DAY2, "DAY").getPrefillFrom().getWorkDate());

        // w2 left the company. w1 worked (marked present), so B1 goes to w1, not to w3 (B1 takes
        // one person; w3 was last there until 10:00).
        TestData.exec(ds, "UPDATE hr_common.employee SET status = 'TERMINATED' WHERE employee_id = ?", w2);
        TestData.present(ds, "employee_id = ?", w1);
        RosterService.StartResult next = rosters.start(user(tlDay), l1, DAY2, "DAY");
        assertEquals(2, next.getCopied()); // w4 on S1, w1 on B1: where they were last
        assertEquals(2, next.getSkipped()); // w2 (terminated), w3 (B1 is full)
        assertEquals(String.valueOf(s1), TestData.one(ds, "SELECT section_id FROM roster_assignment "
                + "WHERE roster_id = ? AND employee_id = ?", next.getRosterId(), w4));
        long copy = id("SELECT assignment_id FROM roster_assignment WHERE roster_id = ? AND employee_id = ?",
                next.getRosterId(), w1);
        assertEquals("COPIED", TestData.one(ds, "SELECT source FROM roster_assignment WHERE assignment_id = ?", copy));
        // A new day starts with everyone absent until the TL marks them present (2026-11-30).
        assertEquals("ABSENT", TestData.one(ds, "SELECT attendance FROM roster_assignment WHERE assignment_id = ?", copy));
        // Each person once, whole shift, on the section where they were last.
        assertEquals(String.valueOf(b1), TestData.one(ds, "SELECT section_id FROM roster_assignment WHERE assignment_id = ?", copy));
        assertEquals("720", TestData.one(ds, "SELECT slot_end FROM roster_assignment WHERE assignment_id = ?", copy));
        // The night shift does not copy the day shift.
        assertEquals(0, rosters.start(user(tlNight), l1, DAY2, "NIGHT").getCopied());
    }

    @Test
    void aDraftRosterCanBeClearedAConfirmedOneCannot() throws Exception {
        // Owner, 2026-12-01: "Clear roster" takes everyone off to start over.
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        fillAll(rosters, r); // w1 is U on S1 (setUp)
        assertEquals("roster.notAllowed", keyOf(() -> rosters.clear(user(tlNight), r)));
        assertEquals(3, rosters.clear(user(tlDay), r));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM certification WHERE employee_id = ?", w1)); // untouched
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'ROSTER_CLEAR'").contains("3 people"));
        assertEquals(0, rosters.clear(user(tlDay), r)); // nothing left

        fillAll(rosters, r);
        allPresent(r);
        rosters.confirm(user(tlDay), r);
        assertEquals("roster.clearConfirmed", keyOf(() -> rosters.clear(user(tlDay), r)));
    }

    @Test
    void eachShiftStartsItsRostersByItself() throws Exception {
        // Owner, 2026-11-30: at 6:30 AM / 6:30 PM the new shift's rosters start by themselves
        // (same people, everyone absent again); the earlier roster keeps its marks.
        long r = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        fillAll(rosters, r);
        allPresent(r);
        rosters.confirm(user(tlDay), r);

        // Owner, 2026-12-05: EVERY line gets its roster (Line 2 has no history: empty).
        assertEquals(2, rosters.startShiftRosters(DAY2, "DAY"));
        assertEquals(0, rosters.startShiftRosters(DAY2, "DAY"));   // already started: nothing twice
        assertEquals(0, rosters.view(user(admin), l2, DAY2, "DAY").getHeadcount());
        RosterService.RosterView v = rosters.view(user(tlDay), l1, DAY2, "DAY");
        assertEquals(3, v.getHeadcount());
        assertEquals(3, v.getAbsentCount());                       // everyone absent until marked
        assertNull(v.getDay().getCreatedByName());                 // started by ASPIRE, not a person
        assertEquals(3, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ? "
                + "AND attendance = 'PRESENT'", r));               // yesterday's record unchanged
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'ROSTER_START' AND actor_id IS NULL")
                .contains("started automatically at the shift start"));
        assertEquals(2, rosters.startShiftRosters(DAY2, "NIGHT")); // no night history: both empty
        assertEquals(0, rosters.view(user(tlNight), l1, DAY2, "NIGHT").getHeadcount());
    }

    @Test
    void confirmRosterStartsTheLineOnceEveryoneIsMarked() throws Exception {
        // Owner, 2026-12-10: attendance is ONE daily mark per person (present in the plant);
        // "Confirm roster · Start line" allocates the present people to this line.
        // The test clock is in DAY2's day shift, past its deadline.
        long r = rosters.start(user(tlDay), l1, DAY2, "DAY").getRosterId();
        fillAll(rosters, r);
        RosterService.RosterView v = rosters.view(user(tlDay), l1, DAY2, "DAY");
        assertFalse(v.isDone());
        assertTrue(v.isLate());
        assertEquals("roster.coverageTooLow", v.getConfirmBlockKey());  // everyone still pending: 0 %
        assertEquals("roster.coverageTooLow", keyOf(() -> rosters.confirm(user(tlDay), r)));

        rosters.setAttendance(user(tlDay), assignment(w1), "PRESENT");
        rosters.setAttendance(user(tlDay), assignment(w2), "PRESENT");
        rosters.setAttendance(user(tlDay), assignment(w3), "PRESENT");
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM attendance_mark WHERE employee_id = ? "
                + "AND attendance = 'PRESENT' AND source = 'MANUAL'", w1));
        v = rosters.view(user(tlDay), l1, DAY2, "DAY");
        assertNull(v.getConfirmBlockKey());
        assertEquals("DRAFT", v.getDay().getStatus());
        assertEquals("Line 1", rosters.confirm(user(tlDay), r));
        v = rosters.view(user(tlDay), l1, DAY2, "DAY");
        assertTrue(v.isDone());
        assertFalse(v.isLate());
        assertEquals("CONFIRMED", v.getDay().getStatus());
        assertEquals(String.valueOf(tlDay), TestData.one(ds, "SELECT confirmed_by FROM roster_day WHERE roster_id = ?", r));
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'ROSTER_CONFIRM'")
                .contains("LATE"));
        // Present people are allocated here (working on this line).
        assertEquals(3, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ? "
                + "AND attendance = 'PRESENT' AND attendance_src = 'MANUAL'", r));

        // w1 also placed on Line 2's roster: present in the plant, but working on Line 1 = Missing there.
        long r2 = rosters.start(user(admin), l2, DAY2, "DAY").getRosterId();
        rosters.add(user(admin), r2, "3001", null, t1);
        RosterEntry there = block(rosters.view(user(admin), l2, DAY2, "DAY"), t1).getEntries().get(0);
        assertTrue(there.isPlantPresent());
        assertTrue(there.isPresent());                  // Line 2 not confirmed yet: counted for now
        // The attendance list shows w1 once (the old bug: once per roster).
        AttendanceService att = new AttendanceService(ds, new TestClock(Instant.parse("2026-11-24T14:00:00Z")));
        int seen = 0;
        for (AttendanceService.Person p : att.list(user(admin)).getPeople()) {
            if (p.getEmployeeId() == w1) seen++;
        }
        assertEquals(1, seen);
        // Line 2 confirmed = w1 goes to work there and is MISSING on Line 1 from now (alarm).
        rosters.confirm(user(admin), r2);
        assertTrue(block(rosters.view(user(admin), l2, DAY2, "DAY"), t1).getEntries().get(0).isPresent());
        RosterEntry back = null;
        for (RosterEntry e : block(rosters.view(user(tlDay), l1, DAY2, "DAY"), s1).getEntries()) {
            if (e.isMissing()) back = e;
        }
        assertNotNull(back);
        assertEquals("Line 2", back.getMissingLine());
        // "Working here" brings w1 back to Line 1: missing on Line 2 instead.
        rosters.workHere(user(tlDay), back.getAssignmentId());
        boolean missingOn2 = false;
        for (RosterEntry e : block(rosters.view(user(admin), l2, DAY2, "DAY"), t1).getEntries()) {
            missingOn2 |= e.isMissing();
        }
        assertTrue(missingOn2);
    }

    // ---------------------------------------------------------------- Phase 7

    @Test
    void aLineCanBeMarkedNotRunningForOneShift() throws Exception {
        // Owner, 2026-12-03: "skip for the day, keep the roster for next time the line runs".
        long r1 = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        fillAll(rosters, r1);
        allPresent(r1);
        rosters.confirm(user(tlDay), r1);
        assertEquals("roster.notRunningConfirmed", keyOf(() -> rosters.markNotRunning(user(tlDay), l1, DAY1, "DAY")));

        long r2 = rosters.start(user(tlDay), l1, DAY2, "DAY").getRosterId(); // copies the 3 people
        assertEquals("roster.notAllowed", keyOf(() -> rosters.markNotRunning(user(tlNight), l1, DAY2, "DAY")));
        // Owner, 2026-12-10: the people STAY on it (only "Clear roster" empties a roster).
        assertEquals(3, rosters.markNotRunning(user(tlDay), l1, DAY2, "DAY"));   // 3 people kept
        assertEquals(-1, rosters.markNotRunning(user(tlDay), l1, DAY2, "DAY"));  // already: nothing changed
        assertEquals(3, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r2));
        RosterService.RosterView v = rosters.view(user(tlDay), l1, DAY2, "DAY");
        assertTrue(v.getDay().isNotRunning());
        assertFalse(v.isLate());                // never late
        assertFalse(v.isCanEdit());             // nothing to change, only "runs after all"
        assertTrue(v.isCanSetRunning());
        assertEquals(0, v.getRedCount());       // no alarms
        assertEquals("roster.isNotRunning", keyOf(() -> rosters.add(user(tlDay), r2, "3001", null, s1)));
        assertEquals("roster.isNotRunning", keyOf(() -> rosters.confirm(user(tlDay), r2)));
        // The people are free to work on another line that shift, and count as on no roster.
        long other = rosters.start(user(admin), l2, DAY2, "DAY").getRosterId();
        rosters.add(user(admin), other, "3001", null, t1);
        try (java.sql.Connection c = ds.getConnection()) {
            java.util.Set<Long> on = new com.ajinusa.aspire.dao.AttendanceDao().onAnyRoster(c, DAY2, "DAY");
            assertTrue(on.contains(w1));        // on Line 2's running roster
            assertFalse(on.contains(w2));       // only on the paused one
        }
        // Not for days long past.
        assertEquals("roster.notRunningPast",
                keyOf(() -> rosters.markNotRunning(user(tlDay), l1, DAY1.minusDays(1), "DAY")));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'ROSTER_NOT_RUNNING'"));
        // "Line started": the people kept are still there (nothing copied over them) ...
        RosterService.StartResult kept = rosters.runsAfterAll(user(tlDay), r2);
        assertEquals(3, kept.getKept());
        assertFalse(kept.isCopiedFromEarlier());
        assertEquals(3, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r2));
        // ... and paused again, "Clear roster" (the only way) still empties it.
        rosters.markNotRunning(user(tlDay), l1, DAY2, "DAY");
        assertEquals(3, rosters.clear(user(tlDay), r2));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r2));

        // Ahead of time, before the roster exists: a roster marked not running is created.
        LocalDate day3 = DAY2.plusDays(1);
        assertEquals(0, rosters.markNotRunning(user(tlDay), l1, day3, "DAY"));
        assertEquals(1, rosters.startShiftRosters(day3, "DAY")); // Line 2 only: nothing started over Line 1's
        assertTrue(rosters.view(user(tlDay), l1, day3, "DAY").getDay().isNotRunning());
        // "Runs after all": copied again from the last day the line ran (DAY1), not the day off.
        long r3 = rosters.view(user(tlDay), l1, day3, "DAY").getDay().getRosterId();
        RosterService.StartResult again = rosters.runsAfterAll(user(tlDay), r3);
        assertTrue(again.isCopiedFromEarlier());
        assertEquals(3, again.getCopied());
        assertFalse(rosters.view(user(tlDay), l1, day3, "DAY").getDay().isNotRunning());
        assertEquals("roster.isRunning", keyOf(() -> rosters.runsAfterAll(user(tlDay), r3)));
    }

    @Test
    void severalLinesCanStartOrBePausedAtOnce() throws Exception {
        // Owner, 2026-12-10: tick lines on the roster list, "Starting now" / "Line won’t start now".
        java.util.List<Long> both = java.util.Arrays.asList(l1, l2);
        RosterService.BulkRunResult r = rosters.setRunningMany(user(tlDay), both, DAY2, "DAY", true);
        assertTrue(r.getChanged().isEmpty());
        assertEquals("Line 1", r.getTooLow().get(0).getLineName());                // roster made, nobody there: 0 %
        assertEquals("roster.notAllowed", r.getFailed().get("Line 2").getKey());    // not this TL's line
        long r1 = rosters.view(user(tlDay), l1, DAY2, "DAY").getDay().getRosterId();
        assertEquals("DRAFT", rosters.view(user(tlDay), l1, DAY2, "DAY").getDay().getStatus());
        rosters.add(user(tlDay), r1, "3001", null, s1);

        r = rosters.setRunningMany(user(admin), both, DAY2, "DAY", false);
        assertEquals(2, r.getChanged().size());                                     // Line 2: created paused
        assertTrue(rosters.view(user(admin), l1, DAY2, "DAY").getDay().isNotRunning());
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r1)); // kept
        assertEquals(2, rosters.setRunningMany(user(admin), both, DAY2, "DAY", false).getUnchanged().size());

        // "Starting now": both run again (people kept) but stay below 50 % covered: not started.
        r = rosters.setRunningMany(user(admin), both, DAY2, "DAY", true);
        assertEquals(2, r.getTooLow().size());
        assertTrue(r.getChanged().isEmpty());
        assertFalse(rosters.view(user(admin), l1, DAY2, "DAY").getDay().isNotRunning());
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r1)); // still there

        // Line 1 at 2 of 3 spots: above the minimum with a gap = asked first, started once OK'd.
        rosters.setAttendance(user(admin), assignment(w1), "PRESENT");
        rosters.add(user(admin), r1, "3002", null, s2);
        rosters.setAttendance(user(admin), assignment(w2), "PRESENT");
        r = rosters.setRunningMany(user(admin), both, DAY2, "DAY", true);
        assertEquals("Line 1", r.getGaps().get(0).getLineName());
        assertEquals("empty", r.getGaps().get(0).getCoverage().getGapList().get(0)[1]); // B1
        assertEquals("Line 2", r.getTooLow().get(0).getLineName());
        assertEquals("DRAFT", rosters.view(user(admin), l1, DAY2, "DAY").getDay().getStatus());
        r = rosters.confirmMany(user(admin), java.util.Arrays.asList(r1));
        assertEquals(java.util.Arrays.asList("Line 1"), r.getChanged());
        assertEquals("CONFIRMED", rosters.view(user(admin), l1, DAY2, "DAY").getDay().getStatus());
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'ROSTER_CONFIRM'")
                .contains("started with gaps agreed: Line 1 sub: Sub section (empty)"));
        assertEquals(java.util.Arrays.asList("Line 1"),
                rosters.setRunningMany(user(admin), both, DAY2, "DAY", true).getUnchanged()); // started already
    }

    @Test
    void aLineCanBeSetToStopAtAFutureTime() throws Exception {
        // Owner, 2026-12-10: stop "Now" or at a "Future time"; running until then.
        LocalDate d = LocalDate.of(2026, 11, 25);
        TestClock clock = new TestClock(java.time.LocalDateTime.of(2026, 11, 25, 8, 0)
                .atZone(java.time.ZoneId.systemDefault()).toInstant());
        RosterService rs = new RosterService(ds, clock);
        long r = rs.start(user(tlDay), l1, d, "DAY").getRosterId();
        assertEquals("roster.stopPickTime", keyOf(() -> rs.stopLine(user(tlDay), r, "", true)));
        assertEquals("roster.stopNotLater", keyOf(() -> rs.stopLine(user(tlDay), r, "07:30", true)));
        rs.stopLine(user(tlDay), r, "12:00", true);
        RosterService.RosterView v = rs.view(user(tlDay), l1, d, "DAY");
        assertFalse(v.isStopped());                                   // still running until 12:00
        assertEquals("12:00", v.getPlannedStop());
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'ROSTER_STOP'").contains("set to stop at"));
        // Cancel a planned stop (at 11:00): restarting before it starts undoes it.
        clock.advance(java.time.Duration.ofHours(3));
        rs.restartLine(user(tlDay), r, "");
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM roster_stop WHERE roster_id = ?", r));
        assertNull(rs.view(user(tlDay), l1, d, "DAY").getPlannedStop());
        // Planned again for 12:00; at 12:30 the line is stopped.
        rs.stopLine(user(tlDay), r, "12:00", true);
        clock.advance(java.time.Duration.ofMinutes(90));
        v = rs.view(user(tlDay), l1, d, "DAY");
        assertTrue(v.isStopped());
        assertNull(v.getPlannedStop());
    }

    @Test
    void linesOfARosterGroupHaveOneRoster() throws Exception {
        // Roster groups (owner, 2026-12-04; was shared crews): Line 2 is filled on Line 1's roster.
        StructureService structure = new StructureService(ds);
        person("3004", "OPERATOR", "DAY");
        long tl2 = person("2006", "TL", "DAY");
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tl2, l2);

        // Line 2's own unconfirmed rosters with people on them (owner, 2026-12-03):
        //  - DAY1 (a shift that has ended): does not matter;
        //  - DAY2 day shift (running now, 09:00): its people join the shared roster (here cleared
        //    first; see ownRosterOfASharingLineJoinsTheSharedRoster);
        //  - the day after (not started): everyone taken off automatically.
        com.ajinusa.aspire.model.ShiftMoment now = new ClockService(ds, new TestClock(
                java.time.LocalDateTime.of(2026, 11, 24, 9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()))
                .now();
        long past = rosters.start(user(admin), l2, DAY1, "DAY").getRosterId();
        rosters.add(user(admin), past, "3003", null, t1);
        long running = rosters.start(user(admin), l2, DAY2, "DAY").getRosterId();
        rosters.clear(user(admin), running); // it copied 3003 from DAY1 (owner, 2026-12-05)
        rosters.add(user(admin), running, "3001", null, t1);
        long later = rosters.start(user(admin), l2, DAY2.plusDays(1), "DAY").getRosterId();
        rosters.clear(user(admin), later); // it copied the last roster with people (owner, 2026-12-05)
        rosters.add(user(admin), later, "3002", null, t1);
        rosters.clear(user(admin), running);
        assertTrue(structure.setCrewWith(admin, l2, l1, now));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", past));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", later));
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'LINE_CREW'")
                .contains("people taken off its own rosters not started yet: 2026-11-25 DAY"));
        assertFalse(structure.setCrewWith(admin, l2, l1));                       // nothing changed
        assertEquals("structure.crewCannotShare", keyOf(() -> structure.setCrewWith(admin, l1, l2)));
        long sub = id("SELECT line_id FROM line WHERE line_code = 'L1-SUB'");
        assertEquals("structure.crewMainOnly", keyOf(() -> structure.setCrewWith(admin, sub, l1)));

        // Line 2 opens Line 1's roster, which lists the sections of both.
        RosterService.RosterView v = rosters.view(user(tl2), l2, DAY2, "DAY");
        assertEquals(l1, v.getLine().getLineId());
        assertEquals("Line 2", v.getCrewNames());
        assertTrue(v.isCanEdit());                                               // TL of Line 2 runs it too
        long r = rosters.start(user(tl2), l2, DAY2, "DAY").getRosterId();
        assertEquals(String.valueOf(l1), TestData.one(ds, "SELECT line_id FROM roster_day WHERE roster_id = ?", r));

        // Every line of the group is filled with its own people (the TL of Line 2 may place
        // people on Line 1's sections too).
        rosters.add(user(tl2), r, "3001", null, s1);
        rosters.add(user(tl2), r, "3002", null, s2);
        allPresent(r);
        v = rosters.view(user(tlDay), l1, DAY2, "DAY");
        assertTrue(v.isGroup());
        assertFalse(v.isShared());                                               // no tabs, no crew moves
        // Roster groups (owner, 2026-12-04): every section is checked as usual (no idle lines).
        assertTrue(block(v, t1).isEmptySpot());
        assertTrue(block(v, b1).isEmptySpot());
        assertFalse(v.isIdle());
        // 2 of 4 spots covered (50 %): may start, once the person says OK to the 2 empty ones.
        assertEquals("roster.confirmGapsAsk", keyOf(() -> rosters.confirm(user(tlDay), r)));
        rosters.add(user(tl2), r, "3003", null, b1);
        rosters.add(user(tl2), r, "3004", null, t1);
        allPresent(r);
        v = rosters.view(user(tlDay), l1, DAY2, "DAY");
        assertTrue(v.getUnplacedNames().isEmpty());
        assertEquals(0, v.getEmptyCount());
        rosters.confirm(user(tlDay), r);                                         // one Confirm for both lines
        assertFalse(rosters.view(user(tlDay), l1, DAY2, "DAY").isPoolLocked());  // people can still be added
        LocalDate day3 = DAY2.plusDays(1);

        // Roster list: Line 2 is on Line 1's row; the auto-start never starts Line 2 alone.
        boolean bundledRow = false;
        for (RosterService.OverviewRow row : rosters.overview(user(admin), DAY2, "DAY")) {
            if (row.getLine().getLineId() == l2) {
                bundledRow = row.isBundled();
                assertEquals(r, row.getDay().getRosterId());
            }
            if (row.getLine().getLineId() == l1) {
                assertEquals("Line 2", row.getCrewNames());
            }
        }
        assertTrue(bundledRow);
        assertEquals(1, rosters.startShiftRosters(day3.plusDays(1), "DAY"));     // Line 1's only
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LINE_CREW'"));
    }

    @Test
    void ownRosterOfASharingLineJoinsTheSharedRoster() throws Exception {
        // Owner, 2026-12-03: Line 2 had its own confirmed roster for the shift running now;
        // after sharing Line 1's crew, its people were hidden there and "already on a roster".
        StructureService structure = new StructureService(ds);
        com.ajinusa.aspire.model.ShiftMoment now = new ClockService(ds, new TestClock(
                java.time.LocalDateTime.of(2026, 11, 24, 9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()))
                .now();
        long own = rosters.start(user(admin), l2, DAY2, "DAY").getRosterId();
        TestData.exec(ds, "UPDATE section SET max_people = 2 WHERE section_id = ?", t1);
        rosters.add(user(admin), own, "3001", null, t1);
        rosters.add(user(admin), own, "3002", null, t1);
        allPresent(own);
        rosters.confirm(user(admin), own);

        // Sharing moves them to the shared roster (created for the day), attendance kept.
        assertTrue(structure.setCrewWith(admin, l2, l1, now));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", own));
        RosterService.RosterView v = rosters.view(user(tlDay), l1, DAY2, "DAY");
        assertEquals(2, block(v, t1).getEntries().size());
        assertFalse(block(v, t1).getEntries().get(0).isAbsent());
        assertTrue(v.getOwnRosters().isEmpty());
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'LINE_CREW'")
                .contains("moved to the group roster: 2026-11-24 DAY (2 slots)"));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'ROSTER_MERGE'"));

        // Shared crews removed (owner, 2026-12-04): the shift running now is split back by
        // section: Line 2's people return to Line 2's own roster; the bundle is undone.
        assertEquals(1, structure.removeSharedCrews(admin, now));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", own));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?",
                v.getDay().getRosterId()));
        assertTrue(structure.crewWith().isEmpty());
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'LINE_CREW' "
                + "ORDER BY audit_id DESC FETCH FIRST 1 ROWS ONLY").contains("roster groups removed"));
        assertEquals(0, structure.removeSharedCrews(admin, now)); // nothing left to do
    }

    @Test
    void aLineLeavingItsRosterGroupTakesItsPeopleBack() throws Exception {
        // Owner, 2026-12-04: roster groups are set by ADMIN on the line page; "Its own roster"
        // takes a line out again: its people on the group roster of the shift running now go
        // back to its own roster; shifts that have ended keep the group roster (the record).
        StructureService structure = new StructureService(ds);
        com.ajinusa.aspire.model.ShiftMoment now = new ClockService(ds, new TestClock(
                java.time.LocalDateTime.of(2026, 11, 24, 9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()))
                .now();
        assertTrue(structure.setCrewWith(admin, l2, l1, now));
        long ended = rosters.start(user(tlDay), l1, DAY1, "DAY").getRosterId();
        rosters.add(user(tlDay), ended, "3003", null, t1);
        long r = rosters.start(user(tlDay), l1, DAY2, "DAY").getRosterId();
        rosters.clear(user(tlDay), r); // it copied 3003 from DAY1 (owner, 2026-12-05)
        rosters.add(user(tlDay), r, "3001", null, s1);
        rosters.add(user(tlDay), r, "3002", null, t1);

        assertTrue(structure.setCrewWith(admin, l2, null, now));
        assertTrue(structure.crewWith().isEmpty());
        long own = id("SELECT roster_id FROM roster_day WHERE line_id = ? AND work_date = ? AND shift_code = 'DAY'",
                l2, java.sql.Date.valueOf(DAY2));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", own));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", ended));
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'LINE_CREW' "
                + "ORDER BY audit_id DESC FETCH FIRST 1 ROWS ONLY").contains("leaves the roster group"));
        assertFalse(rosters.view(user(tlDay), l1, DAY2, "DAY").isGroup());
    }

    @Test
    void aLineOfARosterGroupCanBeMarkedNotRunningForTheDay() throws Exception {
        // Owner, 2026-12-21: MQ4a RAIL ROOF, MVa RAIL ROOF and MVa SUNROOF share one roster and some
        // days only one or two of them run. Line 2 joins Line 1's roster group.
        StructureService structure = new StructureService(ds);
        com.ajinusa.aspire.model.ShiftMoment now = new ClockService(ds, new TestClock(
                java.time.LocalDateTime.of(2026, 11, 24, 9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()))
                .now();
        assertTrue(structure.setCrewWith(admin, l2, l1, now));
        long r = rosters.start(user(admin), l1, DAY2, "DAY").getRosterId();
        RosterService.RosterView v = rosters.view(user(admin), l1, DAY2, "DAY");
        assertTrue(v.isGroup());
        assertEquals(4, v.getRequiredCount()); // S1, S2, B1 (subline) and T1 (Line 2)
        assertTrue(block(v, t1).isEmptySpot());

        // Line 2 won't run today: T1 is no longer required nor checked.
        assertEquals("Line 2", rosters.setLineRunning(user(admin), r, l2, false));
        v = rosters.view(user(admin), l1, DAY2, "DAY");
        assertEquals(3, v.getRequiredCount());
        assertTrue(block(v, t1).isLineOff());
        assertFalse(block(v, t1).isEmptySpot());
        assertFalse(block(v, s2).isLineOff());
        // Nobody can be placed on it, and the last line running cannot be marked too.
        assertEquals("roster.lineOffNoPlacing", keyOf(() -> rosters.add(user(admin), r, "3002", null, t1)));
        assertEquals("roster.lineOffLast", keyOf(() -> rosters.setLineRunning(user(admin), r, l1, false)));
        assertEquals("roster.lineOffNotGroup", keyOf(() -> rosters.setLineRunning(user(admin), r, l1 + l2 + 99, false)));

        // It runs again: checked as usual. With someone on it, it cannot be marked off.
        rosters.setLineRunning(user(admin), r, l2, true);
        assertEquals(4, rosters.view(user(admin), l1, DAY2, "DAY").getRequiredCount());
        rosters.add(user(admin), r, "3002", null, t1);
        assertEquals("roster.lineOffHasPeople", keyOf(() -> rosters.setLineRunning(user(admin), r, l2, false)));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'ROSTER_LINE_OFF'"));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM roster_line_off"));
    }

    @Test
    void moveOrSwapInOneStepAlsoBetweenTheMainLineAndASubline() throws Exception {
        // Owner, 2026-12-05: an easier way to change people already placed. 9:00 = 150 min
        // into the day shift (06:30).
        TestClock clock = new TestClock(java.time.LocalDateTime.of(2026, 11, 24, 9, 0)
                .atZone(java.time.ZoneId.systemDefault()).toInstant());
        RosterService rs = new RosterService(ds, clock);
        long r = rs.start(user(tlDay), l1, DAY2, "DAY").getRosterId();
        rs.add(user(tlDay), r, "3002", null, s2);   // main line
        rs.add(user(tlDay), r, "3003", null, b1);   // subline
        rs.setAttendance(user(tlDay), id("SELECT assignment_id FROM roster_assignment WHERE roster_id = ? "
                + "AND employee_id = ?", r, w2), "PRESENT");
        long a2 = id("SELECT assignment_id FROM roster_assignment WHERE roster_id = ? AND employee_id = ?", r, w2);
        long a3 = id("SELECT assignment_id FROM roster_assignment WHERE roster_id = ? AND employee_id = ?", r, w3);

        // Whole shift: both sections take one person and are full; a swap still goes through.
        RosterService.SwapResult swapped = rs.swap(user(tlDay), a2, b1, a3, true);
        assertEquals(2, swapped.getMoved().size());
        // Not certified on their new (non-critical) sections: the certify pop-up asks for both,
        // as after "Add all" (owner, 2026-12-05).
        assertEquals(2, rs.toCertify(r, swapped.getMoved()).size());
        assertEquals(String.valueOf(b1), TestData.one(ds, "SELECT section_id FROM roster_assignment WHERE assignment_id = ?", a2));
        assertEquals(String.valueOf(s2), TestData.one(ds, "SELECT section_id FROM roster_assignment WHERE assignment_id = ?", a3));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r));

        // A critical section takes qualified people only, also this way; nothing changes.
        assertEquals("roster.criticalNotQualified", keyOf(() -> rs.swap(user(tlDay), a2, s1, null, false)));
        // Moving onto a full section without swapping is refused.
        assertEquals("roster.sectionFull", keyOf(() -> rs.swap(user(tlDay), a2, s2, null, true)));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r));

        // From now: the time before stays on record where they were; attendance (one daily
        // mark, owner 2026-12-10) goes with them.
        rs.swap(user(tlDay), a2, s2, a3, false);
        assertEquals(4, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE roster_id = ?", r));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE employee_id = ? "
                + "AND section_id = ? AND slot_end = 150", w2, b1));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE employee_id = ? "
                + "AND section_id = ? AND slot_start = 150", w2, s2));
        boolean presentOnS2 = false;
        for (RosterEntry e : block(rs.view(user(tlDay), l1, DAY2, "DAY"), s2).getEntries()) {
            presentOnS2 |= e.getEmployeeId() == w2 && e.isPresent();
        }
        assertTrue(presentOnS2);
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM roster_assignment WHERE employee_id = ? "
                + "AND section_id = ? AND slot_start = 150", w3, b1));
        assertEquals("roster.swapSame", keyOf(() -> rs.swap(user(tlDay), a2, b1, null, false)));
        // Not this user's roster: no.
        assertEquals("roster.notAllowed", keyOf(() -> rs.swap(user(tlNight), a3, b1, null, true)));
    }

    @Test
    void theAttendanceListIncludesForkliftDrivers() throws Exception {
        // Owner, 2026-12-05: forklift drivers are marked on the attendance list too.
        TestClock clock = new TestClock(java.time.LocalDateTime.of(2026, 11, 24, 9, 0)
                .atZone(java.time.ZoneId.systemDefault()).toInstant());
        RosterService rs = new RosterService(ds, clock);
        AttendanceService att = new AttendanceService(ds, clock);
        DriverService drv = new DriverService(ds, clock);
        long d = person("4001", "OPERATOR", "DAY");
        drv.addToPool(user(admin), null, d);
        TestData.trainingCert(ds, d, "FORKLIFT", admin);
        java.util.Map<String, Long> choice = new java.util.LinkedHashMap<String, Long>();
        choice.put(l1 + ":DAY", d);
        drv.saveAssignments(user(admin), choice);
        long r = rs.start(user(tlDay), l1, DAY2, "DAY").getRosterId(); // the line's driver is placed

        AttendanceService.Person driver = null;
        for (AttendanceService.Person p : att.list(user(tlDay)).getPeople()) {
            driver = p.isDriver() ? p : driver;
        }
        assertEquals(d, driver.getEmployeeId());
        assertEquals("Line 1", driver.getLinesText());
        assertTrue(driver.isPending());
        assertTrue(driver.isEditable());
        assertEquals(1, att.markAllPresent(user(tlDay), r));
        boolean present = false;
        for (AttendanceService.Person p : att.list(user(tlDay)).getPeople()) {
            present |= p.isDriver() && p.isPresent();
        }
        assertTrue(present);
    }

    @Test
    void theAttendanceListMarksPeopleOnAndOffTheRosters() throws Exception {
        // Owner, 2026-12-05 (no ADP API): the TL/SV marks who is here, then shuffles manpower.
        TestClock clock = new TestClock(java.time.LocalDateTime.of(2026, 11, 24, 9, 0)
                .atZone(java.time.ZoneId.systemDefault()).toInstant());
        RosterService rs = new RosterService(ds, clock);
        AttendanceService att = new AttendanceService(ds, clock);
        long r = rs.start(user(tlDay), l1, DAY2, "DAY").getRosterId();
        rs.add(user(tlDay), r, "3001", null, s1);
        rs.add(user(tlDay), r, "3002", null, s2);

        // On no roster: only the day shift's assembly department is listed (owner, 2026-12-05).
        long w4 = person("3004", "OPERATOR", "DAY");
        TestData.exec(ds, "UPDATE hr_common.employee SET department = 'AM Assembly' WHERE employee_id = ?", w3);
        TestData.exec(ds, "UPDATE hr_common.employee SET department = 'Maintenance' WHERE employee_id = ?", w4);
        AttendanceService.AttendanceList list = att.list(user(tlDay));
        AttendanceService.LineList line = null;
        for (AttendanceService.LineList l : list.getLines()) {
            line = l.getLineId() == l1 ? l : line;
        }
        assertEquals(2, line.getPeople().size());
        assertEquals(2, line.getPendingCount());
        assertTrue(line.isCanMarkAll());
        assertEquals(0, list.getMarked());
        boolean w3Free = false;
        for (com.ajinusa.aspire.dao.AttendanceDao.Unplaced u : list.getUnplaced()) {
            w3Free |= u.getEmployeeId() == w3;
        }
        assertTrue(w3Free);                                                     // on no roster yet
        for (com.ajinusa.aspire.dao.AttendanceDao.Unplaced u : list.getUnplaced()) {
            assertTrue(u.getEmployeeId() != w4);                                 // another department
        }
        assertEquals("error.invalidInput", keyOf(() -> att.markUnplaced(user(tlDay), w4, "PRESENT")));

        // Someone on no roster: the mark is kept, and goes with them when placed.
        att.markUnplaced(user(tlDay), w3, "PRESENT");
        assertEquals("PRESENT", TestData.one(ds, "SELECT attendance FROM attendance_mark WHERE employee_id = ?", w3));
        assertEquals(2, att.markAllPresent(user(tlDay), r));                    // one tap for the roster
        assertEquals(2, att.list(user(tlDay)).getPresent());
        rs.add(user(tlDay), r, "3003", null, b1);
        assertTrue(block(rs.view(user(tlDay), l1, DAY2, "DAY"), b1).getEntries().get(0).isPlantPresent());
        assertEquals("attendance.onRosterNow", keyOf(() -> att.markUnplaced(user(tlDay), w3, "ABSENT")));
        // Marked absent on the roster later: the list mark follows (never out of date).
        rs.setAttendance(user(tlDay), id("SELECT assignment_id FROM roster_assignment WHERE roster_id = ? "
                + "AND employee_id = ?", r, w3), "ABSENT");
        assertEquals("ABSENT", TestData.one(ds, "SELECT attendance FROM attendance_mark WHERE employee_id = ?", w3));
        assertEquals("roster.notAllowed", keyOf(() -> att.list(user(w1))));     // operators: no
        // One audit per mark: w3 on the list, the two "mark all", w3 absent from the roster.
        assertEquals(4, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'ATTENDANCE_MARK'"));
    }
}