package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestClock;
import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;

/**
 * Worker versatility ranking (Phase 10, owner 2026-12-03).
 *
 * Plant: L1 (S1, S2), subline L1-SUB (B1) in area A; L2 (T1) in no area. Today 2026-11-24.
 *  a 3001 DAY:   O on S1 (expires in 10 days), U on S2       = 2.5
 *  b 3002 DAY:   U on S1, S2 and T1                          = 3
 *  c 3003 NIGHT: L on S1, I on S2                            = 0.5 + 0.25 = 0.75
 *  d 3004 none:  U on T1, expired                            = 0
 *  e 3005 DAY:   O on S2, U on B1                            = 2.5 (ties with a)
 */
class VersatilityServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 24);

    private DataSource ds;
    private VersatilityService versatility;
    private long l1;
    private long area;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        versatility = new VersatilityService(ds, new TestClock(Instant.parse("2026-11-24T14:00:00Z")));
        long admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,,S1,Section 1,,\n"
                + "L1,Line 1,,S2,Section 2,,\n"
                + "L1-SUB,Line 1 sub,L1,B1,Sub section,,\n"
                + "L2,Line 2,,T1,Other section,,\n"), "p.csv", admin, "UPLOAD");
        l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");
        long sv = person("2001", "SV", "DAY");
        TestData.area(ds, "A", "DAY", sv, l1);
        area = id("SELECT area_id FROM area WHERE name = 'A'");
        long a = person("3001", "OPERATOR", "DAY");
        long b = person("3002", "OPERATOR", "DAY");
        long c = person("3003", "OPERATOR", "NIGHT");
        long d = person("3004", "OPERATOR", null);
        long e = person("3005", "OPERATOR", "DAY");
        cert(a, "S1", "O", TODAY.plusDays(10));
        cert(a, "S2", "U", TODAY.plusMonths(6));
        cert(b, "S1", "U", TODAY.plusMonths(6));
        cert(b, "S2", "U", TODAY.plusMonths(6));
        cert(b, "T1", "U", TODAY.plusMonths(6));
        cert(c, "S1", "L", TODAY.plusMonths(6));
        cert(c, "S2", "I", TODAY.plusMonths(6));
        cert(d, "T1", "U", TODAY.minusDays(1));
        cert(e, "S2", "O", TODAY.plusMonths(6));
        cert(e, "B1", "U", TODAY.plusMonths(6));
    }

    private long person(String associateId, String role, String shift) throws Exception {
        long id = TestData.employee(ds, associateId, role, "ACTIVE", null);
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = ? WHERE employee_id = ?", shift, id);
        return id;
    }

    private long id(String sql, Object... params) throws Exception {
        return Long.parseLong(TestData.one(ds, sql, params));
    }

    private void cert(long employee, String section, String level, LocalDate expires) throws Exception {
        TestData.exec(ds, "INSERT INTO certification (employee_id, section_id, level_code, status, assessed_by, "
                + "approved_on, expires_on) VALUES (?, (SELECT section_id FROM section WHERE section_code = ?), ?, "
                + "'ACTIVE', ?, ?, ?)", employee, section, level, employee, Date.valueOf(TODAY.minusMonths(1)),
                Date.valueOf(expires));
    }

    /** "rank id score" per row. */
    private static List<String> list(VersatilityService.Result r) {
        List<String> out = new ArrayList<String>();
        for (VersatilityService.Row row : r.getRows()) {
            out.add(row.getRank() + " " + row.getAssociateId() + " " + row.getScoreText());
        }
        return out;
    }

    @Test
    void ranksByQualifiedSectionsWithOCountingMore() throws Exception {
        VersatilityService.Result all = versatility.ranking(null, null, null, null);
        assertEquals(java.util.Arrays.asList("1 3002 3", "2 3001 2.5", "2 3005 2.5", "4 3003 0.75", "5 3004 0"), list(all));
        assertEquals("1.5", all.getWeightText());
        assertEquals("0.5", all.getSupervisedWeightText());
        assertEquals("0.25", all.getTrainingWeightText());
        assertEquals(4, all.getSectionCount());
        VersatilityService.Row a = all.getRows().get(1);
        assertEquals(2, a.getQualified());
        assertEquals(1, a.getO());
        assertEquals(1, a.getExpiringSoon());
        VersatilityService.Row c = all.getRows().get(3);
        assertEquals(1, c.getL());
        assertEquals(1, c.getI());
        assertTrue(c.isNone());

        // Line 1 with its subline: only people certified there (not d); B1 counts for e.
        assertEquals(java.util.Arrays.asList("1 3001 2.5", "1 3005 2.5", "3 3002 2", "4 3003 0.75"),
                list(versatility.ranking("", l1, null, "")));
        // Area A = Line 1 (the subline follows it).
        assertEquals(list(versatility.ranking(null, l1, null, null)), list(versatility.ranking(null, null, area, null)));
        // Night: night people and those with no shift on record.
        assertEquals(java.util.Arrays.asList("1 3003 0.75", "2 3004 0"), list(versatility.ranking("NIGHT", null, null, null)));
        // The search narrows the list; the rank stays.
        assertEquals(java.util.Arrays.asList("2 3005 2.5"), list(versatility.ranking(null, null, null, "3005")));

        // O counting the same as U (ADMIN setting 100).
        TestData.exec(ds, "UPDATE app_setting SET setting_value = '100' WHERE setting_key = 'VERSATILITY_O_PERCENT'");
        assertEquals("1 3002 3", list(versatility.ranking(null, null, null, null)).get(0));
        assertEquals("2 3001 2", list(versatility.ranking(null, null, null, null)).get(1));
    }
}
