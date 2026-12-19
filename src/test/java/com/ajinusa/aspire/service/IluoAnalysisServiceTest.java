package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.StringReader;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestClock;
import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;

/**
 * ILUO analysis (owner, 2026-12-07).
 *
 * Plant: L1 (S1 with critical station ST1, S2), subline L1-SUB (B1) in area A; L2 (T1) in no area.
 * TL 2101 (DAY) leads L1 (L1-SUB follows it on days); TL 2102 (NIGHT) leads L1-SUB only.
 * Certifications (today 2026-11-24):
 *  a DAY:   O on S1 (expires in 10 days), U on S2
 *  b DAY:   U on S1, S2, T1
 *  c NIGHT: L on S1, I on S2
 *  d none:  U on T1, expired (not counted)
 *  e DAY:   O on S2, U on B1
 */
class IluoAnalysisServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 24);

    private DataSource ds;
    private IluoAnalysisService analysis;
    private long area;
    private long tlDay;
    private long tlNight;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        analysis = new IluoAnalysisService(ds, new TestClock(Instant.parse("2026-11-24T14:00:00Z")));
        long admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,,S1,Section 1,ST1,Station 1\n"
                + "L1,Line 1,,S2,Section 2,,\n"
                + "L1-SUB,Line 1 sub,L1,B1,Sub section,,\n"
                + "L2,Line 2,,T1,Other section,,\n"), "p.csv", admin, "UPLOAD");
        TestData.exec(ds, "UPDATE station SET critical_yn = 'Y', critical_reason = 'test' WHERE station_code = 'ST1'");
        long l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");
        long sub = id("SELECT line_id FROM line WHERE line_code = 'L1-SUB'");
        long sv = person("2001", "SV", "DAY");
        TestData.area(ds, "A", "DAY", sv, l1);
        area = id("SELECT area_id FROM area WHERE name = 'A'");
        tlDay = person("2101", "TL", "DAY");
        tlNight = person("2102", "TL", "NIGHT");
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlDay, l1);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlNight, sub);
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

    /** "shift leader: line I/L/U/O short, ..." per group. */
    private List<String> groups(IluoAnalysisService.Result r) {
        List<String> out = new ArrayList<String>();
        for (IluoAnalysisService.Group g : r.getGroups()) {
            StringBuilder s = new StringBuilder(g.getShiftCode() + " "
                    + (g.getLeaderId() == null ? "none" : g.getLeaderId() == tlDay ? "tlDay" : g.getLeaderId() == tlNight ? "tlNight" : "?") + ":");
            for (IluoAnalysisService.LineStat l : g.getLines()) {
                s.append(" ").append(l.getName()).append(" ").append(l.getI()).append("/").append(l.getL()).append("/")
                        .append(l.getU()).append("/").append(l.getO()).append(" short ").append(l.getCriticalShort());
            }
            out.add(s.toString());
        }
        return out;
    }

    @Test
    void groupsLinesByTeamLeaderPerShift() throws Exception {
        IluoAnalysisService.Result all = analysis.analyse(null, null);
        // Plant: every certification once (d's expired one left out); a's O expires soon.
        assertEquals(9, all.getPlant().getTotal());
        assertEquals(Arrays.asList(1, 1, 5, 2), Arrays.asList(all.getPlant().getI(), all.getPlant().getL(),
                all.getPlant().getU(), all.getPlant().getO()));
        assertEquals(4, all.getPlant().getPeople());
        assertEquals(78, all.getPlant().getQualifiedPercent());
        assertEquals(1, all.getPlant().getExpiring());
        // Days: the subline follows Line 1's TL; Line 2 has no TL. S1 (critical, minimum 3) has 2 qualified on days.
        // Nights: the subline has its own TL; Line 1 and Line 2 have none.
        assertEquals(Arrays.asList(
                "DAY tlDay: Line 1 0/0/3/2 short 1 Line 1 sub 0/0/1/0 short 0",
                "DAY none: Line 2 0/0/1/0 short 0",
                "NIGHT tlNight: Line 1 sub 0/0/0/0 short 0",
                "NIGHT none: Line 1 1/1/0/0 short 1 Line 2 0/0/0/0 short 0"), groups(all));
        assertEquals(1, all.getGroups().get(0).getCriticalSections());
        assertEquals(100, all.getGroups().get(0).getQualifiedPercent()); // 6 of 6 are U or O
        assertEquals(0, all.getGroups().get(3).getQualifiedPercent()); // c's L and I only
        assertNull(all.getGroups().get(1).getLeaderName());

        // Certified people (U or O somewhere shown) vs the rest of the operators: a, b, e vs c (L / I only) and d (expired).
        assertEquals(5, all.getOperators());
        assertEquals(3, all.getCertified());
        assertEquals(2, all.getUncertified());
        assertEquals("60.0", all.getCertifiedPercent1());
        assertEquals("40.0", all.getUncertifiedPercent1());
        // Ratio = qualified people / sections: Line 1 on days a, b, e over 2 sections; the subline e over 1; the TL 4 / 3.
        IluoAnalysisService.Group dayTl = all.getGroups().get(0);
        assertEquals(Arrays.asList("1.50", "1.00"), Arrays.asList(dayTl.getLines().get(0).getRatio(), dayTl.getLines().get(1).getRatio()));
        assertEquals("1.33", dayTl.getRatio());
        assertEquals("0.00", all.getGroups().get(3).getLines().get(0).getRatio());
        assertEquals(true, all.getGroups().get(3).isRatioLow());
        // Ratio chart: top = 4 (healthy 3 + 1, no ratio above it), healthy line at 75 %, 1.33 / 4 = 33.33 %.
        assertEquals(4, all.getChartMax());
        assertEquals("75.00", all.getHealthyPercent());
        assertEquals("33.33", dayTl.getChartHeight());
        assertEquals(false, dayTl.isRatioHealthy());
        assertEquals(5, all.getTicks().size());

        // One shift: its people (and no-shift people) only.
        IluoAnalysisService.Result day = analysis.analyse(null, "DAY");
        assertEquals(7, day.getPlant().getTotal());
        assertEquals(4, day.getOperators()); // a, b, e and d (no shift)
        assertEquals(1, day.getUncertified());
        assertEquals(Arrays.asList("DAY tlDay: Line 1 0/0/3/2 short 1 Line 1 sub 0/0/1/0 short 0",
                "DAY none: Line 2 0/0/1/0 short 0"), groups(day));

        // Area A = Line 1 and its subline; 0 = lines in no area.
        assertEquals(Arrays.asList(
                "DAY tlDay: Line 1 0/0/3/2 short 1 Line 1 sub 0/0/1/0 short 0",
                "NIGHT tlNight: Line 1 sub 0/0/0/0 short 0",
                "NIGHT none: Line 1 1/1/0/0 short 1"), groups(analysis.analyse(area, null)));
        assertEquals(Arrays.asList("DAY none: Line 2 0/0/1/0 short 0", "NIGHT none: Line 2 0/0/0/0 short 0"),
                groups(analysis.analyse(0L, null)));
    }
}
