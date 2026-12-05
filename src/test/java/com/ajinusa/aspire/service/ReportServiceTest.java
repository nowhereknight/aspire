package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestClock;
import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.ReportDao;
import com.ajinusa.aspire.model.CurrentUser;

/**
 * Reports (Phase 6): line training matrix, expiring certifications, days worked.
 *
 * Plant: L1 (S1 critical, min 2; S2) with subline SUB (X1), and L2 (T1).
 * "Today" = 2026-12-01 07:00.
 */
class ReportServiceTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 1);
    private static final LocalDate LATER = LocalDate.of(2027, 6, 1);

    private DataSource ds;
    private ReportService reports;
    private RosterService rosters;
    private long admin;
    private long l1;
    private long sub;
    private long s1;
    private long s2;
    private long x1;
    private long t1;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        TestClock clock = new TestClock(LocalDateTime.of(2026, 12, 1, 7, 0).atZone(ZoneId.systemDefault()).toInstant());
        reports = new ReportService(ds, clock);
        rosters = new RosterService(ds, clock);
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,,S1,Section 1,ST1,Station 1\n"
                + "L1,Line 1,,S2,Section 2,ST2,Station 2\n"
                + "SUB,Sub line,L1,X1,Sub section,SX1,Station X\n"
                + "L2,Line 2,,T1,Other section,TT1,Station T\n"), "p.csv", admin, "UPLOAD");
        l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");
        sub = id("SELECT line_id FROM line WHERE line_code = 'SUB'");
        s1 = id("SELECT section_id FROM section WHERE section_code = 'S1'");
        s2 = id("SELECT section_id FROM section WHERE section_code = 'S2'");
        x1 = id("SELECT section_id FROM section WHERE section_code = 'X1'");
        t1 = id("SELECT section_id FROM section WHERE section_code = 'T1'");
        TestData.exec(ds, "UPDATE station SET critical_yn = 'Y', critical_reason = 'test' WHERE station_code = 'ST1'");
        TestData.exec(ds, "UPDATE section SET min_qualified = 2 WHERE section_id = ?", s1);
    }

    private long person(String associateId, String shift, String status) throws Exception {
        long id = TestData.employee(ds, associateId, "OPERATOR", status, null);
        TestData.exec(ds, "UPDATE employee SET shift_code = ? WHERE employee_id = ?", shift, id);
        return id;
    }

    private void cert(long employeeId, long sectionId, String level, String status, LocalDate expires) throws Exception {
        TestData.exec(ds, "INSERT INTO certification (employee_id, section_id, level_code, status, assessed_by, "
                + "assessed_at, approved_on, expires_on) VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP, ?, ?)",
                employeeId, sectionId, level, status, admin,
                "PENDING".equals(status) ? null : java.sql.Date.valueOf(LocalDate.of(2026, 6, 1)),
                expires == null ? null : java.sql.Date.valueOf(expires));
    }

    private long id(String sql, Object... params) throws Exception {
        return Long.parseLong(TestData.one(ds, sql, params));
    }

    private CurrentUser user(long employeeId) throws Exception {
        try (Connection c = ds.getConnection()) {
            return new EmployeeDao().loadCurrentUser(c, employeeId);
        }
    }

    @Test
    void lineTrainingMatrix() throws Exception {
        long a = person("3001", "DAY", "ACTIVE");
        long b = person("3002", "NIGHT", "ACTIVE");
        long c = person("3003", null, "ACTIVE");
        long gone = person("3004", "DAY", "TERMINATED");
        long other = person("3005", "DAY", "ACTIVE");
        cert(a, s1, "U", "ACTIVE", LATER);
        cert(a, s2, "L", "ACTIVE", LATER);
        cert(a, s2, "U", "PENDING", null);                       // waiting: shown as "-> U"
        cert(a, x1, "O", "ACTIVE", LocalDate.of(2026, 12, 20));  // subline, expires soon
        cert(b, s1, "O", "ACTIVE", LocalDate.of(2026, 11, 1));   // expired: not qualified
        cert(c, s1, "U", "ACTIVE", LATER);                       // no shift on record
        cert(gone, s1, "U", "ACTIVE", LATER);                    // terminated: not shown
        cert(other, t1, "U", "ACTIVE", LATER);                   // another line: not shown
        TestData.exec(ds, "INSERT INTO certification (employee_id, section_id, level_code, status, assessed_by, "
                + "assessed_at, approved_on, expires_on, voided_by, void_reason_code) VALUES (?, ?, 'O', 'VOIDED', ?, "
                + "CURRENT_TIMESTAMP, DATE '2026-01-01', DATE '2027-01-01', ?, 'OTHER')", c, s2, admin, admin); // history: ignored

        ReportService.Matrix m = reports.matrix(sub, null);      // a subline opens its main line
        assertEquals(l1, m.getMainLine().getLineId());
        assertEquals(3, m.getColumns().size());                  // S1, S2, then the subline's X1
        assertEquals(x1, m.getColumns().get(2).getSection().getSectionId());
        assertEquals(2, m.getLineGroups().size());
        assertEquals(2, m.getLineGroups().get(0).getSpan());
        assertEquals(3, m.getRows().size());

        ReportService.Row ra = null;
        ReportService.Row rb = null;
        for (ReportService.Row r : m.getRows()) {
            if (r.getEmployeeId() == a) { ra = r; }
            if (r.getEmployeeId() == b) { rb = r; }
        }
        assertEquals("U", ra.getCells().get(s1).getLevelCode());
        assertEquals("L", ra.getCells().get(s2).getLevelCode());
        assertEquals("U", ra.getCells().get(s2).getPendingLevel());
        assertTrue(ra.getCells().get(x1).isExpiringSoon());
        assertEquals(2, ra.getQualifiedCount());                 // S1 (U) and X1 (O)
        assertTrue(rb.getCells().get(s1).isExpired());
        assertFalse(rb.getCells().get(s1).isQualified());

        // S1: a and c qualified = minimum 2: fine. S2 (not critical) never "below".
        assertEquals(2, m.getColumns().get(0).getQualifiedCount());
        assertFalse(m.getColumns().get(0).isBelowMinimum());
        assertFalse(m.getColumns().get(1).isBelowMinimum());

        // Night shift: b (night) and c (no shift); S1 has nobody qualified -> below minimum.
        ReportService.Matrix night = reports.matrix(l1, "NIGHT");
        assertEquals(2, night.getRows().size());
        assertEquals(1, night.getColumns().get(0).getQualifiedCount());
        assertTrue(night.getColumns().get(0).isBelowMinimum());
    }

    @Test
    void expiringCertificationsByLine() throws Exception {
        long a = person("3001", "DAY", "ACTIVE");
        long b = person("3002", "DAY", "ACTIVE");
        long gone = person("3003", "DAY", "TERMINATED");
        cert(a, s1, "U", "ACTIVE", LocalDate.of(2026, 12, 20));  // 19 days left
        cert(a, x1, "O", "ACTIVE", LocalDate.of(2026, 11, 20));  // expired 11 days ago (subline)
        cert(a, x1, "O", "PENDING", null);                       // ... renewal waiting
        cert(b, t1, "U", "ACTIVE", LocalDate.of(2026, 12, 2));   // Line 2
        cert(b, s2, "U", "ACTIVE", LATER);                       // not soon
        cert(gone, s1, "U", "ACTIVE", LocalDate.of(2026, 12, 5));

        ReportService.ExpiringReport all = reports.expiring(null);
        assertEquals(30, all.getWarningDays());
        assertEquals(1, all.getExpiredCount());
        assertEquals(2, all.getSoonCount());
        assertEquals(2, all.getGroups().size());
        ReportService.ExpiringGroup g1 = all.getGroups().get(0);
        assertEquals("Line 1", g1.getLineName());
        assertEquals(2, g1.getItems().size());
        ReportService.ExpiringItem expired = g1.getItems().get(0);
        assertTrue(expired.isExpired());
        assertEquals(11, expired.getDaysAgo());
        assertTrue(expired.isSubline());
        assertTrue(expired.isRecertWaiting());
        assertEquals(19, g1.getItems().get(1).getDaysLeft());
        assertFalse(g1.getItems().get(1).isRecertWaiting());

        // One line only (its sublines included).
        assertEquals(1, reports.expiring(l1).getGroups().size());
        assertEquals(2, reports.expiring(l1).getGroups().get(0).getItems().size());
    }

    @Test
    void daysWorkedPerSectionOnConfirmedRosters() throws Exception {
        person("3001", "DAY", "ACTIVE");
        long w = id("SELECT employee_id FROM employee WHERE associate_id = '3001'");
        // Line 2 has one section, so confirming needs only this one person.
        long l2 = id("SELECT line_id FROM line WHERE line_code = 'L2'");
        for (int back : new int[] {7, 14}) {
            long r = rosters.start(user(admin), l2, D.minusDays(back), "DAY").getRosterId();
            TestData.exec(ds, "DELETE FROM roster_assignment WHERE roster_id = ?", r);
            rosters.add(user(admin), r, "3001", null, t1);
            TestData.exec(ds, "UPDATE roster_assignment SET attendance = 'PRESENT', attendance_src = 'MANUAL' "
                    + "WHERE roster_id = ?", r);
            rosters.confirm(user(admin), r);
        }
        // A draft roster (not confirmed) does not count.
        long draft = rosters.start(user(admin), l1, D.minusDays(1), "DAY").getRosterId();
        TestData.exec(ds, "DELETE FROM roster_assignment WHERE roster_id = ?", draft);
        rosters.add(user(admin), draft, "3001", null, s2);

        List<ReportDao.DaysWorked> days = reports.daysWorked(w);
        assertEquals(1, days.size());
        assertEquals("Other section", days.get(0).getSectionName());
        assertEquals("Line 2", days.get(0).getLineName());
        assertEquals(2, days.get(0).getDays());
        assertEquals("2026-11-24", days.get(0).getLastDayText());
    }
}
