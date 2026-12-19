package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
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

/**
 * Coverage finder and single points of failure (Phase 5, CLAUDE.md "Coverage finder").
 *
 * Plant: L1 (S1 critical, min 2; S2 not critical), L2 (T1 critical, min 3 by default).
 * "Today" = 2026-12-01 07:00, day shift.
 */
class CoverageServiceTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 1);

    private DataSource ds;
    private TestClock clock;
    private CoverageService coverage;
    private RosterService rosters;
    private long admin;
    private long l1;
    private long l2;
    private long s1;
    private long s2;
    private long t1;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        clock = new TestClock(LocalDateTime.of(2026, 12, 1, 7, 0).atZone(ZoneId.systemDefault()).toInstant());
        coverage = new CoverageService(ds, clock);
        rosters = new RosterService(ds, clock);
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,,S1,Section 1,ST1,Station 1\n"
                + "L1,Line 1,,S2,Section 2,ST2,Station 2\n"
                + "L2,Line 2,,T1,Other section,TT1,Station T\n"), "p.csv", admin, "UPLOAD");
        l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");
        l2 = id("SELECT line_id FROM line WHERE line_code = 'L2'");
        s1 = id("SELECT section_id FROM section WHERE section_code = 'S1'");
        s2 = id("SELECT section_id FROM section WHERE section_code = 'S2'");
        t1 = id("SELECT section_id FROM section WHERE section_code = 'T1'");
        TestData.exec(ds, "UPDATE station SET critical_yn = 'Y', critical_reason = 'test' WHERE station_code IN ('ST1', 'TT1')");
        TestData.exec(ds, "UPDATE section SET min_qualified = 2 WHERE section_id = ?", s1);
        TestData.exec(ds, "UPDATE section SET min_qualified = 3 WHERE section_id = ?", t1);
    }

    private long person(String associateId, String shift, String status) throws Exception {
        long id = TestData.employee(ds, associateId, "OPERATOR", status, null);
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = ? WHERE employee_id = ?", shift, id);
        return id;
    }

    /** An ACTIVE certification approved 2026-06-01, expiring on the given date. */
    private void cert(long employeeId, long sectionId, String level, LocalDate expires) throws Exception {
        TestData.exec(ds, "INSERT INTO certification (employee_id, section_id, level_code, status, assessed_by, "
                + "assessed_at, approved_on, expires_on) VALUES (?, ?, ?, 'ACTIVE', ?, CURRENT_TIMESTAMP, "
                + "DATE '2026-06-01', ?)", employeeId, sectionId, level, admin, java.sql.Date.valueOf(expires));
    }

    private long id(String sql, Object... params) throws Exception {
        return Long.parseLong(TestData.one(ds, sql, params));
    }

    private CurrentUser user(long employeeId) throws Exception {
        try (Connection c = ds.getConnection()) {
            return new EmployeeDao().loadCurrentUser(c, employeeId);
        }
    }

    private static List<String> ids(List<CoverageService.Candidate> list) {
        List<String> out = new ArrayList<String>();
        for (CoverageService.Candidate c : list) {
            out.add(c.getAssociateId());
        }
        return out;
    }

    @Test
    void whoCanCoverASectionFreeAndExperiencedPeopleFirst() throws Exception {
        LocalDate later = LocalDate.of(2027, 6, 1);
        long free = person("3001", "DAY", "ACTIVE");        // U, clocked in, on no roster
        long nonCrit = person("3002", "DAY", "ACTIVE");     // O, present on S2 (not critical)
        long onCrit = person("3003", "DAY", "ACTIVE");      // U, present on T1 (critical)
        long away = person("3004", "DAY", "ACTIVE");        // U, not at work
        long expired = person("3005", "DAY", "ACTIVE");     // U but expired: not listed
        long learner = person("3006", "NIGHT", "ACTIVE");   // L: "with supervision"
        long trainee = person("3007", "DAY", "ACTIVE");     // I: not listed
        long gone = person("3008", "DAY", "TERMINATED");    // terminated: never listed
        cert(free, s1, "U", later);
        cert(nonCrit, s1, "O", later);
        cert(onCrit, s1, "U", later);
        cert(away, s1, "U", LocalDate.of(2026, 12, 20));   // expires within 30 days
        cert(expired, s1, "U", LocalDate.of(2026, 11, 30));
        cert(learner, s1, "L", later);
        cert(trainee, s1, "I", later);
        cert(gone, s1, "U", later);
        cert(onCrit, t1, "U", later); // T1 is critical: qualified people only (owner, 2026-12-03)

        // A week ago, 3003 worked on S1 (confirmed roster) and 3004 on S2.
        long old = rosters.start(user(admin), l1, D.minusDays(7), "DAY").getRosterId();
        rosters.add(user(admin), old, "3003", null, s1);
        rosters.add(user(admin), old, "3004", null, s2);
        TestData.present(ds, "roster_id = ?", old);
        rosters.confirm(user(admin), old);

        // Today: 3002 on S2, 3003 on T1 (both present); 3001 only clocked in.
        long r1 = rosters.start(user(admin), l1, D, "DAY").getRosterId();
        TestData.exec(ds, "DELETE FROM roster_assignment WHERE roster_id = ?", r1); // not last week's crew
        rosters.add(user(admin), r1, "3002", null, s2);
        long r2 = rosters.start(user(admin), l2, D, "DAY").getRosterId();
        rosters.add(user(admin), r2, "3003", null, t1);
        TestData.present(ds, "work_date = ?", java.sql.Date.valueOf(D));
        new PunchImportService(ds, clock).importCsv(new StringReader(
                "Associate ID,Date,Clock In\n3001,12/01/2026,6:20 AM\n"), "atd.csv", admin, "UPLOAD");

        // By line (owner, 2026-12-02): every section of Line 1, in order.
        CoverageService.LineCoverage lc = coverage.forLine(l1, D, "DAY");
        assertEquals(2, lc.getSections().size());
        assertEquals(s2, lc.getSections().get(1).getSection().getSectionId());
        CoverageService.Coverage cov = lc.getSections().get(0);
        assertEquals(s1, cov.getSection().getSectionId());
        assertEquals(java.util.Arrays.asList("3001", "3002", "3003", "3004"), ids(cov.getQualified()));
        assertEquals(java.util.Arrays.asList("3006"), ids(cov.getSupervised()));
        CoverageService.Candidate first = cov.getQualified().get(0);
        assertTrue(first.isPresent() && first.isFree());
        assertEquals("06:20", first.getClockIn());
        CoverageService.Candidate third = cov.getQualified().get(2);
        assertTrue(third.isOnCritical());
        assertEquals("Line 2: Other section", third.getPlacedOn().get(0));
        assertEquals("2026-11-24", third.getLastDayText());
        assertEquals(1, third.getDays());
        CoverageService.Candidate fourth = cov.getQualified().get(3);
        assertFalse(fourth.isPresent());
        assertTrue(fourth.isExpiringSoon());
        assertEquals(3, cov.getQualifiedPresent());
        assertFalse(cov.isUnderCovered()); // critical, minimum 2, 3 at work
        // Line 2's critical section has nobody qualified: under-covered.
        assertTrue(coverage.forLine(l2, D, "DAY").getSections().get(0).isUnderCovered());
    }

    @Test
    void criticalSectionsBelowTheirMinimumPerShift() throws Exception {
        long a = person("3001", "DAY", "ACTIVE");
        long b = person("3002", "DAY", "ACTIVE");
        long c = person("3003", "NIGHT", "ACTIVE");
        long d = person("3004", null, "ACTIVE");
        long e = person("3005", "NIGHT", "ACTIVE");
        cert(a, s1, "U", LocalDate.of(2027, 6, 1));
        cert(b, s1, "O", LocalDate.of(2026, 12, 15));      // expiring soon
        cert(c, s1, "U", LocalDate.of(2026, 11, 1));       // expired: not counted
        cert(d, s1, "U", LocalDate.of(2027, 6, 1));        // no shift on record
        cert(e, s1, "L", LocalDate.of(2027, 6, 1));        // L does not count
        cert(a, s2, "U", LocalDate.of(2027, 6, 1));        // S2 is not critical: not listed

        CoverageService.Risks risks = coverage.risks();
        assertEquals(2, risks.getRows().size());
        // T1 (nobody, minimum 3) is worse than S1, so it comes first.
        assertEquals(t1, risks.getRows().get(0).getSectionId());
        assertEquals(3, risks.getRows().get(0).getWorstGap());
        CoverageService.Risk r = risks.getRows().get(1);
        assertEquals(s1, r.getSectionId());
        int day = risks.getShifts().get(0).getCode().equals("DAY") ? 0 : 1;
        assertEquals(2, r.getPerShift().get(day)[0]);
        assertEquals(1, r.getPerShift().get(day)[1]);
        assertEquals(0, r.getPerShift().get(1 - day)[0]);
        assertEquals(1, r.getNoShift());
        assertTrue(r.isBelowMinimum()); // night shift has nobody
        assertEquals(2, risks.getShortCount());
    }

    @Test
    void trainingsCountInTheCoverageFinderRisksAndMatrix() throws Exception {
        // Owner, 2026-12-10: a station of S2 needs CO2 welding. A U/O on S2 without a valid
        // certificate is shown apart and never counted as qualified there.
        TestData.exec(ds, "INSERT INTO station_training (station_id, training_id) SELECT st.station_id, "
                + "t.training_id FROM station st, training t WHERE st.station_code = 'ST2' AND t.code = 'CO2_WELDING'");
        long trained = person("3001", "DAY", "ACTIVE");
        long untrained = person("3002", "DAY", "ACTIVE");
        cert(trained, s2, "U", LocalDate.of(2027, 6, 1));
        cert(untrained, s2, "O", LocalDate.of(2027, 6, 1));
        TestData.trainingCert(ds, trained, "CO2_WELDING", admin);

        // Coverage finder.
        CoverageService.Coverage cov = coverage.forLine(l1, D, "DAY").getSections().get(1);
        assertEquals(s2, cov.getSection().getSectionId());
        assertTrue(cov.isNeedsTraining());
        assertEquals(java.util.Arrays.asList("3001"), ids(cov.getQualified()));
        assertEquals(java.util.Arrays.asList("3002"), ids(cov.getUntrained()));
        assertEquals(1, cov.getUntrained().get(0).getMissingTrainings().size());

        // Single points of failure: S2 is listed now (it works like a critical section), 1 on days.
        CoverageService.Risks risks = coverage.risks();
        CoverageService.Risk r2 = null;
        for (CoverageService.Risk r : risks.getRows()) {
            r2 = r.getSectionId() == s2 ? r : r2;
        }
        assertTrue(r2 != null && !r2.getTrainings().isEmpty());
        int day = risks.getShifts().get(0).getCode().equals("DAY") ? 0 : 1;
        assertEquals(1, r2.getPerShift().get(day)[0]);

        // Training matrix: the cell is shown, marked, and not counted.
        ReportService.Matrix m = new ReportService(ds, clock).matrix(l1, null);
        ReportService.Column col = m.getColumns().get(1);
        assertEquals(1, col.getQualifiedCount());
        assertTrue(col.isHasMinimum());
        for (ReportService.Row row : m.getRows()) {
            ReportService.Cell cell = row.getCells().get(s2);
            assertEquals(row.getEmployeeId() == untrained, cell.isUntrained());
            assertEquals(row.getEmployeeId() == trained, cell.isQualified());
        }
    }

    @Test
    void daysDrivenAreOnTheWorkerRecord() throws Exception {
        // Owner, 2026-12-10: forklift driving shows with the days worked (confirmed roster, marked present).
        long driver = person("3009", "DAY", "ACTIVE");
        long r = rosters.start(user(admin), l1, D.minusDays(3), "DAY").getRosterId();
        TestData.exec(ds, "INSERT INTO roster_driver (roster_id, work_date, shift_code, line_id, employee_id, "
                + "slot_start, slot_end, updated_at) VALUES (?, ?, 'DAY', ?, ?, 0, 720, CURRENT_TIMESTAMP)",
                r, java.sql.Date.valueOf(D.minusDays(3)), l1, driver);
        TestData.exec(ds, "INSERT INTO attendance_mark (work_date, shift_code, employee_id, attendance, marked_at) "
                + "VALUES (?, 'DAY', ?, 'PRESENT', CURRENT_TIMESTAMP)", java.sql.Date.valueOf(D.minusDays(3)), driver);
        ReportService reports = new ReportService(ds, clock);
        assertTrue(reports.daysWorked(driver).isEmpty()); // roster not confirmed yet
        TestData.exec(ds, "UPDATE roster_day SET status = 'CONFIRMED' WHERE roster_id = ?", r);
        List<com.ajinusa.aspire.dao.ReportDao.DaysWorked> dw = reports.daysWorked(driver);
        assertEquals(1, dw.size());
        assertTrue(dw.get(0).isDriver());
        assertEquals("Line 1", dw.get(0).getLineName());
        assertEquals(1, dw.get(0).getDays());
    }
}
