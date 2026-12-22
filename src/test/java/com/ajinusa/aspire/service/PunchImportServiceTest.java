package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestClock;
import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.PunchDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.RosterEntry;
import com.ajinusa.aspire.model.RosterSection;

/**
 * Clock-in import (Phase 5, owner 2026-12-01): employee ID + date + clock-in time; each
 * clock-in goes to the shift it starts; rosters marked present / "No clock-in"; a TL's
 * own mark wins; people placed later are present at once; GREY list.
 *
 * "Now" = 2026-12-01 06:45 (just after the 06:40 report). Day shift 06:30, night 18:30;
 * windows 120 min before to 240 after = day 04:30-10:30, night 16:30-22:30.
 */
class PunchImportServiceTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 1);

    private DataSource ds;
    private TestClock clock;
    private PunchImportService punches;
    private RosterService rosters;
    private long admin;
    private long tlDay;
    private long w1;
    private long w2;
    private long w3;
    private long l1;
    private long s1;
    private long s2;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        clock = new TestClock(LocalDateTime.of(2026, 12, 1, 6, 45).atZone(ZoneId.systemDefault()).toInstant());
        punches = new PunchImportService(ds, clock);
        rosters = new RosterService(ds, clock);
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,,S1,Section 1,ST1,Station 1\n"
                + "L1,Line 1,,S2,Section 2,ST2,Station 2\n"), "p.csv", admin, "UPLOAD");
        l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");
        s1 = id("SELECT section_id FROM section WHERE section_code = 'S1'");
        s2 = id("SELECT section_id FROM section WHERE section_code = 'S2'");
        long sv = person("2001", "SV", "DAY");
        tlDay = person("2003", "TL", "DAY");
        w1 = person("3001", "OPERATOR", "DAY");
        w2 = person("3002", "OPERATOR", "DAY");
        w3 = person("3003", "OPERATOR", "DAY");
        TestData.area(ds, "A", "DAY", sv, l1);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlDay, l1);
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

    private PunchImportService.Result run(String csv) throws Exception {
        return punches.importCsv(new StringReader(csv), "atd.csv", admin, "UPLOAD");
    }

    /** The person's ONE attendance mark for the day (owner, 2026-12-10); none = "ABSENT/NONE" (pending). */
    private String attendance(long employeeId) throws Exception {
        String m = TestData.one(ds, "SELECT attendance || '/' || source FROM attendance_mark "
                + "WHERE employee_id = ? AND work_date = ? AND shift_code = 'DAY'", employeeId, java.sql.Date.valueOf(D));
        return m == null ? "ABSENT/NONE" : m;
    }

    @Test
    void clockInsMarkTheRosterButATeamLeadersOwnMarkWins() throws Exception {
        long r = rosters.start(user(tlDay), l1, D, "DAY").getRosterId();
        rosters.add(user(tlDay), r, "3001", null, s1);
        TestData.exec(ds, "UPDATE section SET max_people = 2 WHERE section_id = ?", s2);
        rosters.add(user(tlDay), r, "3002", null, s2);
        rosters.add(user(tlDay), r, "3003", null, s2);
        long a3 = id("SELECT assignment_id FROM roster_assignment WHERE employee_id = ?", w3);
        rosters.setAttendance(user(tlDay), a3, "PRESENT"); // TL saw them, no punch in the file

        PunchImportService.Result res = run("Associate ID,Date,Clock In,Department\n"
                + "3001,12/01/2026,6:25 AM,AM Assembly\n");
        assertEquals("OK", res.getStatus(), String.valueOf(res.getProblems()));
        assertEquals(1, res.getSaved());
        assertEquals(1, res.getMarkedPresent());
        assertEquals(1, res.getMarkedAbsent());
        assertEquals("PRESENT/PUNCH", attendance(w1));
        assertEquals("ABSENT/PUNCH", attendance(w2));    // "No clock-in"
        assertEquals("PRESENT/MANUAL", attendance(w3));  // the TL's mark is kept
        assertEquals("DAY", TestData.one(ds, "SELECT shift_code FROM clock_punch WHERE employee_id = ?", w1));

        // The roster shows the clock-in time and "No clock-in".
        for (RosterSection s : rosters.view(user(tlDay), l1, D, "DAY").getSections()) {
            for (RosterEntry e : s.getEntries()) {
                if (e.getEmployeeId() == w1) {
                    assertEquals("06:25", e.getClockIn());
                    assertTrue(e.isPresentByPunch());
                } else if (e.getEmployeeId() == w2) {
                    assertTrue(e.isNoClockIn());
                    assertNull(e.getClockIn());
                }
            }
        }
        // A later report with w2's clock-in turns "No clock-in" into present.
        run("Associate ID,Date,Clock In\n3002,12/01/2026,06:38\n");
        assertEquals("PRESENT/PUNCH", attendance(w2));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'PUNCH_IMPORT'"));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM adp_import WHERE import_kind = 'PUNCHES' "
                + "AND status = 'OK'"));
    }

    @Test
    void nightShiftAndFilesWithoutADate() throws Exception {
        // No Date column: the latest such time before now (06:45 on Dec 1).
        PunchImportService.Result res = run("Employee ID,Time In\n"
                + "3001,6:20 PM\n"            // Nov 30 18:20 -> night shift of Nov 30
                + "3002,06:31\n"              // Dec 1 06:31 -> day shift of Dec 1
                + "3003,02:00\n"              // not near any shift start -> skipped
                + "9999,06:30\n"              // unknown employee -> skipped
                + "3003,12/01/2026 6:29 AM\n"); // date inside the time cell
        assertEquals("PARTIAL", res.getStatus());
        assertEquals(5, res.getRowsRead());
        assertEquals(2, res.getSkipped());
        assertEquals("2026-11-30 NIGHT", TestData.one(ds, "SELECT TO_CHAR(work_date, 'YYYY-MM-DD') || ' ' || shift_code "
                + "FROM clock_punch WHERE employee_id = ?", w1));
        assertEquals("2026-12-01 DAY", TestData.one(ds, "SELECT TO_CHAR(work_date, 'YYYY-MM-DD') || ' ' || shift_code "
                + "FROM clock_punch WHERE employee_id = ?", w2));
        assertTrue(res.getProblems().get(0).contains("not near the start of any shift"), res.getProblems().toString());
        assertTrue(res.getProblems().get(1).contains("no employee with this ID"), res.getProblems().toString());

        // A night clock-in after midnight still belongs to the night that started the day before.
        run("Associate ID,Date,Clock In\n3002,12/01/2026,22:15\n");
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM clock_punch WHERE employee_id = ? "
                + "AND shift_code = 'NIGHT' AND work_date = DATE '2026-12-01'", w2));
    }

    @Test
    void loadingTheSameFileAgainChangesNothing() throws Exception {
        String csv = "Associate ID,Date,Clock In\n3001,12/01/2026,6:25 AM\n3002,12/01/2026,6:27 AM\n";
        assertEquals(2, run(csv).getSaved());
        PunchImportService.Result again = run(csv);
        assertEquals("OK", again.getStatus());
        assertEquals(0, again.getSaved());
        assertEquals(2, again.getAlreadyHad());
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM clock_punch"));
    }

    @Test
    void peoplePlacedAfterTheReportArePresentAtOnceAndTheGreyListShrinks() throws Exception {
        run("Associate ID,Date,Clock In\n3001,12/01/2026,6:25 AM\n3002,12/01/2026,6:27 AM\n"
                + "2003,12/01/2026,6:10 AM\n"); // the TL clocks in too: not an operator, not listed
        long r = rosters.start(user(tlDay), l1, D, "DAY").getRosterId();
        rosters.add(user(tlDay), r, "3001", null, s1);
        assertEquals("PRESENT/PUNCH", attendance(w1));

        RosterService.ClockInView v = rosters.clockIns(D, "DAY");
        assertEquals(3, v.getClockedIn());
        assertEquals(1, v.getNotPlaced().size());
        assertEquals("3002", v.getNotPlaced().get(0).getAssociateId());
        assertEquals("06:27", v.getNotPlaced().get(0).getClockIn());

        TestData.exec(ds, "UPDATE section SET max_people = 2 WHERE section_id = ?", s2);
        rosters.add(user(tlDay), r, "3002", null, s2);
        assertEquals("PRESENT/PUNCH", attendance(w2));
        assertEquals(0, rosters.clockIns(D, "DAY").getNotPlaced().size());
        // Someone with no clock-in starts as "Attendance pending", as before.
        rosters.add(user(tlDay), r, "3003", null, s2);
        assertEquals("ABSENT/NONE", attendance(w3));
        // Nothing for the night shift yet.
        assertEquals(0, rosters.clockIns(D, "NIGHT").getClockedIn());
        try (Connection c = ds.getConnection()) {
            assertEquals(0, new PunchDao().firstPunches(c, D, "NIGHT").size());
        }
    }

    @Test
    void aFileWithoutTheColumnsFails() throws Exception {
        PunchImportService.Result res = run("Name,Department\nSomeone,AM Assembly\n");
        assertEquals("FAILED", res.getStatus());
        assertTrue(res.getProblems().get(0).contains("employee ID column"), res.getProblems().toString());
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM clock_punch"));
        assertEquals("FAILED", TestData.one(ds, "SELECT status FROM adp_import WHERE import_kind = 'PUNCHES'"));
    }

    @Test
    void clockInTimesInTheUsualWritings() {
        assertEquals(LocalTime.of(18, 25), AdpPunchParser.parseTime("6:25 pm"));
        assertEquals(LocalTime.of(18, 25), AdpPunchParser.parseTime("6:25PM"));
        assertEquals(LocalTime.of(0, 5), AdpPunchParser.parseTime("12:05 AM"));
        assertEquals(LocalTime.of(12, 5), AdpPunchParser.parseTime("12:05 p.m."));
        assertEquals(LocalTime.of(6, 25, 13), AdpPunchParser.parseTime("06:25:13"));
        assertNull(AdpPunchParser.parseTime("13:61"));
        assertNull(AdpPunchParser.parseTime("13:05 PM"));
        assertNull(AdpPunchParser.parseTime("soon"));
    }

    /** The columns of ADP's "Daily Attendance Total" (owner's sample, 2026-12-21; FAKE people). */
    private static final String[] ATD_HEADER = {"Position ID", "File Number", "Payroll Name", "Work Department",
            "Department Description", "Shift", "Date", "Time In", "Time Out", "Total Hours", "Pay Class",
            "Position Status"};

    @Test
    void theDailyAttendanceTotalFindsPeopleByPositionId() throws Exception {
        long r = rosters.start(user(tlDay), l1, D, "DAY").getRosterId();
        rosters.add(user(tlDay), r, "3001", null, s1);
        rosters.add(user(tlDay), r, "3002", null, s2);
        TestData.exec(ds, "UPDATE aspire_employee SET position_id = 'HK0000072' WHERE employee_id = ?", w1);

        PunchImportService.Result res = run(String.join(",", ATD_HEADER) + "\n"
                + "HK0000072,,\"Test, One\",000150,AM Assembly,630a-315p,12/01/2026,06:26,15:57,8.00,TEMP 1,Active\n"
                + "HK099999N,,\"Test, Nobody\",000150,AM Assembly,630a-315p,12/01/2026,06:20,15:10,8.00,TEMP 1,Active\n");
        assertEquals("PARTIAL", res.getStatus(), String.valueOf(res.getProblems()));
        assertEquals(1, res.getSaved());
        assertEquals("PRESENT/PUNCH", attendance(w1));
        assertEquals("ABSENT/PUNCH", attendance(w2));
        assertTrue(res.getProblems().get(0).contains("Position ID HK099999N"), res.getProblems().toString());
    }

    @Test
    void theReportIsReadFromExcelFiles() throws Exception {
        TestData.exec(ds, "UPDATE aspire_employee SET position_id = 'HK0000072' WHERE employee_id = ?", w1);
        for (boolean xlsx : new boolean[] {false, true}) {
            byte[] bytes = attendanceWorkbook(xlsx);
            String name = xlsx ? "Daily Attendance Total.xlsx" : "Daily Attendance Total -1day.xls";
            String csv = com.ajinusa.aspire.util.ReportFile.text(name, bytes);
            PunchImportService.Result res = punches.importCsv(new StringReader(csv), name, admin, "UPLOAD");
            assertEquals("OK", res.getStatus(), name + " " + res.getProblems());
            assertEquals(1, res.getSaved() + res.getAlreadyHad());
        }
        assertEquals("06:26", TestData.one(ds, "SELECT FORMATDATETIME(punch_at, 'HH:mm') FROM clock_punch"));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM clock_punch"));
    }

    @Test
    void aFileThatIsNotReallyExcelIsRefused() {
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class,
                () -> com.ajinusa.aspire.util.ReportFile.text("atd.xls", "Position ID,Date\n".getBytes("UTF-8")));
    }

    /** A one-row attendance workbook as ADP saves it: real date and time cells, a comma in the name. */
    private static byte[] attendanceWorkbook(boolean xlsx) throws Exception {
        try (org.apache.poi.ss.usermodel.Workbook book = xlsx
                ? new org.apache.poi.xssf.usermodel.XSSFWorkbook()
                : new org.apache.poi.hssf.usermodel.HSSFWorkbook();
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            org.apache.poi.ss.usermodel.Sheet sheet = book.createSheet("1");
            org.apache.poi.ss.usermodel.Row head = sheet.createRow(0);
            for (int i = 0; i < ATD_HEADER.length; i++) {
                head.createCell(i).setCellValue(ATD_HEADER[i]);
            }
            org.apache.poi.ss.usermodel.CreationHelper help = book.getCreationHelper();
            org.apache.poi.ss.usermodel.CellStyle date = book.createCellStyle();
            date.setDataFormat(help.createDataFormat().getFormat("mm/dd/yyyy"));
            org.apache.poi.ss.usermodel.CellStyle time = book.createCellStyle();
            time.setDataFormat(help.createDataFormat().getFormat("hh:mm"));
            org.apache.poi.ss.usermodel.Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("HK0000072");
            row.createCell(2).setCellValue("Test, One");
            row.createCell(4).setCellValue("AM Assembly");
            row.createCell(5).setCellValue("630a-315p");
            org.apache.poi.ss.usermodel.Cell d = row.createCell(6);
            d.setCellValue(D);
            d.setCellStyle(date);
            org.apache.poi.ss.usermodel.Cell in = row.createCell(7);
            in.setCellValue((6 * 60 + 26) / 1440.0);
            in.setCellStyle(time);
            row.createCell(9).setCellValue(8.0);
            row.createCell(11).setCellValue("Active");
            book.write(out);
            return out.toByteArray();
        }
    }
}