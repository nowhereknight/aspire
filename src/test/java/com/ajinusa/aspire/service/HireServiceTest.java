package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestClock;
import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.HireFollowup;
import com.ajinusa.aspire.model.HireTraining;
import com.ajinusa.aspire.model.NewHire;
import com.ajinusa.aspire.util.UserException;

/**
 * New hires (owner, 2026-12-05): people hired in the last 90 days, a follow-up at 30, 60 and 90
 * days written by the supervisor of their shift and by a team leader who worked with them
 * recently (comment + rating + own signature, once each); initial training sessions with many
 * attendees and PDFs attached (Training Manager, HR, ADMIN).
 */
class HireServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

    private DataSource ds;
    private HireService hires;
    private CertificationService certs;
    private long admin;
    private long hr;
    private long trainer;
    private long quality;
    private long svDay;
    private long svNight;
    private long tl;
    private long otherTl;
    private long svOtherDay;
    private long newbie;
    private long oldTimer;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        TestClock clock = new TestClock(LocalDateTime.of(2026, 12, 5, 9, 0).atZone(ZoneId.systemDefault()).toInstant());
        hires = new HireService(ds, clock);
        certs = new CertificationService(ds, clock);
        admin = person("1000", "ADMIN", null, null);
        hr = person("1100", "HR", null, null);
        trainer = person("1200", "TRAINING", null, null);
        quality = person("1300", "QUALITY", null, null);
        svDay = person("2001", "SV", "DAY", null);
        svNight = person("2002", "SV", "NIGHT", null);
        tl = person("2003", "TL", "DAY", null);
        otherTl = person("2004", "TL", "DAY", null);
        // Hired 31 days ago: the 30-day follow-up is due (opens 7 days before, overdue 7 after).
        newbie = person("3001", "OPERATOR", "DAY", TODAY.minusDays(31));
        oldTimer = person("3002", "OPERATOR", "DAY", TODAY.minusDays(400));

        // The TL leads line 1 on days; the new hire was present there 3 days ago.
        TestData.exec(ds, "INSERT INTO line (line_id, line_code, name) VALUES (1, 'L1', 'Line 1')");
        TestData.exec(ds, "INSERT INTO section (section_id, line_id, section_code, name) VALUES (1, 1, 'S1', 'Section 1')");
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, 1)", tl);
        // Line 1 is in area 1, whose day supervisor is svDay (owner, 2026-12-07: the SV part is
        // written by the area SV of a line the person worked on). svOtherDay runs another area.
        svOtherDay = person("2005", "SV", "DAY", null);
        TestData.exec(ds, "INSERT INTO area (area_id, name) VALUES (1, 'Area 1')");
        TestData.exec(ds, "INSERT INTO area (area_id, name) VALUES (2, 'Area 2')");
        TestData.exec(ds, "UPDATE line SET area_id = 1 WHERE line_id = 1");
        TestData.exec(ds, "INSERT INTO area_supervisor (area_id, shift_code, employee_id) VALUES (1, 'DAY', ?)", svDay);
        TestData.exec(ds, "INSERT INTO area_supervisor (area_id, shift_code, employee_id) VALUES (2, 'DAY', ?)", svOtherDay);
        TestData.exec(ds, "INSERT INTO roster_day (roster_id, work_date, shift_code, line_id, created_by) VALUES (1, ?, 'DAY', 1, ?)",
                java.sql.Date.valueOf(TODAY.minusDays(3)), tl);
        TestData.exec(ds, "INSERT INTO roster_assignment (roster_id, work_date, shift_code, employee_id, section_id, slot_end, "
                + "attendance, updated_by) VALUES (1, ?, 'DAY', ?, 1, 720, 'PRESENT', ?)",
                java.sql.Date.valueOf(TODAY.minusDays(3)), newbie, tl);
    }

    private long person(String associateId, String role, String shift, LocalDate hired) throws Exception {
        long id = TestData.employee(ds, associateId, role, "ACTIVE", null);
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = ? WHERE employee_id = ?", shift, id);
        TestData.exec(ds, "UPDATE hr_common.employee SET hire_date = ? WHERE employee_id = ?",
                hired == null ? null : java.sql.Date.valueOf(hired), id);
        // New Hires lists only AM Assembly (day) and PM Assembly (night) hires (owner, 2026-12-21).
        department(id, "NIGHT".equals(shift) ? "PM Assembly" : "AM Assembly");
        return id;
    }

    private void department(long id, String department) throws Exception {
        TestData.exec(ds, "UPDATE hr_common.employee SET department = ? WHERE employee_id = ?", department, id);
    }

    @Test
    void onlyAmOrPmAssemblyHiresAreListed() throws Exception {
        assertTrue(listed(hr, newbie));
        department(newbie, "  am   ASSEMBLY ");
        assertTrue(listed(hr, newbie), "case and extra spaces ignored");
        department(newbie, "Maintenance");
        assertFalse(listed(hr, newbie), "another department");
        assertEquals(0, hires.dueForMe(user(svDay)), "no follow-up due for another department");
        department(newbie, null);
        assertFalse(listed(hr, newbie), "no department");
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

    private boolean listed(long viewer, long employee) throws Exception {
        for (NewHire h : hires.list(user(viewer))) {
            if (h.getEmployeeId() == employee) {
                return true;
            }
        }
        return false;
    }

    private HireFollowup followup(long viewer, int milestone) throws Exception {
        for (HireFollowup f : hires.page(user(viewer), newbie).getHire().getFollowups()) {
            if (f.getMilestone() == milestone) {
                return f;
            }
        }
        throw new AssertionError("no follow-up " + milestone);
    }

    @Test
    void theListShowsRecentHiresToTheRightPeopleOnly() throws Exception {
        assertTrue(listed(svDay, newbie));
        assertTrue(listed(tl, newbie));
        assertTrue(listed(hr, newbie));
        assertTrue(listed(trainer, newbie));
        assertTrue(listed(admin, newbie));
        assertFalse(listed(svDay, oldTimer), "hired long ago");
        assertFalse(listed(svNight, newbie), "another shift's SV");
        assertEquals("hire.notAllowed", keyOf(() -> hires.list(user(quality))));
        assertEquals(1, hires.dueForMe(user(svDay)));
        assertEquals(1, hires.dueForMe(user(tl)));
        assertEquals(0, hires.dueForMe(user(otherTl)), "never worked with them");
    }

    @Test
    void theSupervisorAndATeamLeaderWhoWorkedWithThemEachWriteOnceWithTheirOwnSignature() throws Exception {
        long svSig = certs.saveSignature(user(svDay), TestData.signature());
        long tlSig = certs.saveSignature(user(tl), TestData.signature());

        assertEquals("hire.commentRequired", keyOf(() -> hires.writeFollowup(user(svDay), newbie, 30, true, " ", "ON_TRACK", svSig)));
        assertEquals("hire.pickRating", keyOf(() -> hires.writeFollowup(user(svDay), newbie, 30, true, "Good", "GREAT", svSig)));
        assertEquals("cert.signatureBad", keyOf(() -> hires.writeFollowup(user(svDay), newbie, 30, true, "Good", "ON_TRACK", tlSig)));
        assertEquals("hire.notOpenYet", keyOf(() -> hires.writeFollowup(user(svDay), newbie, 60, true, "Good", "ON_TRACK", svSig)));
        assertEquals("hire.notAllowed", keyOf(() -> hires.writeFollowup(user(tl), newbie, 30, true, "Good", "ON_TRACK", tlSig)),
                "a TL cannot write the supervisor's part");
        assertEquals("error.notFound.text", keyOf(() -> hires.writeFollowup(user(svNight), newbie, 30, true, "Good", "ON_TRACK",
                certs.saveSignature(user(svNight), TestData.signature()))), "another shift's SV");
        long svOtherSig = certs.saveSignature(user(svOtherDay), TestData.signature());
        assertEquals("hire.notYourSv", keyOf(() -> hires.writeFollowup(user(svOtherDay), newbie, 30, true, "Good", "ON_TRACK", svOtherSig)),
                "a day SV of another area");
        assertTrue(hires.dueList(user(svOtherDay)).isEmpty(), "not on the other area SV's home card");
        long otherSig = certs.saveSignature(user(otherTl), TestData.signature());
        assertEquals("hire.notWorkedWith", keyOf(() -> hires.writeFollowup(user(otherTl), newbie, 30, false, "Good", "ON_TRACK", otherSig)));

        hires.writeFollowup(user(svDay), newbie, 30, true, "Learning fast.", "ON_TRACK", svSig);
        assertEquals("cert.changed", keyOf(() -> hires.writeFollowup(user(svDay), newbie, 30, true, "Again", "ON_TRACK", svSig)),
                "written once");
        HireFollowup f = followup(admin, 30);
        assertEquals(1, f.getPartsDone());
        assertFalse(f.isDone());

        hires.writeFollowup(user(tl), newbie, 30, false, "Needs help with cycle time.", "NEEDS_SUPPORT", tlSig);
        f = followup(admin, 30);
        assertTrue(f.isDone());
        assertEquals("NEEDS_SUPPORT", f.getWorstRating(), "the worse of the two ratings");
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'NEWHIRE_FOLLOWUP'"));
    }

    @Test
    void theHomePopUpWritesTheDueFollowUpsWithOneSignature() throws Exception {
        // Owner, 2026-12-07: the home card lists only the parts this user must write.
        java.util.List<HireService.Due> due = hires.dueList(user(svDay));
        assertEquals(1, due.size());
        assertEquals(newbie, due.get(0).getEmployeeId());
        assertEquals(30, due.get(0).getMilestone());
        assertTrue(hires.dueList(user(otherTl)).isEmpty(), "never worked with them");
        long svSig = certs.saveSignature(user(svDay), TestData.signature());
        java.util.function.Function<Long, String> names = id -> "N" + id;

        // Blank rows are left for later; a half-filled row stops the whole save.
        assertEquals("hire.bulkNothing", keyOf(() -> hires.writeMany(user(svDay),
                java.util.Arrays.asList(new HireService.Entry(newbie, 30, null, " ")), svSig, names)));
        assertEquals("hire.bulkRowIncomplete", keyOf(() -> hires.writeMany(user(svDay),
                java.util.Arrays.asList(new HireService.Entry(newbie, 30, "ON_TRACK", "")), svSig, names)));
        assertEquals("cert.signRequired", keyOf(() -> hires.writeMany(user(svDay),
                java.util.Arrays.asList(new HireService.Entry(newbie, 30, "ON_TRACK", "Fine.")), null, names)));
        assertEquals(0, followup(admin, 30).getPartsDone(), "nothing saved so far");

        HireService.ManyResult r = hires.writeMany(user(svDay),
                java.util.Arrays.asList(new HireService.Entry(newbie, 30, "ON_TRACK", "Fine.")), svSig, names);
        assertEquals(1, r.getSaved().size());
        assertTrue(r.getFailed().isEmpty());
        assertEquals(1, followup(admin, 30).getPartsDone());
        assertTrue(hires.dueList(user(svDay)).isEmpty(), "off the list once written");
        assertEquals(1, hires.dueList(user(tl)).size(), "the team leader's part still waits");
    }

    @Test
    void trainingSessionsTakeManyPeopleAndOnlyPdfFiles() throws Exception {
        HireService.SessionForm f = new HireService.SessionForm();
        f.heldOn = TODAY;
        f.topic = "Safety orientation";
        f.attendees = Arrays.asList(newbie, oldTimer);
        assertEquals("hire.notAllowed", keyOf(() -> hires.saveSession(user(svDay), f)));
        assertEquals("hire.notAllowed", keyOf(() -> hires.saveSession(user(quality), f)));
        long id = hires.saveSession(user(trainer), f);

        HireTraining s = hires.session(user(tl), id);
        assertEquals(2, s.getAttendees().size());
        assertEquals(1, hires.page(user(svDay), newbie).getSessions().size());

        byte[] pdf = "%PDF-1.4\n...".getBytes(StandardCharsets.US_ASCII);
        byte[] notPdf = "hello".getBytes(StandardCharsets.US_ASCII);
        assertEquals("hire.notPdf", keyOf(() -> hires.addFile(user(hr), id, "ATTENDANCE", "list.pdf", notPdf)));
        assertEquals("hire.pickFileKind", keyOf(() -> hires.addFile(user(hr), id, "PHOTO", "list.pdf", pdf)));
        assertEquals("hire.notAllowed", keyOf(() -> hires.addFile(user(svDay), id, "ATTENDANCE", "list.pdf", pdf)));
        long fileId = hires.addFile(user(hr), id, "ATTENDANCE", "list.pdf", pdf);
        hires.addFile(user(admin), id, "TEST", "tests.pdf", pdf);
        s = hires.session(user(admin), id);
        assertTrue(s.isHasAttendance());
        assertTrue(s.isHasTest());

        hires.removeFile(user(trainer), id, fileId);
        assertFalse(hires.session(user(admin), id).isHasAttendance(), "removed files are hidden (kept in the database)");

        hires.removeAttendee(user(trainer), id, oldTimer);
        assertEquals(1, hires.session(user(admin), id).getAttendees().size());
        assertEquals("hire.pickPeople", keyOf(() -> hires.addAttendees(user(trainer), id, Arrays.<Long>asList())));
        assertEquals(1, hires.addAttendees(user(trainer), id, Arrays.asList(oldTimer, newbie)), "already there = not counted");
        List<HireTraining> all = hires.sessions(user(tl));
        assertEquals(1, all.size());
    }
}
