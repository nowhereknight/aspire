package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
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
import com.ajinusa.aspire.model.CertRow;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.LineSections;
import com.ajinusa.aspire.util.UserException;

/**
 * Certification rules (CLAUDE.md "Certification rules"): one PENDING and one ACTIVE
 * per employee + section, guarded status changes, line + shift scope, station checks,
 * self-approval, void reasons, expiry. Everything audited.
 *
 * The plant: line L1 (sections S1 with stations ST1 + ST2, and S2 without stations),
 * subline L1-SUB (section B1), line L2 (section T1).
 * People: tlDay leads L1 on DAY and reports to sv; tlNight leads L1 on NIGHT and
 * reports to sv2; quality; workers on DAY, on NIGHT and with no shift.
 */
class CertificationServiceTest {

    /** Quality, Safety, Cycle time, Standard work: every assessment is rated (owner, 2026-11-30). */
    private static final List<String> RATED = Arrays.asList("GOOD", "OK", "GOOD", "NEEDS_WORK");

    private static final List<Long> NONE = Collections.<Long>emptyList();

    private DataSource ds;
    private TestClock clock;
    private CertificationService certs;
    private long sv;
    private long sv2;
    private long tlDay;
    private long tlNight;
    private long quality;
    private long admin;
    private long dayWorker;
    private long nightWorker;
    private long noShiftWorker;
    private long s1;
    private long s2;
    private long b1;
    private long t1;
    private long st1;
    private long st2;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        clock = new TestClock(Instant.parse("2026-11-20T14:00:00Z"));
        certs = new CertificationService(ds, clock);
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,,S1,Section 1,ST1,Station 1\n"
                + "L1,Line 1,,S1,Section 1,ST2,Station 2\n"
                + "L1,Line 1,,S2,Section 2,,\n"
                + "L1-SUB,Line 1 sub,L1,B1,Sub section,,\n"
                + "L2,Line 2,,T1,Other section,,\n"), "p.csv", admin, "UPLOAD");
        s1 = id("SELECT section_id FROM section WHERE section_code = 'S1'");
        s2 = id("SELECT section_id FROM section WHERE section_code = 'S2'");
        b1 = id("SELECT section_id FROM section WHERE section_code = 'B1'");
        t1 = id("SELECT section_id FROM section WHERE section_code = 'T1'");
        st1 = id("SELECT station_id FROM station WHERE station_code = 'ST1'");
        st2 = id("SELECT station_id FROM station WHERE station_code = 'ST2'");
        long l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");

        sv = person("2001", "SV", null);
        sv2 = person("2002", "SV", null);
        tlDay = person("2003", "TL", "DAY");
        tlNight = person("2004", "TL", "NIGHT");
        quality = person("2005", "QUALITY", null);
        dayWorker = person("3001", "OPERATOR", "DAY");
        nightWorker = person("3002", "OPERATOR", "NIGHT");
        noShiftWorker = person("3003", "OPERATOR", null);
        // Line 1 (and its subline) is in area A: sv on days, sv2 on nights.
        TestData.area(ds, "A", "DAY", sv, l1);
        TestData.area(ds, "A", "NIGHT", sv2);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlDay, l1);
        TestData.exec(ds, "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)", tlNight, l1);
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

    private String status(long certId) throws Exception {
        return TestData.one(ds, "SELECT status FROM certification WHERE cert_id = ?", certId);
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

    /** A new signature drawn by this person (owner, 2026-12-01: TL and SV sign). */
    private long sig(long who) throws Exception {
        return certs.saveSignature(user(who), TestData.signature());
    }

    /** A TL assessment (signed by the TL) approved and signed by the SV: returns the cert_id. */
    private long certified(long worker, long section, String level) throws Exception {
        long certId = certs.assess(user(tlDay), worker, section, level, RATED, null, sig(tlDay));
        certs.approve(user(sv), certId, null, sig(sv));
        return certId;
    }

    // ---------------------------------------------------------------- recording

    @Test
    void assessmentIsRecordedPerSectionAsPendingAndAudited() throws Exception {
        // Per section (owner, 2026-11-24): U on a section with stations needs no ticks.
        long certId = certs.assess(user(tlDay), dayWorker, s1, "U", RATED, "  Good work  ");
        assertEquals("PENDING", status(certId));
        assertEquals("Good work", TestData.one(ds, "SELECT assessment_note FROM certification WHERE cert_id = ?", certId));
        String details = TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'CERT_ASSESS'");
        assertTrue(details.contains("Employee 3001") && details.contains("level U recorded (PENDING)"), details);

        // Every assessment is rated (owner, 2026-11-30): kept with it and shown to the approver.
        assertEquals("NEEDS_WORK", TestData.one(ds, "SELECT rating_standard FROM certification WHERE cert_id = ?", certId));
        assertEquals(RATED, certs.cert(user(sv), certId).getRatings());
        assertEquals("cert.rateAll", keyOf(() -> certs.assess(user(tlDay), dayWorker, s2, "U", null, null)));
        assertEquals("cert.rateAll", keyOf(() -> certs.assess(user(tlDay), dayWorker, s2, "U",
                Arrays.asList("GOOD", "GOOD", "GOOD"), null)));
        assertEquals("cert.rateAll", keyOf(() -> certs.assess(user(tlDay), dayWorker, s2, "U",
                Arrays.asList("GOOD", "GOOD", "GOOD", "GREAT"), null)));
    }

    @Test
    void onlyOnePendingPerEmployeeAndSection() throws Exception {
        certs.assess(user(tlDay), dayWorker, s2, "I", RATED, null);
        assertEquals("cert.pendingExists", keyOf(() -> certs.assess(user(sv), dayWorker, s2, "L", RATED, null)));
        // Another section is fine.
        certs.assess(user(tlDay), dayWorker, b1, "I", RATED, null);
    }

    @Test
    void levelMustExist() throws Exception {
        assertEquals("cert.levelInvalid", keyOf(() -> certs.assess(user(tlDay), dayWorker, s2, "X", RATED, null)));
    }

    @Test
    void terminatedWorkersInactiveSectionsAndYourselfAreRefused() throws Exception {
        TestData.exec(ds, "UPDATE hr_common.employee SET status = 'TERMINATED' WHERE employee_id = ?", nightWorker);
        assertEquals("cert.employeeInactive", keyOf(() -> certs.assess(user(tlNight), nightWorker, s2, "I", RATED, null)));
        TestData.exec(ds, "UPDATE section SET active_yn = 'N' WHERE section_id = ?", s2);
        assertEquals("cert.sectionInactive", keyOf(() -> certs.assess(user(tlDay), dayWorker, s2, "I", RATED, null)));
        assertEquals("cert.self", keyOf(() -> certs.assess(user(tlDay), tlDay, b1, "I", RATED, null)));
    }

    // ---------------------------------------------------------------- scope

    @Test
    void teamLeadersAndSupervisorsActOnlyOnTheirLinesAndTheWorkersShift() throws Exception {
        // Day TL: day worker yes, night worker no, other line no.
        certs.assess(user(tlDay), dayWorker, s2, "I", RATED, null);
        assertEquals("cert.notAllowed", keyOf(() -> certs.assess(user(tlDay), nightWorker, s2, "I", RATED, null)));
        assertEquals("cert.notAllowed", keyOf(() -> certs.assess(user(tlDay), dayWorker, t1, "I", RATED, null)));
        // Night TL for the night worker.
        certs.assess(user(tlNight), nightWorker, s2, "I", RATED, null);
        // No shift on record: either shift's TL.
        certs.assess(user(tlNight), noShiftWorker, s2, "I", RATED, null);
        // Leading a line covers its sublines.
        certs.assess(user(tlDay), dayWorker, b1, "I", RATED, null);
        // QUALITY and ADMIN do not record assessments.
        assertEquals("cert.notAllowed", keyOf(() -> certs.assess(user(quality), dayWorker, t1, "I", RATED, null)));
        assertEquals("cert.notAllowed", keyOf(() -> certs.assess(user(admin), dayWorker, t1, "I", RATED, null)));
    }

    @Test
    void sectionChoicesFollowTheScope() throws Exception {
        List<LineSections> day = certs.assessableSections(user(tlDay), dayWorker);
        assertEquals(2, day.size()); // Line 1 and its subline; not Line 2
        assertEquals("Line 1", day.get(0).getLine().getName());
        assertEquals(2, day.get(0).getSections().size());
        assertTrue(certs.assessableSections(user(tlDay), nightWorker).isEmpty());
        assertTrue(certs.assessableSections(user(quality), dayWorker).isEmpty());
        assertTrue(certs.assessableSections(user(tlDay), tlDay).isEmpty());
    }

    // ---------------------------------------------------------------- approving

    @Test
    void approvalActivatesForTwelveMonthsAndSupersedesTheOldOne() throws Exception {
        long first = certified(dayWorker, s1, "U");
        assertEquals("ACTIVE", status(first));
        assertEquals("2026-11-20", TestData.one(ds,
                "SELECT TO_CHAR(approved_on, 'YYYY-MM-DD') FROM certification WHERE cert_id = ?", first));
        assertEquals("2027-11-20", TestData.one(ds,
                "SELECT TO_CHAR(expires_on, 'YYYY-MM-DD') FROM certification WHERE cert_id = ?", first));

        clock.advance(Duration.ofDays(200));
        long second = certified(dayWorker, s1, "O");
        assertEquals("SUPERSEDED", status(first));
        assertEquals(String.valueOf(second),
                TestData.one(ds, "SELECT superseded_by_id FROM certification WHERE cert_id = ?", first));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM certification WHERE employee_id = ? "
                + "AND section_id = ? AND status = 'ACTIVE'", dayWorker, s1));
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'CERT_APPROVE' AND entity_id = ?",
                second).contains("supersedes cert [" + first + "]"));
    }

    @Test
    void onlyTheWorkersSupervisorApprovesAndOnlyOnce() throws Exception {
        long certId = certs.assess(user(tlDay), dayWorker, s2, "U", RATED, null, sig(tlDay));
        long svSig = sig(sv);
        assertEquals("cert.notAllowed", keyOf(() -> certs.approve(user(sv2), certId, null, svSig))); // night SV
        assertEquals("cert.notAllowed", keyOf(() -> certs.approve(user(tlDay), certId, null, svSig)));
        assertEquals("cert.notAllowed", keyOf(() -> certs.approve(user(quality), certId, null, svSig)));
        certs.approve(user(sv), certId, "ok", svSig);
        assertEquals("cert.changed", keyOf(() -> certs.approve(user(sv), certId, null, svSig)));
        assertEquals("cert.changed", keyOf(() -> certs.reject(user(sv), certId, "too late")));
    }

    @Test
    void selfApprovalFollowsTheSetting() throws Exception {
        // Seeded Y (owner, 2026-12-03); ADMIN can set it to N, which this checks first.
        TestData.exec(ds, "UPDATE app_setting SET setting_value = 'N' WHERE setting_key = 'ALLOW_SELF_APPROVAL'");
        long certId = certs.assess(user(sv), dayWorker, s2, "U", RATED, null);
        long svSig = sig(sv);
        assertEquals("cert.selfApproval", keyOf(() -> certs.approve(user(sv), certId, null, svSig)));
        assertFalse(certs.cert(user(sv), certId).isCanApprove());
        // The SV still sees it in their queue (another SV of the line must approve).
        assertEquals(1, certs.pendingFor(user(sv)).size());

        TestData.exec(ds, "UPDATE app_setting SET setting_value = 'Y' WHERE setting_key = 'ALLOW_SELF_APPROVAL'");
        assertTrue(certs.cert(user(sv), certId).isCanApprove());
        // An SV's assessment still needs the worker's TL to sign before it is approved.
        assertEquals("cert.tlSignFirst", keyOf(() -> certs.approve(user(sv), certId, null, svSig)));
        certs.signAsTl(user(tlDay), certId, sig(tlDay));
        certs.approve(user(sv), certId, null, svSig);
        assertEquals("ACTIVE", status(certId));
    }

    @Test
    void rejectionNeedsANoteAndAllowsANewAssessment() throws Exception {
        long certId = certs.assess(user(tlDay), dayWorker, s2, "U", RATED, null);
        assertEquals("cert.rejectNote", keyOf(() -> certs.reject(user(sv), certId, "  ")));
        certs.reject(user(sv), certId, "Cycle time not met");
        assertEquals("REJECTED", status(certId));
        assertEquals("Cycle time not met",
                TestData.one(ds, "SELECT decision_note FROM certification WHERE cert_id = ?", certId));
        certs.assess(user(tlDay), dayWorker, s2, "U", RATED, null);
    }

    @Test
    void pendingQueueDependsOnTheRole() throws Exception {
        certs.assess(user(tlDay), dayWorker, s2, "U", RATED, null);
        certs.assess(user(tlNight), nightWorker, s2, "U", RATED, null);
        assertEquals(1, certs.pendingFor(user(sv)).size());
        assertEquals("3001", certs.pendingFor(user(sv)).get(0).getAssociateId());
        assertEquals(1, certs.pendingFor(user(tlNight)).size());
        assertEquals(2, certs.pendingFor(user(quality)).size());
    }

    // ---------------------------------------------------------------- signatures (owner, 2026-12-01)

    @Test
    void theTeamLeaderAndTheSupervisorBothSign() throws Exception {
        // The form: a TL must sign; the signature goes on the assessment.
        assertEquals("cert.signRequired", keyOf(() -> certs.assessSigned(user(tlDay), dayWorker, s2, "U", RATED,
                null, null)));
        long tlSig = sig(tlDay);
        long certId = certs.assessSigned(user(tlDay), dayWorker, s2, "U", RATED, null, tlSig);
        CertRow c = certs.cert(user(sv), certId);
        assertTrue(c.isTlSigned());
        assertEquals(Long.valueOf(tlSig), c.getTlSignatureId());
        assertTrue(c.getTlSignedBy().contains("2003") || c.getTlSignedBy().length() > 0);
        assertFalse(c.isSvSigned());

        // Nobody signs with someone else's signature; an empty box is no signature.
        assertEquals("cert.signatureBad", keyOf(() -> certs.approve(user(sv), certId, null, tlSig)));
        assertEquals("cert.signRequired", keyOf(() -> certs.saveSignature(user(sv), TestData.emptySignature())));
        assertEquals("cert.signatureBad", keyOf(() -> certs.saveSignature(user(sv), "data:image/png;base64,AAAA")));
        // ADMIN never signs (QUALITY may since 2026-12-05: it can approve training certificates).
        assertEquals("cert.notAllowed", keyOf(() -> certs.saveSignature(user(admin), TestData.signature())));

        long svSig = sig(sv);
        certs.approve(user(sv), certId, null, svSig);
        c = certs.cert(user(quality), certId);
        assertEquals("ACTIVE", c.getStatus());
        assertEquals(Long.valueOf(svSig), c.getSvSignatureId());
        assertTrue(certs.signatureImage(svSig).length > 100);
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'CERT_APPROVE'")
                .contains("signed (signature " + svSig + ")"));

        // Recorded without a signature (as a questionnaire answer): the worker's TL, or the SV
        // who recorded it (owner, 2026-12-03), signs it, once.
        long bySv = certs.assess(user(sv), dayWorker, b1, "I", RATED, null);
        assertTrue(certs.cert(user(tlDay), bySv).isCanSignTl());
        assertTrue(certs.cert(user(sv), bySv).isCanSignTl());
        assertFalse(certs.cert(user(tlNight), bySv).isCanSignTl());
        assertEquals(1, certs.pendingFor(user(tlDay)).size()); // waiting for tlDay's signature
        assertEquals("cert.notAllowed", keyOf(() -> certs.signAsTl(user(tlNight), bySv, sig(tlNight))));
        certs.signAsTl(user(tlDay), bySv, tlSig);
        assertEquals("cert.changed", keyOf(() -> certs.signAsTl(user(sv), bySv, svSig)));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'CERT_SIGN_TL'"));
    }

    @Test
    void everyCertificationIsListedNewestFirstWithFilters() throws Exception {
        // Owner, 2026-12-03: approved ones leave Approvals but stay findable here.
        long svSig = sig(sv);
        long approved = certs.assessSigned(user(sv), dayWorker, s2, "U", RATED, null, svSig);
        certs.approve(user(sv), approved, null, svSig);
        long pending = certs.assess(user(sv), noShiftWorker, s2, "L", RATED, null);
        com.ajinusa.aspire.model.PageRequest newest = com.ajinusa.aspire.model.PageRequest.parse(null, null, null, null,
                com.ajinusa.aspire.dao.CertificationDao.LIST_SORT_KEYS, "date", false);

        com.ajinusa.aspire.model.Page<CertRow> all = certs.listAll(new com.ajinusa.aspire.dao.CertificationDao.ListFilter(), newest);
        assertEquals(2, all.getTotal());
        assertEquals(pending, all.getRows().get(0).getCertId()); // newest first
        assertEquals(approved, all.getRows().get(1).getCertId());

        com.ajinusa.aspire.dao.CertificationDao.ListFilter f = new com.ajinusa.aspire.dao.CertificationDao.ListFilter();
        f.state = "ACTIVE";
        assertEquals(approved, certs.listAll(f, newest).getRows().get(0).getCertId());
        f.state = "PENDING";
        assertEquals(1, certs.listAll(f, newest).getTotal());
        f.state = "EXPIRED";
        assertEquals(0, certs.listAll(f, newest).getTotal());
        f = new com.ajinusa.aspire.dao.CertificationDao.ListFilter();
        f.levelCode = "L";
        assertEquals(pending, certs.listAll(f, newest).getRows().get(0).getCertId());
        f = new com.ajinusa.aspire.dao.CertificationDao.ListFilter();
        f.shift = "NIGHT"; // the worker with no shift on record shows with either
        assertEquals(pending, certs.listAll(f, newest).getRows().get(0).getCertId());
        assertEquals(1, certs.listAll(f, newest).getTotal());

        // Oldest first when asked.
        com.ajinusa.aspire.model.PageRequest oldest = com.ajinusa.aspire.model.PageRequest.parse(null, null, "date", "asc",
                com.ajinusa.aspire.dao.CertificationDao.LIST_SORT_KEYS, "date", false);
        assertEquals(approved, certs.listAll(new com.ajinusa.aspire.dao.CertificationDao.ListFilter(), oldest)
                .getRows().get(0).getCertId());
    }

    @Test
    void aSupervisorCertifyingFromTheRosterApprovesAtOnce() throws Exception {
        // Owner, 2026-12-04: no TL needed, approved and signed with the SV's one signature.
        assertEquals("cert.notAllowed", keyOf(() -> certs.assessAndApproveOnRoster(user(tlDay), dayWorker, s2,
                "U", RATED, null, sig(tlDay))));
        assertEquals("cert.signRequired", keyOf(() -> certs.assessAndApproveOnRoster(user(sv), dayWorker, s2,
                "U", RATED, null, null)));
        long old = certified(dayWorker, s2, "L");
        long svSig = sig(sv);
        assertTrue(certs.assessAndApproveOnRoster(user(sv), dayWorker, s2, "U", RATED, null, svSig));
        long certId = id("SELECT MAX(cert_id) FROM certification WHERE employee_id = ? AND section_id = ?",
                dayWorker, s2);
        CertRow c = certs.cert(user(quality), certId);
        assertEquals("ACTIVE", c.getStatus());
        assertEquals(Long.valueOf(svSig), c.getSvSignatureId());
        assertTrue(c.isAssessSignedBySv());
        assertEquals("SUPERSEDED", status(old));
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'CERT_APPROVE' "
                + "AND entity_id = ?", certId).contains("while filling the roster"));

        // While ADMIN does not allow self-approval, it stays PENDING (signed by the SV).
        TestData.exec(ds, "UPDATE app_setting SET setting_value = 'N' WHERE setting_key = 'ALLOW_SELF_APPROVAL'");
        try {
            assertFalse(certs.assessAndApproveOnRoster(user(sv), dayWorker, b1, "L", RATED, null, svSig));
            assertEquals("PENDING", TestData.one(ds, "SELECT status FROM certification WHERE employee_id = ? "
                    + "AND section_id = ?", dayWorker, b1));
        } finally {
            TestData.exec(ds, "UPDATE app_setting SET setting_value = 'Y' WHERE setting_key = 'ALLOW_SELF_APPROVAL'");
        }
    }

    @Test
    void aSupervisorsAssessmentNeedsNoTeamLeaderSignature() throws Exception {
        // The form: the SV must sign too (owner, 2026-12-03) ...
        assertEquals("cert.signRequired", keyOf(() -> certs.assessSigned(user(sv), dayWorker, s2, "U", RATED,
                null, null)));
        long svSig = sig(sv);
        long certId = certs.assessSigned(user(sv), dayWorker, s2, "U", RATED, null, svSig);
        CertRow c = certs.cert(user(sv), certId);
        assertTrue(c.isTlSigned());              // the assessment is signed ...
        assertTrue(c.isAssessSignedBySv());      // ... by the supervisor
        assertFalse(c.isCanSignTl());            // nothing for the TL to sign
        assertTrue(c.isCanApprove());
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'CERT_ASSESS'")
                .contains("signed by the SV"));
        // ... and approving still asks for the SV's signature (self-approval allowed).
        certs.approve(user(sv), certId, null, svSig);
        c = certs.cert(user(quality), certId);
        assertEquals("ACTIVE", c.getStatus());
        assertEquals(Long.valueOf(svSig), c.getSvSignatureId());

        // Another SV cannot sign an SV's unsigned assessment for them.
        long unsigned = certs.assess(user(sv), dayWorker, b1, "I", RATED, null);
        assertFalse(certs.cert(user(tlNight), unsigned).isCanSignTl());
        certs.signAsTl(user(sv), unsigned, svSig);
        assertTrue(certs.cert(user(sv), unsigned).isAssessSignedBySv());
    }

    @Test
    void oneSignatureForABundle() throws Exception {
        // The SV recorded three; the day TL signs two of them at once (the third is a night worker's).
        long a = certs.assess(user(sv), dayWorker, s2, "U", RATED, null);
        long b = certs.assess(user(sv), noShiftWorker, s2, "U", RATED, null);
        long n = certs.assess(user(tlNight), nightWorker, s2, "U", RATED, null);
        long tlSig = sig(tlDay);
        CertificationService.BundleResult signed = certs.signManyAsTl(user(tlDay), Arrays.asList(a, b, n), tlSig);
        assertEquals(2, signed.getDone());
        assertEquals(1, signed.getFailed().size());
        assertEquals("cert.notAllowed", signed.getFailed().get(0).getReason().getKey());

        // The day SV approves both with ONE signature (self-approval allowed for this test);
        // the night worker's is not theirs and is listed as not done.
        TestData.exec(ds, "UPDATE app_setting SET setting_value = 'Y' WHERE setting_key = 'ALLOW_SELF_APPROVAL'");
        long svSig = sig(sv);
        CertificationService.BundleResult approved = certs.approveMany(user(sv), Arrays.asList(a, b, n), null, svSig);
        assertEquals(2, approved.getDone());
        assertEquals(1, approved.getFailed().size());
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM certification WHERE sv_signature_id = ? "
                + "AND status = 'ACTIVE'", svSig));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM certification WHERE tl_signature_id = ?", tlSig));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM signature")); // stored once each, never copied
    }

    // ---------------------------------------------------------------- voiding

    @Test
    void voidNeedsAReasonAndOtherNeedsANote() throws Exception {
        long certId = certified(dayWorker, s2, "U");
        assertEquals("cert.voidReason", keyOf(() -> certs.voidCert(user(sv), certId, "", null)));
        assertEquals("cert.voidReason", keyOf(() -> certs.voidCert(user(sv), certId, "MADE_UP", null)));
        assertEquals("cert.voidNote", keyOf(() -> certs.voidCert(user(sv), certId, "OTHER", " ")));
        certs.voidCert(user(sv), certId, "QUALITY_ESCAPE", null);
        assertEquals("VOIDED", status(certId));
        assertEquals("cert.changed", keyOf(() -> certs.voidCert(user(sv), certId, "QUALITY_ESCAPE", null)));
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'CERT_VOID'")
                .contains("reason QUALITY_ESCAPE"));
    }

    @Test
    void qualityVoidsAnywhereSupervisorsOnlyInScopeTeamLeadersNever() throws Exception {
        long a = certified(dayWorker, s2, "U");
        long b = certified(dayWorker, b1, "U");
        assertEquals("cert.notAllowed", keyOf(() -> certs.voidCert(user(sv2), a, "PROCESS_CHANGE", null)));
        assertEquals("cert.notAllowed", keyOf(() -> certs.voidCert(user(tlDay), a, "PROCESS_CHANGE", null)));
        assertEquals("cert.notAllowed", keyOf(() -> certs.voidCert(user(admin), a, "PROCESS_CHANGE", null)));
        certs.voidCert(user(quality), a, "FAILED_QC_TRAINING", null);
        certs.voidCert(user(sv), b, "OTHER", "Moved to another plant");
        assertEquals("VOIDED", status(a));
        assertEquals("VOIDED", status(b));
    }

    // ---------------------------------------------------------------- expiry

    @Test
    void expiredMeansActiveAndPastTheDateNotQualifiedAnyMore() throws Exception {
        long certId = certified(dayWorker, s2, "U");
        CertRow now = certs.cert(user(sv), certId);
        assertTrue(now.isQualified());
        assertFalse(now.isExpiringSoon());

        clock.advance(Duration.ofDays(350)); // within 30 days of 2027-11-20
        CertRow soon = certs.cert(user(sv), certId);
        assertTrue(soon.isExpiringSoon() && soon.isQualified());

        clock.advance(Duration.ofDays(20)); // past it
        CertRow expired = certs.cert(user(sv), certId);
        assertTrue(expired.isExpired());
        assertFalse(expired.isQualified());
        assertEquals("ACTIVE", expired.getStatus()); // expired is not a stored status
        assertTrue(expired.isCanVoid());               // and can still be voided
        // Level I or L is never "qualified".
        long l = certified(dayWorker, b1, "L");
        assertFalse(certs.cert(user(sv), l).isQualified());
    }
}
