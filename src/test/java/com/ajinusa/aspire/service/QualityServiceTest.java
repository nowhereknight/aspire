package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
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
import com.ajinusa.aspire.model.QualityDefect;
import com.ajinusa.aspire.util.UserException;

/**
 * Quality defects (owner, 2026-12-11): QUALITY records a defect on lines; the TL and SV of each line on
 * each shift sign; then a TL / SV who signed has the team members working on the line now sign; the
 * crews asked = the first roster of each shift from the occurrence on; a recurrence starts a new round.
 */
class QualityServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 11);

    private DataSource ds;
    private QualityService quality;
    private CertificationService certs;
    private long qa;
    private long tlDay;
    private long tlNight;
    private long svDay;
    private long svNight;
    private long w1;
    private long w2;
    private long n1;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        // 9:00 AM: the day shift (6:30 AM - 6:30 PM) is running.
        TestClock clock = new TestClock(LocalDateTime.of(2026, 12, 11, 9, 0).atZone(ZoneId.systemDefault()).toInstant());
        quality = new QualityService(ds, clock);
        certs = new CertificationService(ds, clock);
        qa = person("2005", "QUALITY", null);
        tlDay = person("2003", "TL", "DAY");
        tlNight = person("2004", "TL", "NIGHT");
        svDay = person("2001", "SV", "DAY");
        svNight = person("2002", "SV", "NIGHT");
        w1 = person("3001", "OPERATOR", "DAY");
        w2 = person("3002", "OPERATOR", "DAY");
        n1 = person("3003", "OPERATOR", "NIGHT");
        TestData.exec(ds, "INSERT INTO line (line_id, line_code, name) VALUES (1, 'L1', 'Line 1')");
        TestData.exec(ds, "INSERT INTO line (line_id, line_code, name) VALUES (2, 'L2', 'Line 2')");
        TestData.exec(ds, "INSERT INTO section (section_id, line_id, section_code, name) VALUES (1, 1, 'S1', 'Section 1')");
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, 1)", tlDay);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, 1)", tlNight);
        TestData.area(ds, "Main", "DAY", svDay, 1L);
        TestData.area(ds, "Main", "NIGHT", svNight, 1L);
        // Today's day roster (w1, w2) and night roster (n1) on line 1, everyone marked present.
        roster(1, "DAY", w1, w2);
        roster(2, "NIGHT", n1);
        TestData.present(ds, "roster_id IN (1, 2)");
    }

    private void roster(long rosterId, String shift, long... people) throws Exception {
        TestData.exec(ds, "INSERT INTO roster_day (roster_id, work_date, shift_code, line_id) VALUES (?, ?, ?, 1)",
                rosterId, java.sql.Date.valueOf(TODAY), shift);
        for (long p : people) {
            TestData.exec(ds, "INSERT INTO roster_assignment (roster_id, work_date, shift_code, employee_id, section_id, "
                    + "slot_end) VALUES (?, ?, ?, ?, 1, 720)", rosterId, java.sql.Date.valueOf(TODAY), shift, p);
        }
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

    private static byte[] png() {
        String url = TestData.signature();
        return java.util.Base64.getDecoder().decode(url.substring(url.indexOf(',') + 1));
    }

    private QualityService.Request request() {
        QualityService.Request r = new QualityService.Request();
        r.category = "CO2";
        r.type = "EXCESSIVE_SPATTER";
        r.occurrence = occurrence("Spatter found on the bracket.");
        r.lineIds = Collections.singletonList(1L);
        r.pictures = new ArrayList<byte[]>(Collections.singletonList(png()));
        return r;
    }

    private static QualityService.OccurrenceInput occurrence(String text) {
        QualityService.OccurrenceInput o = new QualityService.OccurrenceInput();
        o.occurredOn = TODAY;
        o.description = text;
        o.foundAt = "PLANT";
        o.rootCause = "Nozzle not cleaned every 50 parts.";
        return o;
    }

    private QualityDefect.Occurrence latest(long user, long defectId) throws Exception {
        return quality.view(user(user), defectId).getOccurrences().get(0);
    }

    private static List<Long> ids(List<QualityDefect.Person> people) {
        List<Long> out = new ArrayList<Long>();
        for (QualityDefect.Person p : people) {
            out.add(p.getEmployeeId());
        }
        Collections.sort(out);
        return out;
    }

    @Test
    void onlyQualityRecordsAndEveryFieldIsChecked() throws Exception {
        assertEquals("quality.notAllowed", keyOf(() -> quality.create(user(tlDay), request())));
        QualityService.Request noLine = request();
        noLine.lineIds = Collections.emptyList();
        assertEquals("quality.pickLine", keyOf(() -> quality.create(user(qa), noLine)));
        QualityService.Request future = request();
        future.occurrence.occurredOn = TODAY.plusDays(1);
        assertEquals("quality.badDate", keyOf(() -> quality.create(user(qa), future)));
        QualityService.Request noText = request();
        noText.occurrence.description = "  ";
        assertEquals("quality.descriptionRequired", keyOf(() -> quality.create(user(qa), noText)));
        QualityService.Request noCause = request();
        noCause.occurrence.rootCause = "";
        assertEquals("quality.rootCauseRequired", keyOf(() -> quality.create(user(qa), noCause)));
        QualityService.Request noFound = request();
        noFound.occurrence.foundAt = "MOON";
        assertEquals("quality.pickFoundAt", keyOf(() -> quality.create(user(qa), noFound)));
        QualityService.Request noCat = request();
        noCat.category = null;
        assertEquals("quality.pickCategory", keyOf(() -> quality.create(user(qa), noCat)));
        QualityService.Request wrongType = request();
        wrongType.type = "DENT";                      // a surface type, not CO2 welding
        assertEquals("quality.pickType", keyOf(() -> quality.create(user(qa), wrongType)));
        QualityService.Request badPic = request();
        badPic.pictures = new ArrayList<byte[]>(Collections.singletonList("not a picture".getBytes("UTF-8")));
        assertEquals("quality.pictureType", keyOf(() -> quality.create(user(qa), badPic)));

        long id = quality.create(user(qa), request());
        QualityDefect d = quality.view(user(qa), id);
        assertEquals(1, d.getOccurrences().size());
        assertEquals(1, d.getOccurrences().get(0).getPictureIds().size());
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'QUALITY_DEFECT_ADD'"));
    }

    @Test
    void theTlAndSvOfEachShiftSignOnlyTheirOwnPlaces() throws Exception {
        long id = quality.create(user(qa), request());
        QualityDefect.Occurrence o = latest(tlDay, id);
        assertEquals(4, o.getSlotsNeeded());           // 1 line x 2 shifts x (TL + SV)
        assertTrue(o.isMySlotOpen());
        assertFalse(latest(qa, id).isMySlotOpen());

        long occ = o.getOccurrenceId();
        assertEquals(1, quality.signMine(user(tlDay), occ, certs.saveSignature(user(tlDay), TestData.signature())));
        assertEquals("quality.nothingToSign", keyOf(() -> quality.signMine(user(tlDay), occ,
                certs.saveSignature(user(tlDay), TestData.signature()))));
        // Someone else's signature is refused.
        long svSig = certs.saveSignature(user(svDay), TestData.signature());
        assertEquals("cert.signatureBad", keyOf(() -> quality.signMine(user(svNight), occ, svSig)));
        quality.signMine(user(svDay), occ, svSig);
        quality.signMine(user(tlNight), occ, certs.saveSignature(user(tlNight), TestData.signature()));
        o = latest(qa, id);
        assertEquals(3, o.getSlotsSigned());
        assertFalse(o.isLeadersDone());
    }

    @Test
    void bothShiftsCrewsAreAskedAndTheTlHasThePeopleWorkingNowSign() throws Exception {
        long id = quality.create(user(qa), request());
        long occ = latest(tlDay, id).getOccurrenceId();
        // The day crew (working when it was recorded) and the night crew (their next shift).
        assertEquals(Arrays.asList(w1, w2, n1), ids(latest(qa, id).getToSign()));

        // The TL signs first, then has the people working NOW sign.
        assertEquals("quality.signFirst", keyOf(() -> quality.signoff(user(tlDay), occ)));
        quality.signMine(user(tlDay), occ, certs.saveSignature(user(tlDay), TestData.signature()));
        assertEquals(Arrays.asList(w1, w2), ids(quality.signoff(user(tlDay), occ).getNow()));
        assertEquals(2, quality.dueForMe(user(tlDay)).getWorkersNow());

        quality.workerSign(user(tlDay), occ, w1, TestData.signature());
        assertEquals("quality.alreadySigned", keyOf(() -> quality.workerSign(user(tlDay), occ, w1, TestData.signature())));
        assertEquals("quality.notWorkingNow", keyOf(() -> quality.workerSign(user(tlDay), occ, n1, TestData.signature())));
        assertEquals("quality.workerSignRequired", keyOf(() -> quality.workerSign(user(tlDay), occ, w2, " ")));
        // The night TL does not lead the line on the shift running now.
        quality.signMine(user(tlNight), occ, certs.saveSignature(user(tlNight), TestData.signature()));
        assertEquals("quality.notYourLines", keyOf(() -> quality.signoff(user(tlNight), occ)));

        QualityDefect.Occurrence o = latest(qa, id);
        assertEquals(1, o.getWorkersSigned());
        assertEquals(Arrays.asList(w2, n1), ids(o.getToSign()));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM quality_worker_sign WHERE signature_png IS NOT NULL"));
    }

    @Test
    void aCriticalDefectAlsoAsksPeopleAddedToTheRosterLater() throws Exception {
        // The defect was recorded two days ago; only w1 worked that day shift. w2 joined the line today.
        LocalDate before = TODAY.minusDays(2);
        TestData.exec(ds, "INSERT INTO roster_day (roster_id, work_date, shift_code, line_id) VALUES (3, ?, 'DAY', 1)",
                java.sql.Date.valueOf(before));
        TestData.exec(ds, "INSERT INTO roster_assignment (roster_id, work_date, shift_code, employee_id, section_id, "
                + "slot_end) VALUES (3, ?, 'DAY', ?, 1, 720)", java.sql.Date.valueOf(before), w1);
        TestData.present(ds, "roster_id = 3");

        long plain = quality.create(user(qa), request());
        QualityService.Request r = request();
        r.critical = true;
        long critical = quality.create(user(qa), r);
        TestData.exec(ds, "UPDATE quality_occurrence SET occurred_on = ?, work_date = ?",
                java.sql.Date.valueOf(before), java.sql.Date.valueOf(before));

        // Not critical: the first crews only (day: w1 two days ago; night: n1 today).
        assertEquals(Arrays.asList(w1, n1), ids(latest(qa, plain).getToSign()));
        assertFalse(quality.view(user(qa), plain).isCritical());
        // Critical: w2, on the line later, must sign too (marked "added later").
        QualityDefect.Occurrence o = latest(qa, critical);
        assertEquals(Arrays.asList(w1, w2, n1), ids(o.getToSign()));
        for (QualityDefect.Person p : o.getToSign()) {
            assertEquals(p.getEmployeeId() == w2, p.isLater());
        }
        // The roster page lists who on today's day roster still has to sign: w1 and w2 for the critical
        // defect, w1 only (first crew) for the other one.
        List<QualityService.RosterAsk> asks = quality.toSignOnRoster(user(tlDay), 1, TODAY, "DAY");
        assertEquals(2, asks.size());
        for (QualityService.RosterAsk a : asks) {
            assertEquals(a.isCritical() ? 2 : 1, a.getNames().size());
        }
        // The TL who signed has w2 sign on the tablet; then only w1 is left on the roster for it.
        long occ = o.getOccurrenceId();
        quality.signMine(user(tlDay), occ, certs.saveSignature(user(tlDay), TestData.signature()));
        quality.workerSign(user(tlDay), occ, w2, TestData.signature());
        assertEquals(Arrays.asList(w1, n1), ids(latest(qa, critical).getToSign()));

        // Taking "critical" off is an edit like any other (audited).
        QualityService.DefectInput in = defect("CO2", "EXCESSIVE_SPATTER", null, null, 1L);
        assertTrue(quality.edit(user(qa), critical, in));
        assertFalse(quality.view(user(qa), critical).isCritical());
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'QUALITY_DEFECT_UPDATE' "
                + "AND details LIKE '%no longer critical%'"));
    }

    @Test
    void aRecurrenceStartsANewRoundOfSignatures() throws Exception {
        long id = quality.create(user(qa), request());
        long first = latest(tlDay, id).getOccurrenceId();
        quality.signMine(user(tlDay), first, certs.saveSignature(user(tlDay), TestData.signature()));
        quality.workerSign(user(tlDay), first, w1, TestData.signature());

        assertEquals("quality.notAllowed", keyOf(() -> quality.recur(user(tlDay), id, occurrence("Again."), null)));
        assertEquals(2, quality.recur(user(qa), id, occurrence("Found again on the night shift."), null));
        QualityDefect d = quality.view(user(tlDay), id);
        assertEquals(1, d.getRecurrences());
        QualityDefect.Occurrence again = d.getOccurrences().get(0);
        assertTrue(again.isRecurrence());
        assertEquals(0, again.getSlotsSigned());
        assertTrue(again.isMySlotOpen());
        assertEquals(Arrays.asList(w1, w2, n1), ids(again.getToSign()));   // w1 signs again
        assertEquals(1, quality.dueForMe(user(tlDay)).getToSign());
    }

    private static QualityService.DefectInput defect(String category, String type, Long section, Long station,
                                                     Long... lines) {
        QualityService.DefectInput in = new QualityService.DefectInput();
        in.category = category;
        in.type = type;
        in.sectionId = section;
        in.stationId = station;
        in.lineIds = Arrays.asList(lines);
        return in;
    }

    @Test
    void qualityMayChangeTheTypeLinesSectionAndStation() throws Exception {
        TestData.exec(ds, "INSERT INTO station (station_id, section_id, station_code, name) VALUES (50, 1, 'A10', 'A10')");
        long st = 50L;
        TestData.exec(ds, "INSERT INTO section (section_id, line_id, section_code, name) VALUES (2, 2, 'S2', 'Section 2')");
        long id = quality.create(user(qa), request());
        assertFalse(quality.edit(user(qa), id, defect("CO2", "EXCESSIVE_SPATTER", null, null, 1L)));
        // The section must be on a line picked, the station in that section.
        assertEquals("quality.sectionNotOnLines", keyOf(() -> quality.edit(user(qa), id,
                defect("CO2", "POROSITY", 2L, null, 1L))));
        assertEquals("quality.badStation", keyOf(() -> quality.edit(user(qa), id,
                defect("CO2", "POROSITY", 2L, st, 1L, 2L))));
        assertEquals("quality.pickSectionFirst", keyOf(() -> quality.edit(user(qa), id,
                defect("CO2", "POROSITY", null, st, 1L))));
        assertTrue(quality.edit(user(qa), id, defect("SPOT", "COLD_WELD", 1L, st, 1L, 2L)));
        QualityDefect d = quality.view(user(qa), id);
        assertEquals("COLD_WELD", d.getTypeCode());
        assertEquals("Section 1", d.getSectionName());
        assertEquals("A10", d.getStationName());
        assertEquals(2, d.getLines().size());
        assertEquals("quality.notAllowed", keyOf(() -> quality.edit(user(svDay), id,
                defect("CO2", "POROSITY", null, null, 1L))));

        // The occurrence can be edited too.
        long occ = d.getOccurrences().get(0).getOccurrenceId();
        QualityService.OccurrenceInput o = occurrence("Spatter found on the bracket.");
        assertFalse(quality.editOccurrence(user(qa), occ, o));
        o.foundAt = "CUSTOMER";
        o.rootCause = "Wrong wire speed.";
        assertTrue(quality.editOccurrence(user(qa), occ, o));
        assertEquals("CUSTOMER", quality.view(user(qa), id).getOccurrences().get(0).getFoundAt());
    }

    @Test
    void aReportOrARecurrenceCanBeDiscardedAndIsKept() throws Exception {
        long id = quality.create(user(qa), request());
        quality.recur(user(qa), id, occurrence("Again."), null);
        QualityDefect d = quality.view(user(qa), id);
        long again = d.getOccurrences().get(0).getOccurrenceId();
        long first = d.getOccurrences().get(1).getOccurrenceId();
        assertEquals("quality.discardNoteRequired", keyOf(() -> quality.discardOccurrence(user(qa), again, " ")));
        quality.discardOccurrence(user(qa), again, "Recorded twice by mistake.");
        d = quality.view(user(tlDay), id);
        assertEquals(0, d.getRecurrences());
        assertTrue(d.getOccurrences().get(0).isDiscarded());
        assertFalse(d.getOccurrences().get(0).isMySlotOpen());           // nobody signs it any more
        assertEquals("quality.lastOccurrence", keyOf(() -> quality.discardOccurrence(user(qa), first, "x")));

        // A picture can be removed (kept, hidden).
        long pic = d.getOccurrences().get(1).getPictureIds().get(0);
        quality.removePicture(user(qa), pic);
        assertTrue(quality.view(user(qa), id).getOccurrences().get(1).getPictureIds().isEmpty());

        quality.discard(user(qa), id, "Not a defect: part from the wrong supplier lot.");
        d = quality.view(user(tlDay), id);
        assertTrue(d.isDiscarded());
        assertFalse(d.isMySlotOpen());
        assertEquals(0, quality.dueForMe(user(tlDay)).getToSign());
        assertEquals("quality.discardedNoChange", keyOf(() -> quality.recur(user(qa), id, occurrence("x"), null)));
        assertEquals("quality.discardedNoChange", keyOf(() -> quality.signMine(user(tlDay), first,
                certs.saveSignature(user(tlDay), TestData.signature()))));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM quality_defect WHERE status = 'DISCARDED'"));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'QUALITY_DEFECT_DISCARD'"));
    }

    @Test
    void theLineRecordKeepsOnlyThatLinesSignatures() throws Exception {
        TestData.exec(ds, "INSERT INTO line (line_id, line_code, name, parent_line_id) VALUES (3, 'L1S', 'Line 1 sub', 1)");
        QualityService.Request r = request();
        r.lineIds = Arrays.asList(1L, 2L);
        long id = quality.create(user(qa), r);
        long occ = latest(tlDay, id).getOccurrenceId();
        quality.signMine(user(tlDay), occ, certs.saveSignature(user(tlDay), TestData.signature()));
        QualityService.LineRecord line1 = quality.lineRecord(user(qa), 1L);
        assertEquals(Arrays.asList("Line 1", "Line 1 sub"), line1.getLineNames());
        assertEquals(1, line1.getDefects().size());
        // 2 shifts x (TL + SV) on line 1 only (line 2's places left out).
        assertEquals(4, line1.getDefects().get(0).getOccurrences().get(0).getSlots().size());
        assertEquals(1, line1.getDefects().get(0).getOccurrences().get(0).getSlotsSigned());
        assertTrue(quality.lineRecord(user(qa), 3L).getDefects().isEmpty());
    }
    @Test
    void generalFloorTrainingsHaveATitleAndAreRecordedByTrainingAndHrToo() throws Exception {
        long trainer = person("2006", "TRAINING", null);
        long hr = person("2007", "HR", null);
        QualityService.Request r = new QualityService.Request();
        r.kind = QualityDefect.GENERAL;
        r.occurrence = occurrence("Never stack more than three bins.");
        r.lineIds = Collections.singletonList(1L);
        // A title is required; no category, type, where found or root cause.
        assertEquals("floor.titleRequired", keyOf(() -> quality.create(user(trainer), r)));
        r.title = "No overstacking";
        long id = quality.create(user(trainer), r);
        QualityDefect d = quality.view(user(trainer), id);
        assertTrue(d.isGeneral());
        assertEquals("No overstacking", d.getTitle());
        assertTrue(d.isCanRecord());
        assertEquals(4, d.getOccurrences().get(0).getSlotsNeeded()); // same signatures as a defect
        // HR may give it again; QUALITY may too.
        assertEquals(2, quality.recur(user(hr), id, occurrence("Second briefing."), new ArrayList<byte[]>()));
        // A quality defect stays QUALITY / ADMIN only: the Training manager may not record or edit one.
        assertEquals("quality.notAllowed", keyOf(() -> quality.create(user(trainer), request())));
        long defect = quality.create(user(qa), request());
        assertFalse(quality.view(user(trainer), defect).isCanRecord());
        assertEquals("quality.notAllowed", keyOf(() -> quality.recur(user(trainer), defect,
                occurrence("Again."), new ArrayList<byte[]>())));
        // The list filter keeps the kinds apart.
        assertEquals(1, QualityService.page(quality.list(user(qa)), QualityDefect.GENERAL, null, null, null, null,
                com.ajinusa.aspire.model.PageRequest.parse(null, null, null, null, QualityService.SORT_KEYS,
                        QualityService.DEFAULT_SORT, false)).getTotal());
    }
}