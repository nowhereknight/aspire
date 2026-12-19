package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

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
 * Management matrix: a TL per line per shift; sublines follow their main line's TL
 * unless they have their own; rights (roster sections, certifications) follow.
 *
 * Plant: L1 (S1) with subline L1-SUB (B1); L2 (T1).
 * tlA (DAY, SV svA) and tlB (DAY, SV svB); tlN (NIGHT).
 */
class LeadershipServiceTest {

    /** Quality, Safety, Cycle time, Standard work: every assessment is rated (owner, 2026-11-30). */
    private static final java.util.List<String> RATED = java.util.Arrays.asList("GOOD", "GOOD", "GOOD", "GOOD");

    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 23);

    private DataSource ds;
    private LeadershipService leaders;
    private RosterService rosters;
    private CertificationService certs;
    private long admin;
    private long svA;
    private long svB;
    private long tlA;
    private long tlB;
    private long tlN;
    private long worker;
    private long l1;
    private long sub;
    private long s1;
    private long b1;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        TestClock clock = new TestClock(Instant.parse("2026-11-23T14:00:00Z"));
        leaders = new LeadershipService(ds);
        rosters = new RosterService(ds, clock);
        certs = new CertificationService(ds, clock);
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name\n"
                + "L1,Line 1,,S1,Section 1\n"
                + "L1-SUB,Line 1 sub,L1,B1,Sub section\n"
                + "L2,Line 2,,T1,Other section\n"), "p.csv", admin, "UPLOAD");
        l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");
        sub = id("SELECT line_id FROM line WHERE line_code = 'L1-SUB'");
        s1 = id("SELECT section_id FROM section WHERE section_code = 'S1'");
        b1 = id("SELECT section_id FROM section WHERE section_code = 'B1'");
        svA = person("2001", "SV", null);
        svB = person("2002", "SV", null);
        tlA = person("2003", "TL", "DAY");
        tlB = person("2004", "TL", "DAY");
        tlN = person("2005", "TL", "NIGHT");
        worker = person("3001", "OPERATOR", "DAY");
        TestData.exec(ds, "UPDATE aspire_employee SET supervisor_id = ? WHERE employee_id = ?", svA, tlA);
        TestData.exec(ds, "UPDATE aspire_employee SET supervisor_id = ? WHERE employee_id = ?", svB, tlB);
        // Supervisors come from areas: line 1 (and its subline) is in area A, svA on days.
        TestData.area(ds, "A", "DAY", svA, l1);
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

    private int save(Object... lineShiftTl) throws Exception {
        Map<String, Long> m = new LinkedHashMap<String, Long>();
        for (int i = 0; i < lineShiftTl.length; i += 3) {
            m.put(lineShiftTl[i] + ":" + lineShiftTl[i + 1], (Long) lineShiftTl[i + 2]);
        }
        return leaders.save(admin, m);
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

    @Test
    void sublinesFollowTheirMainLineUnlessTheyHaveTheirOwnTeamLeader() throws Exception {
        assertEquals(1, save(l1, "DAY", tlA));
        // The subline follows: tlA and their SV manage both.
        assertTrue(user(tlA).leads(l1, "DAY") && user(tlA).leads(sub, "DAY"));
        assertTrue(user(svA).leads(sub, "DAY"));
        LeadershipService.Matrix m = leaders.matrix();
        LeadershipService.Cell subDay = m.getRows().get(1).getCells().get(0);
        assertNull(subDay.getOwn());
        assertEquals(tlA, subDay.getEffective().getEmployeeId());
        assertEquals(svA, subDay.getSupervisor().getEmployeeId()); // from the area

        // Give the subline its own TL: tlB now; tlA keeps the main line only.
        assertEquals(1, save(l1, "DAY", tlA, sub, "DAY", tlB)); // unchanged cell not counted
        assertTrue(user(tlB).leads(sub, "DAY"));
        assertFalse(user(tlB).leads(l1, "DAY"));
        assertFalse(user(tlA).leads(sub, "DAY"));
        // The supervisor is still the area's (svA), not the one tlB reports to (svB).
        assertTrue(user(svA).leads(sub, "DAY") && !user(svB).leads(sub, "DAY"));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LEADER_UPDATE'"));

        // Back to "same as main line".
        save(sub, "DAY", null);
        assertTrue(user(tlA).leads(sub, "DAY"));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM leader_line WHERE employee_id = ?", tlB));
    }

    @Test
    void onlyActiveTeamLeadersOfThatShiftCanBeChosenAndTheOldOneIsReplaced() throws Exception {
        assertEquals("leaders.badChoice", keyOf(() -> save(l1, "DAY", tlN)));     // night TL on day shift
        assertEquals("leaders.badChoice", keyOf(() -> save(l1, "DAY", worker)));  // not a TL
        save(l1, "DAY", tlA);
        save(l1, "DAY", tlB);
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM leader_line WHERE employee_id = ?", tlA));
        assertTrue(user(tlB).leads(l1, "DAY"));
        save(l1, "NIGHT", tlN);   // the same line has a different TL at night
        assertTrue(user(tlN).leads(l1, "NIGHT") && user(tlN).leads(sub, "NIGHT"));
    }

    @Test
    void rosterSectionsAndCertificationsFollowTheMatrix() throws Exception {
        save(l1, "DAY", tlA, sub, "DAY", tlB);
        // Both may open the line's roster; each changes only their own sections.
        long r = rosters.start(user(tlB), l1, DAY1, "DAY").getRosterId();
        rosters.add(user(tlA), r, "3001", null, s1);
        assertEquals("roster.notYourSection", keyOf(() -> rosters.add(user(tlB), r, "2004", null, s1)));
        rosters.add(user(tlB), r, "2004", null, b1);
        RosterService.RosterView v = rosters.view(user(tlB), l1, DAY1, "DAY");
        assertFalse(v.getSections().get(0).isEditable());
        assertTrue(v.getSections().get(1).isEditable());
        assertEquals("Test2004, Person", v.getSections().get(1).getManagerName());
        long a = id("SELECT assignment_id FROM roster_assignment WHERE employee_id = ?", worker);
        assertEquals("roster.notYourSection", keyOf(() -> rosters.setAttendance(user(tlB), a, "ABSENT")));

        // Certifications: the subline's TL assesses on the subline, the main line's TL does not.
        assertEquals("cert.notAllowed", keyOf(() -> certs.assess(user(tlA), worker, b1, "I", RATED, null)));
        certs.assess(user(tlB), worker, b1, "I", RATED, null);
        certs.assess(user(tlA), worker, s1, "I", RATED, null);
    }
}
