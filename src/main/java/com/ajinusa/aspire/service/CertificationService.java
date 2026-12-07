package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.CertificationDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.CertRow;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.LineSections;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.model.RefOption;
import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.util.Texts;
import com.ajinusa.aspire.util.UserException;

/**
 * Certifications (CLAUDE.md "Certification rules"):
 *
 *   record assessment (TL/SV, per section) -> PENDING
 *   approve (SV)              -> ACTIVE, expires after RECERT_MONTHS; the previous
 *                                ACTIVE one for the same employee + section -> SUPERSEDED
 *   reject (SV, note needed)  -> REJECTED
 *   void (SV or QUALITY, reason needed; OTHER needs a note) -> VOIDED
 *
 * Who may act on which certification:
 *  - TL/SV: only for a worker on a line they lead, on the WORKER's shift
 *    (CurrentUser.coversWorker). Sublines follow their main line's TL unless they have
 *    a TL of their own for that shift (management matrix).
 *  - QUALITY may void anywhere. ADMIN does none of these.
 *  - Nobody records, approves, rejects or voids their OWN certification.
 *  - An SV may approve an assessment they recorded only if ALLOW_SELF_APPROVAL = Y.
 *
 * Safety: the employee's row is locked while checking and saving, and every
 * status change is guarded (WHERE status = ...), so two people acting at
 * once cannot create two PENDING or two ACTIVE certifications, or act on a
 * certification someone else just changed. Every change is audited in the
 * same transaction. Nothing is ever deleted.
 */
public class CertificationService {

    /** Longest note (assessment_note, decision_note, void_note). */
    public static final int MAX_NOTE = 1000;

    private static final String NOT_ALLOWED = "cert.notAllowed";

    private final DataSource dataSource;
    private final Clock clock;
    private final AuditDao auditDao;
    private final CertificationDao dao = new CertificationDao();
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final StructureDao structureDao = new StructureDao();

    public CertificationService(DataSource dataSource) {
        this(dataSource, com.ajinusa.aspire.util.AppClock.INSTANCE); // real time (moved only by a tester on a dev server)
    }

    public CertificationService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
        this.auditDao = new AuditDao(clock);
    }

    // ================================================================ reading

    /**
     * Every certification, in batches (owner, 2026-12-03: approved ones must still be
     * findable; newest first by default). Read only, everyone signed in, like a worker's page.
     * The filter's today / warning days are filled in here.
     */
    public Page<CertRow> listAll(CertificationDao.ListFilter filter, PageRequest req) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            filter.today = LocalDate.now(clock);
            filter.warningDays = Settings.getInt(conn, Settings.EXPIRY_WARNING_DAYS);
            Page<CertRow> page = dao.listAll(conn, filter, req);
            for (CertRow c : page.getRows()) {
                c.markDates(filter.today, filter.warningDays);
            }
            return page;
        }
    }

    /** Workers to pick from: ID or name search; terminated ones only when asked. */
    public Page<UserRow> searchWorkers(String search, boolean includeTerminated, PageRequest req)
            throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return employeeDao.searchUsers(conn, Texts.clean(search), includeTerminated ? null : "ACTIVE", false, req);
        }
    }

    public UserRow worker(long employeeId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            UserRow w = employeeDao.findUser(conn, employeeId);
            if (w == null) {
                throw new UserException("error.notFound.text");
            }
            return w;
        }
    }

    /** Every certification of a worker, with what this user may do on each. */
    public List<CertRow> workerCerts(CurrentUser user, long employeeId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            List<CertRow> rows = dao.forEmployee(conn, employeeId);
            prepare(conn, user, rows);
            return rows;
        }
    }

    /** One certification, with what this user may do on it. */
    public CertRow cert(CurrentUser user, long certId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            CertRow c = dao.find(conn, certId);
            if (c == null) {
                throw new UserException("error.notFound.text");
            }
            List<CertRow> one = new ArrayList<CertRow>();
            one.add(c);
            prepare(conn, user, one);
            return c;
        }
    }

    /**
     * Pending assessments this user should see:
     * SV = the ones they may approve or reject; TL = the ones they recorded;
     * QUALITY and ADMIN = all (read only).
     */
    public List<CertRow> pendingFor(CurrentUser user) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            List<CertRow> all = dao.allPending(conn);
            prepare(conn, user, all);
            Map<Long, Long> parents = scope(conn);
            List<CertRow> out = new ArrayList<CertRow>();
            for (CertRow c : all) {
                // An SV also sees the ones they recorded themselves (another SV must approve those).
                // A TL sees the ones they recorded and the ones waiting for their signature.
                if (user.isSv() ? mayDecide(user, c, parents)
                        : user.isTl() ? c.getAssessedById() == user.getEmployeeId() || c.isCanSignTl()
                        : user.isQuality() || user.isAdmin()) {
                    out.add(c);
                }
            }
            return out;
        }
    }

    /** The lines and active sections this user may record an assessment on for this worker. */
    public List<LineSections> assessableSections(CurrentUser user, long employeeId) throws SQLException {
        List<LineSections> out = new ArrayList<LineSections>();
        if (!(user.isTl() || user.isSv())) {
            return out;
        }
        try (Connection conn = dataSource.getConnection()) {
            UserRow worker = employeeDao.findUser(conn, employeeId);
            if (worker == null || !worker.isActive() || worker.getEmployeeId() == user.getEmployeeId()) {
                return out;
            }
            Map<Long, Long> parents = scope(conn);
            for (LineRow line : StructureService.tree(structureDao.allLines(conn), null, null, "name", true)) {
                if (!line.isActive() || !covers(user, line.getLineId(), worker.getShiftCode(), parents)) {
                    continue;
                }
                List<SectionRow> sections = new ArrayList<SectionRow>();
                for (SectionRow s : structureDao.sectionsOfLine(conn, line.getLineId())) {
                    if (s.isActive()) {
                        sections.add(s);
                    }
                }
                if (!sections.isEmpty()) {
                    out.add(new LineSections(line, sections));
                }
            }
        }
        return out;
    }

    public SectionRow section(long sectionId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            SectionRow s = structureDao.findSection(conn, sectionId);
            if (s == null) {
                throw new UserException("error.notFound.text");
            }
            return s;
        }
    }

    public LineRow line(long lineId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return structureDao.findLine(conn, lineId);
        }
    }

    public List<RefOption> levels() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.levels(conn);
        }
    }

    public List<RefOption> voidReasons() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.voidReasons(conn);
        }
    }

    // ================================================================ changes

    /** Possible ratings of each item, best first. */
    public static final List<String> RATINGS =
            java.util.Collections.unmodifiableList(java.util.Arrays.asList("GOOD", "OK", "NEEDS_WORK"));
    /** The four rated items, in screen order (form fields rating_<item>). */
    public static final List<String> ITEMS =
            java.util.Collections.unmodifiableList(java.util.Arrays.asList("quality", "safety", "cycle", "standard"));

    /**
     * Records an assessment (TL or SV) as PENDING and returns its cert_id.
     * Assessments are per SECTION (owner, 2026-11-24): no per-station checks.
     * Every assessment rates Quality, Safety, Cycle time and Follows standard work
     * (owner, 2026-11-30; same four items as the new-hire questionnaire).
     *
     * @param ratings one of RATINGS per item of ITEMS, all required
     */
    public long assess(final CurrentUser user, final long employeeId, final long sectionId, final String levelCode,
                       final List<String> ratings, String noteText) throws SQLException {
        return assess(user, employeeId, sectionId, levelCode, ratings, noteText, null);
    }

    /**
     * Records an assessment with the TL's signature (owner, 2026-12-01): a TL must sign
     * (tlSignatureId = a signature this TL drew, see saveSignature; the same one may be
     * used for a bundle of workers). An SV who records an assessment signs it themselves
     * (owner, 2026-12-03): no TL signature is needed then; the SV's signature is kept in
     * the assessment's signature column (tl_signature_id; the signature row says who).
     * Without a signature (questionnaire answers) the worker's TL, or the SV who recorded
     * it, signs later (signAsTl). Approving needs the assessment signed, then the
     * approving SV signs too (also when it is the same SV).
     */
    public long assess(final CurrentUser user, final long employeeId, final long sectionId, final String levelCode,
                       final List<String> ratings, String noteText, final Long tlSignatureId) throws SQLException {
        if (!(user.isTl() || user.isSv())) {
            throw new UserException(NOT_ALLOWED);
        }
        checkRatings(ratings);
        final String note = note(noteText);
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                return assessIn(conn, user, employeeId, sectionId, levelCode, ratings, note, tlSignatureId);
            }
        });
    }

    /**
     * An SV filling a roster certifies someone (owner, 2026-12-04): no TL is needed, the
     * certification is approved and signed at once. The SV's ONE signature is both the
     * assessment's and the approval's; recorded and approved in one transaction (ACTIVE from
     * today, the previous ACTIVE one superseded). While ADMIN has set ALLOW_SELF_APPROVAL to
     * N, it stays PENDING like any other assessment. Returns true when approved.
     */
    public boolean assessAndApproveOnRoster(final CurrentUser user, final long employeeId, final long sectionId,
                                            final String levelCode, final List<String> ratings, String noteText,
                                            final Long signatureId) throws SQLException {
        if (!user.isSv()) {
            throw new UserException(NOT_ALLOWED);
        }
        if (signatureId == null) {
            throw new UserException("cert.signRequired");
        }
        checkRatings(ratings);
        final String note = note(noteText);
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                long certId = assessIn(conn, user, employeeId, sectionId, levelCode, ratings, note, signatureId);
                if (!Settings.getYes(conn, Settings.ALLOW_SELF_APPROVAL)) {
                    return false;
                }
                approveIn(conn, user, certId, null, signatureId, true);
                return true;
            }
        });
    }

    /** The steps of assess, inside the caller's transaction. */
    private long assessIn(Connection conn, CurrentUser user, long employeeId, long sectionId, String levelCode,
                          List<String> ratings, String note, Long tlSignatureId) throws SQLException {
        dao.lockEmployee(conn, employeeId);
        UserRow worker = activeWorker(conn, user, employeeId);
        SectionRow section = structureDao.findSection(conn, sectionId);
        LineRow line = section == null ? null : structureDao.findLine(conn, section.getLineId());
        if (section == null || !section.isActive() || !line.isActive()) {
            throw new UserException("cert.sectionInactive");
        }
        if (!covers(user, section.getLineId(), worker.getShiftCode(), scope(conn))) {
            throw new UserException(NOT_ALLOWED);
        }
        RefOption level = level(conn, levelCode);
        if (dao.count(conn, employeeId, sectionId, "PENDING") > 0) {
            throw new UserException("cert.pendingExists");
        }
        Long signature = tlSignatureId != null ? ownSignature(conn, user, tlSignatureId) : null;
        String signer = user.isSv() ? "the SV" : "the TL";
        long certId = dao.insertPending(conn, employeeId, sectionId, level.getCode(),
                user.getEmployeeId(), auditDao.now(), note, ratings);
        if (signature != null) {
            dao.signAsTl(conn, certId, signature);
        }
        auditDao.log(conn, user.getEmployeeId(), null, "CERT_ASSESS", "CERTIFICATION", certId,
                who(worker) + ", line " + line.getLineCode() + " section " + section.getSectionCode()
                + ": level " + level.getCode() + " recorded (PENDING), ratings "
                + String.join("/", ratings)
                + (signature != null ? "; signed by " + signer + " (signature " + signature + ")"
                        : "; waiting for a signature on the assessment"));
        return certId;
    }

    /** The assessment form: as assess, but the TL or SV recording it MUST sign (owner, 2026-12-01 / -03). */
    public long assessSigned(CurrentUser user, long employeeId, long sectionId, String levelCode,
                             List<String> ratings, String noteText, Long tlSignatureId) throws SQLException {
        if ((user.isTl() || user.isSv()) && tlSignatureId == null) {
            throw new UserException("cert.signRequired");
        }
        return assess(user, employeeId, sectionId, levelCode, ratings, noteText, tlSignatureId);
    }

    // ================================================================ signatures (owner, 2026-12-01)

    /**
     * Stores a signature this user just drew (js/signature-pad.js "data:image/png;base64,...")
     * and returns its id. The same signature may then be used for a bundle of
     * assessments or approvals (the screen keeps its id for the user's session).
     */
    public long saveSignature(final CurrentUser user, String dataUrl) throws SQLException {
        // TL / SV (certifications, warnings), QUALITY and the Training Manager (trainings, 2026-12-05).
        if (!(user.isTl() || user.isSv() || user.isQuality() || user.isTraining())) {
            throw new UserException(NOT_ALLOWED);
        }
        final byte[] png = com.ajinusa.aspire.util.SignatureImage.decode(dataUrl);
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                return dao.insertSignature(conn, user.getEmployeeId(), auditDao.now(), png);
            }
        });
    }

    /** The PNG of a signature (shown on certification pages and records), or null. */
    public byte[] signatureImage(long signatureId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.signatureImage(conn, signatureId);
        }
    }

    /** A signature id this user drew themselves (never someone else's). */
    private Long ownSignature(Connection conn, CurrentUser user, long signatureId) throws SQLException {
        Long owner = dao.signatureOwner(conn, signatureId);
        if (owner == null || owner != user.getEmployeeId()) {
            throw new UserException("cert.signatureBad");
        }
        return signatureId;
    }

    /**
     * Signs a PENDING assessment that has no signature yet (from an end-of-shift
     * questionnaire, or recorded before 2026-12-03 by an SV): the worker's TL (TL of the
     * worker's line + shift), or the SV who recorded it (owner, 2026-12-03). Never one's
     * own certification.
     */
    public void signAsTl(final CurrentUser user, final long certId, final long signatureId) throws SQLException {
        if (!user.isTl() && !user.isSv()) {
            throw new UserException(NOT_ALLOWED);
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                CertRow c = dao.find(conn, certId);
                if (c == null) {
                    throw new UserException("error.notFound.text");
                }
                dao.lockEmployee(conn, c.getEmployeeId());
                if (c.getEmployeeId() == user.getEmployeeId()) {
                    throw new UserException("cert.self");
                }
                if (!covers(user, c.getLineId(), c.getEmployeeShift(), scope(conn))
                        || (user.isSv() && c.getAssessedById() != user.getEmployeeId())) {
                    throw new UserException(NOT_ALLOWED);
                }
                long sig = ownSignature(conn, user, signatureId);
                if (dao.signAsTl(conn, certId, sig) != 1) {
                    throw new UserException("cert.changed");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "CERT_SIGN_TL", "CERTIFICATION", certId,
                        what(c) + ": signed by " + (user.isSv() ? "the SV who recorded it" : "the TL")
                        + " (signature " + sig + ")");
                return null;
            }
        });
    }

    /** What a bundle did: how many succeeded, and why the others did not. */
    public static final class BundleResult {
        private int done;
        private final List<Failure> failed = new ArrayList<Failure>();

        public int getDone() { return done; }
        public List<Failure> getFailed() { return failed; }
    }

    /** One certification of a bundle that could not be done, and why. */
    public static final class Failure {
        private final String label;
        private final com.ajinusa.aspire.util.Msg reason;

        Failure(String label, com.ajinusa.aspire.util.Msg reason) {
            this.label = label;
            this.reason = reason;
        }

        /** "Last, First · Line: Section". */
        public String getLabel() { return label; }
        public com.ajinusa.aspire.util.Msg getReason() { return reason; }
    }

    /** The TL signs several assessments with one signature (owner, 2026-12-01). */
    public BundleResult signManyAsTl(CurrentUser user, List<Long> certIds, long signatureId) throws SQLException {
        BundleResult r = new BundleResult();
        for (Long id : certIds) {
            try {
                signAsTl(user, id, signatureId);
                r.done++;
            } catch (UserException e) {
                r.failed.add(new Failure(label(id), e.getMsg()));
            }
        }
        return r;
    }

    /** The SV approves several assessments with one signature (owner, 2026-12-01). */
    public BundleResult approveMany(CurrentUser user, List<Long> certIds, String noteText, long signatureId)
            throws SQLException {
        BundleResult r = new BundleResult();
        for (Long id : certIds) {
            try {
                approve(user, id, noteText, signatureId);
                r.done++;
            } catch (UserException e) {
                r.failed.add(new Failure(label(id), e.getMsg()));
            }
        }
        return r;
    }

    /** "Last, First · Line: Section" of a certification, for bundle results. */
    private String label(long certId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            CertRow c = dao.find(conn, certId);
            return c == null ? "#" + certId : c.getEmployeeName() + " · " + c.getLineName() + ": " + c.getSectionName();
        }
    }

    /** All four items rated with a known value; else "rate all four" (cert.rateAll). */
    public static void checkRatings(List<String> ratings) {
        if (ratings == null || ratings.size() != ITEMS.size()) {
            throw new UserException("cert.rateAll");
        }
        for (String r : ratings) {
            if (!RATINGS.contains(r)) {
                throw new UserException("cert.rateAll");
            }
        }
    }

    /**
     * Approves a PENDING assessment (SV of the worker's line + shift): it becomes
     * ACTIVE from today for RECERT_MONTHS, and the worker's previous ACTIVE
     * certification for the same section becomes SUPERSEDED, in one transaction.
     */
    public void approve(final CurrentUser user, final long certId, String noteText, final long svSignatureId)
            throws SQLException {
        if (!user.isSv()) {
            throw new UserException(NOT_ALLOWED);
        }
        final String note = note(noteText);
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                approveIn(conn, user, certId, note, svSignatureId, false);
                return null;
            }
        });
    }

    /** The steps of approve, inside the caller's transaction (onRoster: see assessAndApproveOnRoster). */
    private void approveIn(Connection conn, CurrentUser user, long certId, String note, long svSignatureId,
                           boolean onRoster) throws SQLException {
        CertRow c = pendingToDecide(conn, user, certId);
        activeWorker(conn, user, c.getEmployeeId());
        if (c.getAssessedById() == user.getEmployeeId()
                && !Settings.getYes(conn, Settings.ALLOW_SELF_APPROVAL)) {
            throw new UserException("cert.selfApproval");
        }
        // Both sign (owner, 2026-12-01): the TL's signature first, then the SV's.
        if (!c.isTlSigned()) {
            throw new UserException("cert.tlSignFirst");
        }
        final long signature = ownSignature(conn, user, svSignatureId);
        LocalDate today = LocalDate.now(clock);
        LocalDate expires = today.plusMonths(Settings.getInt(conn, Settings.RECERT_MONTHS));

        // Supersede first, then approve: if the approval finds the row already
        // changed, the exception rolls the supersede back too.
        List<Long> superseded = new ArrayList<Long>();
        for (Long old : dao.activeIds(conn, c.getEmployeeId(), c.getSectionId())) {
            if (dao.supersede(conn, old, certId) == 1) {
                superseded.add(old);
            }
        }
        if (dao.approve(conn, certId, user.getEmployeeId(), auditDao.now(), note, today, expires,
                signature) != 1) {
            throw new UserException("cert.changed");
        }
        auditDao.log(conn, user.getEmployeeId(), null, "CERT_APPROVE", "CERTIFICATION", certId,
                what(c) + ": approved and signed (signature " + signature + ")"
                + (onRoster ? " by the SV who recorded it while filling the roster (no TL needed)" : "")
                + ", level " + c.getLevelCode() + ", expires " + expires
                + (superseded.isEmpty() ? "" : "; supersedes cert " + superseded));
    }

    /** Rejects a PENDING assessment (SV of the worker's line + shift); a note is required. */
    public void reject(final CurrentUser user, final long certId, String noteText) throws SQLException {
        if (!user.isSv()) {
            throw new UserException(NOT_ALLOWED);
        }
        final String note = note(noteText);
        if (note == null) {
            throw new UserException("cert.rejectNote");
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                CertRow c = pendingToDecide(conn, user, certId);
                if (dao.reject(conn, certId, user.getEmployeeId(), auditDao.now(), note) != 1) {
                    throw new UserException("cert.changed");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "CERT_REJECT", "CERTIFICATION", certId,
                        what(c) + ": rejected, level " + c.getLevelCode() + ". Note: " + note);
                return null;
            }
        });
    }

    /**
     * Voids an ACTIVE certification (expired ones too): SV of the worker's line + shift,
     * or QUALITY anywhere. A reason is required; reasons marked "note required" need a note.
     */
    public void voidCert(final CurrentUser user, final long certId, final String reasonCode, String noteText)
            throws SQLException {
        if (!(user.isSv() || user.isQuality())) {
            throw new UserException(NOT_ALLOWED);
        }
        final String note = note(noteText);
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                RefOption reason = null;
                for (RefOption r : dao.voidReasons(conn)) {
                    if (r.getCode().equals(reasonCode)) {
                        reason = r;
                    }
                }
                if (reason == null) {
                    throw new UserException("cert.voidReason");
                }
                if (reason.isFlag() && note == null) {
                    throw new UserException("cert.voidNote");
                }
                CertRow c = dao.find(conn, certId);
                if (c == null) {
                    throw new UserException("error.notFound.text");
                }
                dao.lockEmployee(conn, c.getEmployeeId());
                if (c.getEmployeeId() == user.getEmployeeId()) {
                    throw new UserException("cert.self");
                }
                if (!mayVoid(user, c, scope(conn))) {
                    throw new UserException(NOT_ALLOWED);
                }
                if (dao.voidCert(conn, certId, user.getEmployeeId(), auditDao.now(), reason.getCode(), note) != 1) {
                    throw new UserException("cert.changed");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "CERT_VOID", "CERTIFICATION", certId,
                        what(c) + ": voided, reason " + reason.getCode() + (note == null ? "" : ". Note: " + note));
                return null;
            }
        });
    }

    // ================================================================ rules (shared)

    /** Line -> parent line, for "leading a line covers its sublines". */
    private Map<Long, Long> scope(Connection conn) throws SQLException {
        Map<Long, Long> parents = new HashMap<Long, Long>();
        for (LineRow l : structureDao.allLines(conn)) {
            parents.put(l.getLineId(), l.getParentLineId());
        }
        return parents;
    }

    /** True if the user leads this line, or a line above it, on the worker's shift. */
    static boolean covers(CurrentUser user, long lineId, String workerShift, Map<Long, Long> parents) {
        // The user's scope already includes sublines that follow their parent line's TL
        // (model.LineLeaders); a subline with a TL of its own is that TL's, not the main
        // line's, so no walking up the tree here (parents kept for the callers).
        return user.coversWorker(lineId, workerShift);
    }

    private static boolean mayDecide(CurrentUser user, CertRow c, Map<Long, Long> parents) {
        return user.isSv() && c.getEmployeeId() != user.getEmployeeId()
                && covers(user, c.getLineId(), c.getEmployeeShift(), parents);
    }

    private static boolean mayVoid(CurrentUser user, CertRow c, Map<Long, Long> parents) {
        if (c.getEmployeeId() == user.getEmployeeId()) {
            return false;
        }
        return user.isQuality() || (user.isSv() && covers(user, c.getLineId(), c.getEmployeeShift(), parents));
    }

    /** Fills in expiry flags and the buttons this user may use. */
    private void prepare(Connection conn, CurrentUser user, List<CertRow> rows) throws SQLException {
        LocalDate today = LocalDate.now(clock);
        int warning = Settings.getInt(conn, Settings.EXPIRY_WARNING_DAYS);
        boolean selfOk = Settings.getYes(conn, Settings.ALLOW_SELF_APPROVAL);
        Map<Long, Long> parents = scope(conn);
        for (CertRow c : rows) {
            c.markDates(today, warning);
            c.setCanApprove(c.isPending() && mayDecide(user, c, parents)
                    && "ACTIVE".equals(c.getEmployeeStatus())
                    && (selfOk || c.getAssessedById() != user.getEmployeeId()));
            c.setCanVoid(c.isActive() && mayVoid(user, c, parents));
            c.setCanSignTl(c.isWaitingTlSignature()
                    && (user.isTl() || (user.isSv() && c.getAssessedById() == user.getEmployeeId()))
                    && c.getEmployeeId() != user.getEmployeeId()
                    && "ACTIVE".equals(c.getEmployeeStatus()) && covers(user, c.getLineId(), c.getEmployeeShift(), parents));
        }
    }

    /** Loads a PENDING certification an SV is about to approve or reject, after all checks. */
    private CertRow pendingToDecide(Connection conn, CurrentUser user, long certId) throws SQLException {
        CertRow c = dao.find(conn, certId);
        if (c == null) {
            throw new UserException("error.notFound.text");
        }
        dao.lockEmployee(conn, c.getEmployeeId());
        if (!c.isPending()) {
            throw new UserException("cert.changed");
        }
        if (c.getEmployeeId() == user.getEmployeeId()) {
            throw new UserException("cert.self");
        }
        if (!mayDecide(user, c, scope(conn))) {
            throw new UserException(NOT_ALLOWED);
        }
        return c;
    }

    /** The worker, who must exist, be ACTIVE and not be the user. */
    private UserRow activeWorker(Connection conn, CurrentUser user, long employeeId) throws SQLException {
        UserRow worker = employeeDao.findUser(conn, employeeId);
        if (worker == null) {
            throw new UserException("error.notFound.text");
        }
        if (worker.getEmployeeId() == user.getEmployeeId()) {
            throw new UserException("cert.self");
        }
        if (!worker.isActive()) {
            throw new UserException("cert.employeeInactive");
        }
        return worker;
    }

    private RefOption level(Connection conn, String levelCode) throws SQLException {
        for (RefOption l : dao.levels(conn)) {
            if (l.getCode().equals(levelCode)) {
                return l;
            }
        }
        throw new UserException("cert.levelInvalid");
    }

    private static String note(String text) {
        String note = text == null ? null : text.trim();
        if (note == null || note.isEmpty()) {
            return null;
        }
        if (note.length() > MAX_NOTE) {
            throw new UserException("cert.noteTooLong", MAX_NOTE);
        }
        return note;
    }

    private static String who(UserRow w) {
        return "Employee " + w.getAssociateId() + " (" + w.getLastName() + ", " + w.getFirstName() + ")";
    }

    private static String what(CertRow c) {
        return "Employee " + c.getAssociateId() + " (" + c.getEmployeeName() + "), section "
                + c.getSectionCode() + " of " + c.getLineName();
    }

}
