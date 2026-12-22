package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.CertificationDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.HireDao;
import com.ajinusa.aspire.dao.LeaderDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.HireFollowup;
import com.ajinusa.aspire.model.HireTraining;
import com.ajinusa.aspire.model.LineLeaders;
import com.ajinusa.aspire.model.NewHire;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.UserException;

/**
 * New hires (owner, 2026-12-05).
 *
 *  - The list = ACTIVE operators and team leaders hired within NEW_EMPLOYEE_DAYS (90), plus anyone
 *    hired up to 30 days before that whose follow-ups are not all done (so a late 90-day one
 *    does not vanish).
 *  - Follow-ups on day 30, 60 and 90, open from 7 days before, overdue 7 days after. Two parts,
 *    each written once with a comment, a rating and the writer's signature:
 *      the SUPERVISOR's (since 2026-12-07, owner: the AREA supervisor of a line + shift where the
 *      person was marked present in the last 30 days; was any SV of their shift), and
 *      a TEAM LEADER's: one who led a line + shift where the person was marked present on a
 *      roster in the last RECENT_DAYS days ("worked with them recently").
 *  - Who sees: TL and SV their own shift's new hires (and people with no shift); Training
 *    Manager, HR and ADMIN everyone. QUALITY does not.
 *  - Training sessions (date, topic, trainer, attendees, PDFs: attendance list, test results):
 *    recorded by the Training Manager, HR or ADMIN; everyone who sees new hires may read them.
 *  - Audited NEWHIRE_FOLLOWUP, HIRE_TRAINING_ADD / _UPDATE / _ATTENDEE / _FILE.
 */
public class HireService {

    /** "Worked with them recently" = in the last this many days. */
    public static final int RECENT_DAYS = 30;
    /** Hires shown this many days past the probation while a follow-up is not done. */
    static final int LATE_DAYS = 30;
    /** PDFs at most this big. */
    public static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    static final int MAX_COMMENT = 2000;

    private final DataSource dataSource;
    private final Clock clock;
    private final HireDao dao = new HireDao();
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final CertificationDao certDao = new CertificationDao();
    private final AuditDao auditDao;

    public HireService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public HireService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
        this.auditDao = new AuditDao(clock);
    }

    // ------------------------------------------------------------------ who may do what

    public static boolean maySee(CurrentUser u) {
        return u.isTl() || u.isSv() || u.isTraining() || u.isHr() || u.isAdmin();
    }

    public static boolean mayRecordSessions(CurrentUser u) {
        return u.isTraining() || u.isHr() || u.isAdmin();
    }

    private String myShift(Connection conn, CurrentUser user) throws SQLException {
        UserRow me = employeeDao.findUser(conn, user.getEmployeeId());
        return me == null ? null : me.getShiftCode();
    }

    /** TL / SV: people of their own shift (or with no shift); the others: everyone. */
    private static boolean covers(CurrentUser user, String myShift, String workerShift) {
        if (user.isTraining() || user.isHr() || user.isAdmin()) {
            return true;
        }
        return (user.isTl() || user.isSv())
                && (myShift == null || workerShift == null || myShift.equals(workerShift));
    }

    // ------------------------------------------------------------------ the list

    /** New hires this user may see, newest first, follow-up states for today. */
    public List<NewHire> list(CurrentUser user) throws SQLException {
        if (!maySee(user)) {
            throw new UserException("hire.notAllowed");
        }
        LocalDate today = LocalDate.now(clock);
        try (Connection conn = dataSource.getConnection()) {
            int days = Settings.getInt(conn, Settings.NEW_EMPLOYEE_DAYS);
            String mine = myShift(conn, user);
            List<NewHire> all = dao.hires(conn, today.minusDays(days + LATE_DAYS));
            dao.loadFollowups(conn, all);
            Map<Long, Integer> sessions = dao.sessionCounts(conn);
            List<NewHire> out = new ArrayList<NewHire>();
            for (NewHire h : all) {
                h.markDates(today);
                // Owner, 2026-12-21: only AM Assembly or PM Assembly hires (the departments the ADP
                // import reads as day / night shift; case and extra spaces ignored).
                if (AdpEmployeeParser.shiftFromDepartment(h.getDepartment()) == null) {
                    continue;
                }
                if (h.getEmployeeId() == user.getEmployeeId() || !covers(user, mine, h.getShiftCode())
                        || (h.getDaysSince() > days && !h.isOpen())) {
                    continue;
                }
                Integer n = sessions.get(h.getEmployeeId());
                h.setSessions(n == null ? 0 : n);
                out.add(h);
            }
            return out;
        }
    }

    /** Follow-ups due or overdue that this TL / SV may write (home page). */
    public int dueForMe(CurrentUser user) throws SQLException {
        return dueList(user).size();
    }

    /** One follow-up part this TL / SV may write now (home card and pop-up, owner 2026-12-07). */
    public static final class Due {
        private final NewHire hire;
        private final HireFollowup followup;

        Due(NewHire hire, HireFollowup followup) {
            this.hire = hire;
            this.followup = followup;
        }

        public NewHire getHire() { return hire; }
        public HireFollowup getFollowup() { return followup; }
        public long getEmployeeId() { return hire.getEmployeeId(); }
        public int getMilestone() { return followup.getMilestone(); }
        public boolean isOverdue() { return followup.isOverdue(); }
        /** Form field suffix: "<employee>_<milestone>". */
        public String getKey() { return hire.getEmployeeId() + "_" + followup.getMilestone(); }
    }

    /**
     * The follow-up parts this TL / SV may write now (due or overdue, same rules as the
     * person's page: an SV the supervisor part, a TL the team leader part of people they
     * worked with). Overdue first, then oldest due date, then name.
     */
    public List<Due> dueList(CurrentUser user) throws SQLException {
        List<Due> out = new ArrayList<Due>();
        if (!(user.isTl() || user.isSv())) {
            return out;
        }
        for (NewHire h : list(user)) {
            if (h.getDueCount() == 0) {
                continue;
            }
            NewHire full = page(user, h.getEmployeeId()).getHire();
            for (HireFollowup f : full.getFollowups()) {
                if (f.isCanWriteSv() || f.isCanWriteTl()) {
                    out.add(new Due(full, f));
                }
            }
        }
        out.sort(java.util.Comparator.comparing((Due d) -> !d.isOverdue())
                .thenComparing(d -> d.getFollowup().getDueDate(), java.util.Comparator.nullsLast(java.util.Comparator.<LocalDate>naturalOrder()))
                .thenComparing(d -> d.getHire().getName().toLowerCase(java.util.Locale.ROOT)));
        return out;
    }

    /** One filled row of the home pop-up. */
    public static final class Entry {
        final long employeeId;
        final int milestone;
        final String rating;
        final String comment;

        public Entry(long employeeId, int milestone, String rating, String comment) {
            this.employeeId = employeeId;
            this.milestone = milestone;
            this.rating = rating;
            this.comment = comment;
        }
    }

    /** What writeMany did: names saved, and "name (30-day)" of those not saved. */
    public static final class ManyResult {
        private final List<String> saved = new ArrayList<String>();
        private final List<String> failed = new ArrayList<String>();

        public List<String> getSaved() { return saved; }
        public List<String> getFailed() { return failed; }
    }

    /**
     * Home pop-up (owner, 2026-12-07): writes several follow-up parts with ONE signature. Rows
     * with neither a rating nor a comment are left for later; a row with only one of them is
     * refused before anything is saved (hire.bulkRowIncomplete). Each row is then saved on its
     * own (writeFollowup: same checks, guarded, audited); rows that fail are listed.
     */
    public ManyResult writeMany(CurrentUser user, List<Entry> entries, Long signatureId, java.util.function.Function<Long, String> nameOf)
            throws SQLException {
        List<Entry> filled = new ArrayList<Entry>();
        for (Entry e : entries) {
            boolean hasRating = e.rating != null && !e.rating.trim().isEmpty();
            boolean hasComment = WarningService.text(e.comment, MAX_COMMENT) != null;
            if (hasRating != hasComment) {
                throw new UserException("hire.bulkRowIncomplete", nameOf.apply(e.employeeId));
            }
            if (hasRating) {
                filled.add(e);
            }
        }
        if (filled.isEmpty()) {
            throw new UserException("hire.bulkNothing");
        }
        if (signatureId == null) {
            throw new UserException("cert.signRequired");
        }
        ManyResult r = new ManyResult();
        for (Entry e : filled) {
            try {
                r.saved.add(writeFollowup(user, e.employeeId, e.milestone, user.isSv(), e.comment, e.rating, signatureId));
            } catch (UserException ex) {
                r.failed.add(nameOf.apply(e.employeeId) + " (" + e.milestone + ")");
            }
        }
        return r;
    }

    // ------------------------------------------------------------------ one person

    /** What the person's page shows. */
    public static final class HirePage {
        private final NewHire hire;
        private final List<NewHire.RecentWork> recentWork;
        private final List<HireTraining> sessions;
        private final List<String> teamLeaders;
        private final List<String> supervisors;

        HirePage(NewHire hire, List<NewHire.RecentWork> recentWork, List<HireTraining> sessions, List<String> teamLeaders,
                 List<String> supervisors) {
            this.hire = hire;
            this.recentWork = recentWork;
            this.sessions = sessions;
            this.teamLeaders = teamLeaders;
            this.supervisors = supervisors;
        }

        /** Supervisors who may write the SV part (area SV of a line they worked on recently). */
        public List<String> getSupervisors() { return supervisors; }
        public String getSupervisorsText() { return String.join(", ", supervisors); }

        public NewHire getHire() { return hire; }
        public List<NewHire.RecentWork> getRecentWork() { return recentWork; }
        public List<HireTraining> getSessions() { return sessions; }
        /** Team leaders who may write the TL part (worked with them recently). */
        public List<String> getTeamLeaders() { return teamLeaders; }
        public String getTeamLeadersText() { return String.join(", ", teamLeaders); }
    }

    public HirePage page(CurrentUser user, long employeeId) throws SQLException {
        if (!maySee(user)) {
            throw new UserException("hire.notAllowed");
        }
        try (Connection conn = dataSource.getConnection()) {
            return page(conn, user, employeeId);
        }
    }

    private HirePage page(Connection conn, CurrentUser user, long employeeId) throws SQLException {
        LocalDate today = LocalDate.now(clock);
        NewHire h = dao.hire(conn, employeeId);
        if (h == null || h.getEmployeeId() == user.getEmployeeId() || !covers(user, myShift(conn, user), h.getShiftCode())) {
            throw new UserException("error.notFound.text");
        }
        List<NewHire> one = new ArrayList<NewHire>();
        one.add(h);
        dao.loadFollowups(conn, one);
        h.markDates(today);
        List<NewHire.RecentWork> work = dao.recentWork(conn, employeeId, today.minusDays(RECENT_DAYS), today);
        LineLeaders leaders = new LeaderDao().load(conn);
        Map<Long, String> tls = new LinkedHashMap<Long, String>();
        // Supervisor part (owner, 2026-12-07: "only those directly linked to that SV"): the area
        // supervisor of a line + shift where the person was marked present in the last 30 days,
        // like the team leader part (was: any SV of the person's shift).
        Map<Long, String> svs = new LinkedHashMap<Long, String>();
        for (NewHire.RecentWork w : work) {
            LineLeaders.Leader l = leaders.effective(w.getLineId(), w.getShiftCode());
            if (l != null) {
                w.setTeamLeaderId(l.getEmployeeId());
                w.setTeamLeaderName(l.getName());
                tls.put(l.getEmployeeId(), l.getName());
            }
            LineLeaders.Supervisor s = leaders.supervisor(w.getLineId(), w.getShiftCode());
            if (s != null && s.isValid()) {
                svs.put(s.getEmployeeId(), s.getName());
            }
        }
        boolean active = isActive(conn, employeeId);
        for (HireFollowup f : h.getFollowups()) {
            boolean open = active && f.isOpen() && !f.isDone();
            f.setCanWriteSv(open && user.isSv() && !f.getSv().isDone() && svs.containsKey(user.getEmployeeId()));
            f.setCanWriteTl(open && user.isTl() && !f.getTl().isDone() && tls.containsKey(user.getEmployeeId()));
        }
        Integer n = dao.sessionCounts(conn).get(employeeId);
        h.setSessions(n == null ? 0 : n);
        return new HirePage(h, work, dao.sessionsOf(conn, employeeId), new ArrayList<String>(tls.values()),
                new ArrayList<String>(svs.values()));
    }

    private boolean isActive(Connection conn, long employeeId) throws SQLException {
        UserRow u = employeeDao.findUser(conn, employeeId);
        return u != null && u.isActive();
    }

    // ------------------------------------------------------------------ follow-ups

    /** Writes the SV's or the TL's part of one follow-up (comment, rating, own signature). */
    public String writeFollowup(final CurrentUser user, final long employeeId, final int milestone, final boolean asSv,
                                final String comment, final String rating, final Long signatureId) throws SQLException {
        if (!HireFollowup.MILESTONES.contains(milestone) || (asSv ? !user.isSv() : !user.isTl())) {
            throw new UserException("hire.notAllowed");
        }
        final String text = WarningService.text(comment, MAX_COMMENT);
        if (text == null) {
            throw new UserException("hire.commentRequired");
        }
        if (rating == null || !HireFollowup.RATINGS.contains(rating)) {
            throw new UserException("hire.pickRating");
        }
        return Tx.run(dataSource, new Tx.Work<String>() {
            @Override
            public String run(Connection conn) throws SQLException {
                certDao.lockEmployee(conn, employeeId);
                HirePage p = page(conn, user, employeeId);
                HireFollowup f = null;
                for (HireFollowup x : p.getHire().getFollowups()) {
                    f = x.getMilestone() == milestone ? x : f;
                }
                if (f == null || f.isDone() || (asSv ? f.getSv().isDone() : f.getTl().isDone())) {
                    throw new UserException("cert.changed");
                }
                if (!f.isOpen()) {
                    throw new UserException("hire.notOpenYet", f.getDueDate().minusDays(HireFollowup.OPEN_DAYS_BEFORE).toString());
                }
                if (!(asSv ? f.isCanWriteSv() : f.isCanWriteTl())) {
                    throw new UserException(asSv ? "hire.notYourSv" : "hire.notWorkedWith");
                }
                if (signatureId == null) {
                    throw new UserException("cert.signRequired");
                }
                Long owner = certDao.signatureOwner(conn, signatureId);
                if (owner == null || owner != user.getEmployeeId()) {
                    throw new UserException("cert.signatureBad");
                }
                if (dao.writePart(conn, employeeId, milestone, asSv, user.getEmployeeId(), text, rating, signatureId,
                        auditDao.now()) == 0) {
                    throw new UserException("cert.changed");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "NEWHIRE_FOLLOWUP", "EMPLOYEE", employeeId,
                        milestone + "-day follow-up of " + p.getHire().getAssociateId() + ": " + (asSv ? "supervisor" : "team leader")
                        + " part, " + rating + ", signature #" + signatureId);
                return p.getHire().getName();
            }
        });
    }

    // ------------------------------------------------------------------ training sessions

    public List<HireTraining> sessions(CurrentUser user) throws SQLException {
        if (!maySee(user)) {
            throw new UserException("hire.notAllowed");
        }
        try (Connection conn = dataSource.getConnection()) {
            List<HireTraining> all = dao.sessions(conn);
            Map<Long, List<String>> kinds = dao.fileKinds(conn);
            for (HireTraining t : all) {
                List<String> k = kinds.get(t.getSessionId());
                if (k != null) {
                    for (String kind : k) {
                        t.getFiles().add(new HireTraining.File(0, kind, "", 0, null, null));
                    }
                }
            }
            return all;
        }
    }

    /** The training sessions each of these people attended (New hires report, 2026-12-07). */
    public Map<Long, List<HireTraining>> sessionsOf(CurrentUser user, List<NewHire> people) throws SQLException {
        if (!maySee(user)) {
            throw new UserException("hire.notAllowed");
        }
        Map<Long, List<HireTraining>> out = new java.util.HashMap<Long, List<HireTraining>>();
        try (Connection conn = dataSource.getConnection()) {
            for (NewHire h : people) {
                out.put(h.getEmployeeId(), dao.sessionsOf(conn, h.getEmployeeId()));
            }
        }
        return out;
    }

    public HireTraining session(CurrentUser user, long sessionId) throws SQLException {
        if (!maySee(user)) {
            throw new UserException("hire.notAllowed");
        }
        try (Connection conn = dataSource.getConnection()) {
            HireTraining t = dao.session(conn, sessionId);
            if (t == null) {
                throw new UserException("error.notFound.text");
            }
            return t;
        }
    }

    /** What the session form sends. id null = new. */
    public static final class SessionForm {
        public Long id;
        public LocalDate heldOn;
        public String topic;
        public String trainer;
        public String note;
        public boolean active = true;
        /** New session: the people ticked on the form. */
        public List<Long> attendees = new ArrayList<Long>();
    }

    public long saveSession(final CurrentUser user, final SessionForm f) throws SQLException {
        if (!mayRecordSessions(user)) {
            throw new UserException("hire.notAllowed");
        }
        final String topic = WarningService.text(f.topic, 200);
        if (topic == null) {
            throw new UserException("hire.topicRequired");
        }
        if (f.heldOn == null) {
            throw new UserException("hire.badDate");
        }
        final String trainer = WarningService.text(f.trainer, 100);
        final String note = WarningService.text(f.note, 1000);
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                long id;
                if (f.id == null) {
                    id = dao.insertSession(conn, f.heldOn, topic, trainer, note, user.getEmployeeId(), auditDao.now());
                    int added = 0;
                    for (Long e : f.attendees) {
                        if (e != null && isActive(conn, e) && dao.addAttendee(conn, id, e)) {
                            added++;
                        }
                    }
                    auditDao.log(conn, user.getEmployeeId(), null, "HIRE_TRAINING_ADD", "HIRE_TRAINING", id,
                            "New-hire training #" + id + " \"" + topic + "\" on " + f.heldOn + ", " + added + " attendees");
                } else {
                    id = f.id;
                    if (dao.updateSession(conn, id, f.heldOn, topic, trainer, note, f.active) == 0) {
                        throw new UserException("error.notFound.text");
                    }
                    auditDao.log(conn, user.getEmployeeId(), null, "HIRE_TRAINING_UPDATE", "HIRE_TRAINING", id,
                            "New-hire training #" + id + " \"" + topic + "\" on " + f.heldOn + (f.active ? "" : ", cancelled"));
                }
                return id;
            }
        });
    }

    /** Adds people to a session. Returns how many were added (already there = skipped). */
    public int addAttendees(final CurrentUser user, final long sessionId, final List<Long> employeeIds) throws SQLException {
        if (!mayRecordSessions(user)) {
            throw new UserException("hire.notAllowed");
        }
        if (employeeIds.isEmpty()) {
            throw new UserException("hire.pickPeople");
        }
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                if (dao.session(conn, sessionId) == null) {
                    throw new UserException("error.notFound.text");
                }
                int added = 0;
                StringBuilder ids = new StringBuilder();
                for (Long e : employeeIds) {
                    UserRow u = e == null ? null : employeeDao.findUser(conn, e);
                    if (u != null && u.isActive() && dao.addAttendee(conn, sessionId, e)) {
                        added++;
                        ids.append(ids.length() == 0 ? "" : ", ").append(u.getAssociateId());
                    }
                }
                if (added > 0) {
                    auditDao.log(conn, user.getEmployeeId(), null, "HIRE_TRAINING_ATTENDEE", "HIRE_TRAINING", sessionId,
                            "Added to new-hire training #" + sessionId + ": " + ids);
                }
                return added;
            }
        });
    }

    public void removeAttendee(final CurrentUser user, final long sessionId, final long employeeId) throws SQLException {
        if (!mayRecordSessions(user)) {
            throw new UserException("hire.notAllowed");
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                if (!dao.removeAttendee(conn, sessionId, employeeId)) {
                    throw new UserException("cert.changed");
                }
                UserRow u = employeeDao.findUser(conn, employeeId);
                auditDao.log(conn, user.getEmployeeId(), null, "HIRE_TRAINING_ATTENDEE", "HIRE_TRAINING", sessionId,
                        "Taken off new-hire training #" + sessionId + ": " + (u == null ? employeeId : u.getAssociateId()));
                return null;
            }
        });
    }

    /** True if the bytes are a PDF file ("%PDF-" at the start). */
    public static boolean isPdf(byte[] b) {
        return b != null && b.length > 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-';
    }

    /** Attaches a PDF (attendance list, test results or other). */
    public long addFile(final CurrentUser user, final long sessionId, final String kind, final String fileName,
                        final byte[] content) throws SQLException {
        if (!mayRecordSessions(user)) {
            throw new UserException("hire.notAllowed");
        }
        if (kind == null || !HireTraining.FILE_KINDS.contains(kind)) {
            throw new UserException("hire.pickFileKind");
        }
        if (content == null || content.length == 0) {
            throw new UserException("import.chooseFile");
        }
        if (content.length > MAX_FILE_BYTES) {
            throw new UserException("hire.fileTooBig");
        }
        if (!isPdf(content)) {
            throw new UserException("hire.notPdf");
        }
        String n = fileName == null ? "" : fileName;
        n = n.substring(Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\')) + 1).trim();
        if (n.isEmpty()) {
            n = "file.pdf";
        }
        final String name = n.length() > 200 ? n.substring(n.length() - 200) : n;
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                if (dao.session(conn, sessionId) == null) {
                    throw new UserException("error.notFound.text");
                }
                long id = dao.insertFile(conn, sessionId, kind, name, content, user.getEmployeeId(), auditDao.now());
                auditDao.log(conn, user.getEmployeeId(), null, "HIRE_TRAINING_FILE", "HIRE_TRAINING", sessionId,
                        "New-hire training #" + sessionId + ": attached " + kind + " \"" + name + "\" (" + content.length + " bytes)");
                return id;
            }
        });
    }

    public void removeFile(final CurrentUser user, final long sessionId, final long fileId) throws SQLException {
        if (!mayRecordSessions(user)) {
            throw new UserException("hire.notAllowed");
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                String name = dao.removeFile(conn, sessionId, fileId);
                if (name == null) {
                    throw new UserException("cert.changed");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "HIRE_TRAINING_FILE", "HIRE_TRAINING", sessionId,
                        "New-hire training #" + sessionId + ": removed \"" + name + "\" (kept, hidden)");
                return null;
            }
        });
    }

    /** A PDF's name and bytes, for someone who may see new hires; null = none. */
    public Object[] file(CurrentUser user, long fileId) throws SQLException {
        if (!maySee(user)) {
            throw new UserException("hire.notAllowed");
        }
        try (Connection conn = dataSource.getConnection()) {
            return dao.fileContent(conn, fileId);
        }
    }
}
