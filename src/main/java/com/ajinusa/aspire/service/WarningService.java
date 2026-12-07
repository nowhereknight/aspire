package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.CertificationDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.WarningDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.model.Role;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.model.Warning;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.AssociateIds;
import com.ajinusa.aspire.util.UserException;

/**
 * Warnings to team members (owner, 2026-12-05).
 *
 *  - An SV issues a DISCIPLINARY or NEGLIGENCE warning: reason, date of the incident and the
 *    plan for improvement. HR's attendance CSV creates ATTENDANCE warnings (WarningImportService).
 *  - The level is FIXED (owner): the step after the highest warning of the same ladder
 *    (attendance, or conduct = disciplinary + negligence) whose incident is within
 *    WARNING_COUNT_MONTHS before this one: verbal counseling, 1st, 2nd, 3rd, termination.
 *    Cancelled warnings do not count.
 *  - Every warning is SERVED by an SV: the worker signs and says whether they agree with the
 *    statements (comment optional), or refuses to sign and the reason is written down; the SV
 *    signs. Then it cannot change any more.
 *  - Who: an SV works with people of their own shift or with no shift (like planned
 *    absences: team members have no home line); HR and ADMIN see every warning and may cancel
 *    one (kept as CANCELLED, with a note). Nobody issues, serves or receives a warning of their
 *    own; TLs, QUALITY and the Training Manager see none.
 *  - Audited WARNING_ADD, WARNING_SERVE, WARNING_CANCEL (and WARNING_IMPORT for HR's file).
 */
public class WarningService {

    static final int MAX_TEXT = 2000;
    static final int MAX_NOTE = 1000;

    private final DataSource dataSource;
    private final Clock clock;
    private final WarningDao dao = new WarningDao();
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final CertificationDao certDao = new CertificationDao();
    private final AuditDao auditDao;

    public WarningService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public WarningService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
        this.auditDao = new AuditDao(clock);
    }

    // ------------------------------------------------------------------ who may do what

    public static boolean maySee(CurrentUser u) { return u.isSv() || u.isHr() || u.isAdmin(); }
    public static boolean mayIssue(CurrentUser u) { return u.isSv(); }
    public static boolean mayImport(CurrentUser u) { return u.isHr() || u.isAdmin(); }
    public static boolean mayCancel(CurrentUser u) { return u.isHr() || u.isAdmin(); }

    /** The SV's own shift (null = none on record). */
    private String svShift(Connection conn, CurrentUser user) throws SQLException {
        UserRow me = employeeDao.findUser(conn, user.getEmployeeId());
        return me == null ? null : me.getShiftCode();
    }

    /** May this user see / act for a person of this shift? HR and ADMIN: everyone. */
    private static boolean covers(CurrentUser user, String svShift, String workerShift) {
        if (user.isHr() || user.isAdmin()) {
            return true;
        }
        return user.isSv() && (svShift == null || workerShift == null || svShift.equals(workerShift));
    }

    // ------------------------------------------------------------------ the ladder

    /** The level a new warning of this kind would get for this person (the form shows it). */
    public String nextLevel(long employeeId, String kind, LocalDate incident) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return nextLevel(conn, employeeId, kind, incident);
        }
    }

    String nextLevel(Connection conn, long employeeId, String kind, LocalDate incident) throws SQLException {
        int months = Settings.getInt(conn, Settings.WARNING_COUNT_MONTHS);
        List<String> kinds = Warning.ATTENDANCE.equals(kind) ? Collections.singletonList(Warning.ATTENDANCE)
                : Arrays.asList(Warning.DISCIPLINARY, Warning.NEGLIGENCE);
        return Warning.nextLevel(dao.highestLevel(conn, employeeId, kinds, incident.minusMonths(months)));
    }

    /** Adds a warning at the next level (inside a transaction; the person's row is locked). */
    long add(Connection conn, Warning w, Long createdBy, Long importId, String importKey) throws SQLException {
        certDao.lockEmployee(conn, w.getEmployeeId());
        w.setLevelCode(nextLevel(conn, w.getEmployeeId(), w.getKind(), w.getIncidentDate()));
        return dao.insert(conn, w, createdBy, importId, importKey, auditDao.now());
    }

    // ------------------------------------------------------------------ issue (SV)

    /** What the SV's form sends. */
    public static final class Request {
        public Long pickId;
        public String typed;
        public String kind;
        public LocalDate incidentDate;
        public String reason;
        public String plan;
    }

    /** Issues a disciplinary / negligence warning. Returns its id (the serve page opens next). */
    public long issue(final CurrentUser user, final Request r) throws SQLException {
        if (!mayIssue(user)) {
            throw new UserException("warning.notAllowed");
        }
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                UserRow w = person(conn, r.pickId, r.typed);
                if (w == null || !w.isActive()) {
                    throw new UserException("warning.noPerson");
                }
                if (w.getEmployeeId() == user.getEmployeeId()) {
                    throw new UserException("warning.self");
                }
                if (!(Role.OPERATOR.equals(w.getRole()) || Role.TL.equals(w.getRole()))) {
                    throw new UserException("warning.onlyTeamMembers");
                }
                if (!covers(user, svShift(conn, user), w.getShiftCode())) {
                    throw new UserException("warning.otherShift");
                }
                // Owner, 2026-12-07: no new warning while an earlier one is not served yet (serve it,
                // cancel it or delete it first).
                certDao.lockEmployee(conn, w.getEmployeeId());
                if (dao.olderToServe(conn, w.getEmployeeId(), null) != null) {
                    throw new UserException("warning.previousNotServed");
                }
                if (r.kind == null || !Warning.SV_KINDS.contains(r.kind)) {
                    throw new UserException("warning.pickKind");
                }
                LocalDate today = LocalDate.now(clock);
                if (r.incidentDate == null || r.incidentDate.isAfter(today)) {
                    throw new UserException("warning.badDate");
                }
                String reason = text(r.reason, MAX_TEXT);
                String plan = text(r.plan, MAX_TEXT);
                if (reason == null) {
                    throw new UserException("warning.reasonRequired");
                }
                if (plan == null) {
                    throw new UserException("warning.planRequired");
                }
                Warning n = new Warning();
                n.setEmployeeId(w.getEmployeeId());
                n.setKind(r.kind);
                n.setIncidentDate(r.incidentDate);
                n.setReason(reason);
                n.setImprovementPlan(plan);
                n.setSource("MANUAL");
                long id = add(conn, n, user.getEmployeeId(), null, null);
                auditDao.log(conn, user.getEmployeeId(), null, "WARNING_ADD", "EMPLOYEE", w.getEmployeeId(),
                        "Warning #" + id + " " + w.getAssociateId() + ": " + n.getKind() + " " + n.getLevelCode()
                        + ", incident " + n.getIncidentDate());
                return id;
            }
        });
    }

    // ------------------------------------------------------------------ serve (SV)

    /** What the serve form sends. */
    public static final class Serve {
        public String plan;
        /** "Y" agrees with the statements, "N" does not. */
        public String agrees;
        public String comment;
        public boolean refused;
        public String refusalReason;
        /** The worker's drawing, "data:image/png;base64,...". */
        public String workerSignature;
        /** The SV's own signature (signature table). */
        public Long svSignatureId;
    }

    /** Serves a warning: the worker signs (or refuses, with the reason) and the SV signs. */
    public String serve(final CurrentUser user, final long warningId, final Serve s) throws SQLException {
        if (!mayIssue(user)) {
            throw new UserException("warning.notAllowed");
        }
        return Tx.run(dataSource, new Tx.Work<String>() {
            @Override
            public String run(Connection conn) throws SQLException {
                Warning w = dao.find(conn, warningId);
                if (w == null) {
                    throw new UserException("error.notFound.text");
                }
                if (w.getEmployeeId() == user.getEmployeeId() || !covers(user, svShift(conn, user), w.getShiftCode())) {
                    throw new UserException("warning.notAllowed");
                }
                if (!w.isToServe()) {
                    throw new UserException("cert.changed");
                }
                // Served in order (owner, 2026-12-07): an earlier warning still to serve comes first.
                if (dao.olderToServe(conn, w.getEmployeeId(), warningId) != null) {
                    throw new UserException("warning.servePreviousFirst");
                }
                String plan = text(s.plan, MAX_TEXT);
                if (plan == null) {
                    throw new UserException("warning.planRequired");
                }
                String comment = text(s.comment, MAX_NOTE);
                String agrees = null;
                String refusal = null;
                byte[] png = null;
                if (s.refused) {
                    refusal = text(s.refusalReason, MAX_NOTE);
                    if (refusal == null) {
                        throw new UserException("warning.refusalReasonRequired");
                    }
                } else {
                    if (!"Y".equals(s.agrees) && !"N".equals(s.agrees)) {
                        throw new UserException("warning.pickAgree");
                    }
                    agrees = s.agrees;
                    if (s.workerSignature == null || s.workerSignature.trim().isEmpty()) {
                        throw new UserException("warning.workerSignRequired");
                    }
                    png = com.ajinusa.aspire.util.SignatureImage.decode(s.workerSignature);
                }
                if (s.svSignatureId == null) {
                    throw new UserException("cert.signRequired");
                }
                Long owner = certDao.signatureOwner(conn, s.svSignatureId);
                if (owner == null || owner != user.getEmployeeId()) {
                    throw new UserException("cert.signatureBad");
                }
                if (dao.serve(conn, warningId, plan, user.getEmployeeId(), s.svSignatureId, agrees, comment,
                        s.refused, refusal, png, auditDao.now()) == 0) {
                    throw new UserException("cert.changed");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "WARNING_SERVE", "EMPLOYEE", w.getEmployeeId(),
                        "Warning #" + warningId + " " + w.getAssociateId() + " served (" + w.getKind() + " "
                        + w.getLevelCode() + "): " + (s.refused ? "worker refused to sign: " + refusal
                        : "worker signed, " + ("Y".equals(agrees) ? "agrees" : "does not agree"))
                        + ", SV signature #" + s.svSignatureId);
                return w.getName();
            }
        });
    }

    // ------------------------------------------------------------------ edit / delete before serving

    /**
     * May this user edit or delete the warning (owner, 2026-12-07: only while not served)?
     * HR / ADMIN: any; an SV: one they could serve (their shift or no shift), not from HR's file.
     */
    private static boolean mayChange(CurrentUser user, String svShift, Warning w) {
        if (!w.isToServe() || w.getEmployeeId() == user.getEmployeeId()) {
            return false;
        }
        if (user.isHr() || user.isAdmin()) {
            return true;
        }
        return user.isSv() && !w.isFromHr() && covers(user, svShift, w.getShiftCode());
    }

    /**
     * Edits a warning not served yet: kind (disciplinary / negligence; HR's stay attendance), date of
     * the incident, reason, plan. The level is worked out again as for a new warning (this one left out).
     */
    public String update(final CurrentUser user, final long warningId, final Request r) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<String>() {
            @Override
            public String run(Connection conn) throws SQLException {
                Warning w = dao.find(conn, warningId);
                if (w == null) {
                    throw new UserException("cert.changed");
                }
                if (!mayChange(user, user.isSv() ? svShift(conn, user) : null, w)) {
                    throw new UserException(w.isToServe() ? "warning.notAllowed" : "warning.servedNoChange");
                }
                String kind = w.isFromHr() ? w.getKind() : r.kind;
                if (!w.isFromHr() && (kind == null || !Warning.SV_KINDS.contains(kind))) {
                    throw new UserException("warning.pickKind");
                }
                if (r.incidentDate == null || r.incidentDate.isAfter(LocalDate.now(clock))) {
                    throw new UserException("warning.badDate");
                }
                String reason = text(r.reason, MAX_TEXT);
                String plan = text(r.plan, MAX_TEXT);
                if (reason == null) {
                    throw new UserException("warning.reasonRequired");
                }
                if (plan == null && !w.isFromHr()) {
                    throw new UserException("warning.planRequired");
                }
                certDao.lockEmployee(conn, w.getEmployeeId());
                int months = Settings.getInt(conn, Settings.WARNING_COUNT_MONTHS);
                List<String> kinds = Warning.ATTENDANCE.equals(kind) ? Collections.singletonList(Warning.ATTENDANCE)
                        : Arrays.asList(Warning.DISCIPLINARY, Warning.NEGLIGENCE);
                String level = Warning.nextLevel(dao.highestLevel(conn, w.getEmployeeId(), kinds,
                        r.incidentDate.minusMonths(months), warningId));
                if (dao.update(conn, warningId, kind, level, r.incidentDate, reason, plan) == 0) {
                    throw new UserException("cert.changed");
                }
                StringBuilder what = new StringBuilder();
                if (!kind.equals(w.getKind())) { what.append(", kind ").append(w.getKind()).append(" -> ").append(kind); }
                if (!level.equals(w.getLevelCode())) { what.append(", level ").append(w.getLevelCode()).append(" -> ").append(level); }
                if (!r.incidentDate.equals(w.getIncidentDate())) { what.append(", incident ").append(w.getIncidentDate()).append(" -> ").append(r.incidentDate); }
                if (!reason.equals(w.getReason())) { what.append(", reason was: ").append(w.getReason()); }
                if (plan != null && !plan.equals(w.getImprovementPlan())) { what.append(", plan changed"); }
                auditDao.log(conn, user.getEmployeeId(), null, "WARNING_UPDATE", "EMPLOYEE", w.getEmployeeId(),
                        "Warning #" + warningId + " " + w.getAssociateId() + " edited before serving"
                        + (what.length() == 0 ? " (no changes)" : what.toString()));
                return w.getName();
            }
        });
    }

    /** Deletes a warning not served yet; the audit log keeps what it said. */
    public String delete(final CurrentUser user, final long warningId) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<String>() {
            @Override
            public String run(Connection conn) throws SQLException {
                Warning w = dao.find(conn, warningId);
                if (w == null) {
                    throw new UserException("cert.changed");
                }
                if (!mayChange(user, user.isSv() ? svShift(conn, user) : null, w)) {
                    throw new UserException(w.isToServe() ? "warning.notAllowed" : "warning.servedNoChange");
                }
                if (dao.delete(conn, warningId) == 0) {
                    throw new UserException("cert.changed");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "WARNING_DELETE", "EMPLOYEE", w.getEmployeeId(),
                        "Warning #" + warningId + " " + w.getAssociateId() + " deleted before serving ("
                        + w.getKind() + " " + w.getLevelCode() + ", incident " + w.getIncidentDate()
                        + (w.isFromHr() ? ", from HR file" : "") + "): " + w.getReason());
                return w.getName();
            }
        });
    }

    // ------------------------------------------------------------------ cancel (HR / ADMIN)

    public String cancel(final CurrentUser user, final long warningId, final String note) throws SQLException {
        if (!mayCancel(user)) {
            throw new UserException("warning.notAllowed");
        }
        final String why = text(note, MAX_NOTE);
        if (why == null) {
            throw new UserException("warning.cancelNoteRequired");
        }
        return Tx.run(dataSource, new Tx.Work<String>() {
            @Override
            public String run(Connection conn) throws SQLException {
                Warning w = dao.find(conn, warningId);
                if (w == null || dao.cancel(conn, warningId, user.getEmployeeId(), why, auditDao.now()) == 0) {
                    throw new UserException("cert.changed");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "WARNING_CANCEL", "EMPLOYEE", w.getEmployeeId(),
                        "Warning #" + warningId + " " + w.getAssociateId() + " (" + w.getKind() + " " + w.getLevelCode()
                        + ", was " + w.getStatus() + ") cancelled: " + why);
                return w.getName();
            }
        });
    }

    // ------------------------------------------------------------------ reading

    /** The warnings this user may see, with what they may do on each. */
    public List<Warning> list(CurrentUser user) throws SQLException {
        if (!maySee(user)) {
            throw new UserException("warning.notAllowed");
        }
        try (Connection conn = dataSource.getConnection()) {
            String mine = user.isSv() ? svShift(conn, user) : null;
            List<Warning> out = new ArrayList<Warning>();
            for (Warning w : dao.all(conn, null)) {
                if (w.getEmployeeId() != user.getEmployeeId() && covers(user, mine, w.getShiftCode())) {
                    prepare(user, w, mine);
                    out.add(w);
                }
            }
            return out;
        }
    }

    /** One warning, if this user may see it. */
    public Warning find(CurrentUser user, long warningId) throws SQLException {
        if (!maySee(user)) {
            throw new UserException("warning.notAllowed");
        }
        try (Connection conn = dataSource.getConnection()) {
            Warning w = dao.find(conn, warningId);
            String mine = user.isSv() ? svShift(conn, user) : null;
            if (w == null || w.getEmployeeId() == user.getEmployeeId() || !covers(user, mine, w.getShiftCode())) {
                throw new UserException("error.notFound.text");
            }
            prepare(user, w, mine);
            if (w.isToServe()) {
                w.setOlderToServeId(dao.olderToServe(conn, w.getEmployeeId(), warningId));
                w.setCanServe(w.isCanServe() && w.getOlderToServeId() == null);
            }
            return w;
        }
    }

    /** The person's other warnings (shown beside the form and on the warning), newest first. */
    public List<Warning> history(CurrentUser user, long employeeId) throws SQLException {
        if (!maySee(user) || employeeId == user.getEmployeeId()) {
            return Collections.emptyList();
        }
        try (Connection conn = dataSource.getConnection()) {
            UserRow w = employeeDao.findUser(conn, employeeId);
            if (w == null || !covers(user, user.isSv() ? svShift(conn, user) : null, w.getShiftCode())) {
                return Collections.emptyList();
            }
            return dao.all(conn, employeeId);
        }
    }

    /** The worker's signature picture, if this user may see the warning. */
    public byte[] workerSignature(CurrentUser user, long warningId) throws SQLException {
        find(user, warningId);
        try (Connection conn = dataSource.getConnection()) {
            return dao.workerSignature(conn, warningId);
        }
    }

    /** How many warnings wait for this SV to serve them (home page). */
    public int toServeCount(CurrentUser user) throws SQLException {
        if (!user.isSv()) {
            return 0;
        }
        int n = 0;
        for (Warning w : list(user)) {
            n += w.isToServe() ? 1 : 0;
        }
        return n;
    }

    private void prepare(CurrentUser user, Warning w, String svShift) {
        w.setCanChange(mayChange(user, svShift, w));
        w.setCanServe(w.isToServe() && user.isSv());
        w.setCanCancel(!w.isCancelled() && mayCancel(user));
        w.setDaysWaiting(w.isToServe() ? Math.max(0, ChronoUnit.DAYS.between(
                LocalDate.parse(w.getCreatedAt().substring(0, 10)), LocalDate.now(clock))) : 0);
    }

    // ------------------------------------------------------------------ list: filters, sorting, batches

    public static final List<String> SORT_KEYS = Collections.unmodifiableList(
            Arrays.asList("date", "employee", "kind", "level", "status"));
    public static final String DEFAULT_SORT = "date";

    /** Filters, sorts (default newest incident first) and cuts one batch of the list. */
    public static Page<Warning> page(List<Warning> all, String text, String kind, String status,
                                     PageRequest request) {
        String q = ApprovalList.plain(text);
        List<Warning> rows = new ArrayList<Warning>();
        for (Warning w : all) {
            if (!q.isEmpty() && !ApprovalList.plain(w.getAssociateId() + " " + w.getName() + " " + w.getReason())
                    .contains(q)) {
                continue;
            }
            if (kind != null && !kind.isEmpty() && !kind.equals(w.getKind())) {
                continue;
            }
            if (status != null && !status.isEmpty() && !status.equals(w.getStatus())) {
                continue;
            }
            rows.add(w);
        }
        Comparator<Warning> order;
        switch (request.getSort() == null ? DEFAULT_SORT : request.getSort()) {
            case "employee": order = Comparator.comparing((Warning w) -> ApprovalList.plain(w.getName())); break;
            case "kind": order = Comparator.comparing(Warning::getKind); break;
            case "level": order = Comparator.comparingInt((Warning w) -> Warning.LEVELS.indexOf(w.getLevelCode())); break;
            case "status": order = Comparator.comparingInt((Warning w) -> Warning.STATUSES.indexOf(w.getStatus())); break;
            default: order = Comparator.comparing(Warning::getIncidentDate);
        }
        if (!request.isAscending()) {
            order = order.reversed();
        }
        order = order.thenComparing(Comparator.comparingLong(Warning::getWarningId).reversed());
        rows.sort(order);
        PageRequest within = request.within(rows.size());
        int from = Math.min(within.getOffset(), rows.size());
        int to = Math.min(from + within.getSize(), rows.size());
        return new Page<Warning>(new ArrayList<Warning>(rows.subList(from, to)), rows.size(), within);
    }

    // ------------------------------------------------------------------ helpers

    /** Trimmed text cut to max characters; null when blank. */
    static String text(String s, int max) {
        if (s == null || s.trim().isEmpty()) {
            return null;
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    /** The person picked from the list, else an exact employee ID typed. */
    private UserRow person(Connection conn, Long pickId, String typed) throws SQLException {
        if (pickId != null) {
            return employeeDao.findUser(conn, pickId);
        }
        if (typed == null || typed.trim().isEmpty()) {
            return null;
        }
        String t = typed.trim();
        int dot = t.indexOf('·');
        String idPart = dot > 0 ? t.substring(0, dot).trim() : t;
        EmployeeDao.Account account = employeeDao.findAccountByAssociateId(conn, AssociateIds.normalize(idPart));
        return account == null ? null : employeeDao.findUser(conn, account.employeeId);
    }
}
