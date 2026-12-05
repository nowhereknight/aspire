package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.CertificationDao;
import com.ajinusa.aspire.dao.EvaluationDao;
import com.ajinusa.aspire.dao.RosterDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.Questionnaire;
import com.ajinusa.aspire.model.RefOption;
import com.ajinusa.aspire.model.RosterDay;
import com.ajinusa.aspire.model.RosterEntry;
import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.util.UserException;

/**
 * End-of-shift questionnaires for NEW employees (owner, 2026-11-24).
 *
 * Who: everyone on the roster (not marked absent; lunch cover included) who was hired
 * within NEW_EMPLOYEE_DAYS of the work date AND is not yet qualified (U/O, not expired)
 * on a section they worked: one questionnaire per person per section per roster.
 *
 *  - FIRST (no earlier questionnaire for that person on that section): Quality, Safety,
 *    Cycle time, Follows standard work rated GOOD / OK / NEEDS_WORK, the TL's ILUO
 *    grade, a comment. The grade is recorded as a normal PENDING assessment for the SV
 *    (CertificationService rules: scope, one PENDING ...; per section, no station checks), unless
 *    one is already waiting.
 *  - FOLLOWUP: the current level (active certification, else the last questionnaire),
 *    the same four ratings (owner, 2026-11-30: every assessment is rated) and "move up
 *    to the next level, or stay?". MOVE_UP records a PENDING assessment at the next
 *    level, with those ratings; not possible while one is already waiting for approval.
 *
 * Answered by the TL/SV who manages the section, by the end of the shift. They no
 * longer hold up confirming the roster (owner, 2026-11-30: rosters are confirmed in
 * the first 30 minutes); open ones stay flagged on the roster.
 */
public class EvaluationService {

    public static final String FIRST = "FIRST";
    public static final String FOLLOWUP = "FOLLOWUP";
    /** Same values and items as every assessment (CertificationService). */
    public static final List<String> RATINGS = CertificationService.RATINGS;
    public static final List<String> ITEMS = CertificationService.ITEMS;

    private final DataSource dataSource;
    private final Clock clock;
    private final AuditDao auditDao;
    private final EvaluationDao dao = new EvaluationDao();
    private final RosterDao rosterDao = new RosterDao();
    private final StructureDao structureDao = new StructureDao();
    private final CertificationDao certDao = new CertificationDao();

    public EvaluationService(DataSource dataSource) {
        this(dataSource, com.ajinusa.aspire.util.AppClock.INSTANCE); // real time (moved only by a tester on a dev server)
    }

    public EvaluationService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
        this.auditDao = new AuditDao(clock);
    }

    // ================================================================ reading

    /** The questionnaires of a roster (answered or not), by name then section. */
    public List<Questionnaire> forRoster(long rosterId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            RosterDay day = rosterDao.find(conn, rosterId);
            if (day == null) {
                throw new UserException("error.notFound.text");
            }
            return forRoster(conn, day);
        }
    }

    /** One questionnaire of a roster, or an error if this person/section does not need one. */
    public Questionnaire one(long rosterId, long employeeId, long sectionId) throws SQLException {
        for (Questionnaire q : forRoster(rosterId)) {
            if (q.getEmployeeId() == employeeId && q.getSection().getSectionId() == sectionId) {
                return q;
            }
        }
        throw new UserException("eval.notNeeded");
    }

    public List<RefOption> levels() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return certDao.levels(conn);
        }
    }

    /** How many questionnaires of this roster are still open. */
    int openCount(Connection conn, RosterDay day) throws SQLException {
        int n = 0;
        for (Questionnaire q : forRoster(conn, day)) {
            n += q.isAnswered() ? 0 : 1;
        }
        return n;
    }

    List<Questionnaire> forRoster(Connection conn, RosterDay day) throws SQLException {
        LocalDate date = day.getWorkDate();
        int newDays = Settings.getInt(conn, Settings.NEW_EMPLOYEE_DAYS);
        Map<Long, LocalDate> hired = dao.hireDates(conn, day.getRosterId());

        // Each person + section worked (not marked absent), in name order.
        Map<String, RosterEntry> pairs = new LinkedHashMap<String, RosterEntry>();
        Set<Long> sectionIds = new LinkedHashSet<Long>();
        for (RosterEntry e : rosterDao.entries(conn, day.getRosterId())) {
            LocalDate hire = hired.get(e.getEmployeeId());
            boolean isNew = hire != null && !hire.isAfter(date) && ChronoUnit.DAYS.between(hire, date) <= newDays;
            if (!e.isAbsent() && isNew) {
                pairs.putIfAbsent(e.getEmployeeId() + ":" + e.getSectionId(), e);
                sectionIds.add(e.getSectionId());
            }
        }
        if (pairs.isEmpty()) {
            return new ArrayList<Questionnaire>();
        }

        Map<String, String> activeLevel = new HashMap<String, String>();
        Map<String, Boolean> qualified = new HashMap<String, Boolean>();
        for (RosterDao.ActiveCert c : rosterDao.activeCerts(conn, sectionIds)) {
            boolean expired = c.expiresOn != null && c.expiresOn.isBefore(date);
            if (!expired) {
                activeLevel.put(c.employeeId + ":" + c.sectionId, c.levelCode);
                qualified.put(c.employeeId + ":" + c.sectionId, c.qualified);
            }
        }
        Map<String, EvaluationDao.Answer> answered = dao.answered(conn, day.getRosterId());
        Map<String, String> earlier = dao.earlierLevels(conn, day.getRosterId());
        Map<String, String> pending = dao.pendingLevels(conn, day.getRosterId());
        List<RefOption> levels = certDao.levels(conn);

        List<Questionnaire> out = new ArrayList<Questionnaire>();
        Map<Long, SectionRow> sections = new HashMap<Long, SectionRow>();
        for (Map.Entry<String, RosterEntry> p : pairs.entrySet()) {
            String key = p.getKey();
            EvaluationDao.Answer a = answered.get(key);
            if (a == null && Boolean.TRUE.equals(qualified.get(key))) {
                continue; // already U/O: no questionnaire (an answered one stays listed)
            }
            RosterEntry e = p.getValue();
            SectionRow section = sections.get(e.getSectionId());
            if (section == null) {
                section = structureDao.findSection(conn, e.getSectionId());
                sections.put(e.getSectionId(), section);
            }
            boolean first = !earlier.containsKey(key);
            String current = first ? null : activeLevel.containsKey(key) ? activeLevel.get(key) : earlier.get(key);
            out.add(new Questionnaire(day.getRosterId(), e.getEmployeeId(), e.getAssociateId(), e.getName(), section,
                    first ? FIRST : FOLLOWUP, current, first ? null : next(levels, current), pending.get(key),
                    a == null ? null : a.evalId, a == null ? null : a.levelCode, a == null ? null : a.decision));
        }
        out.sort((x, y) -> {
            int c = x.getName().compareToIgnoreCase(y.getName());
            return c != 0 ? c : x.getSection().getName().compareToIgnoreCase(y.getSection().getName());
        });
        return out;
    }

    /** The level above (null at the top or if unknown). */
    private static String next(List<RefOption> levels, String code) {
        for (int i = 0; i < levels.size() - 1; i++) {
            if (levels.get(i).getCode().equals(code)) {
                return levels.get(i + 1).getCode();
            }
        }
        return null;
    }

    // ================================================================ answering

    /**
     * Answers a FIRST questionnaire: the four ratings, the ILUO grade (recorded as a
     * PENDING assessment unless one is already waiting) and a comment.
     *
     * @param ratings rating per item of ITEMS (GOOD / OK / NEEDS_WORK)
     */
    public void answerFirst(CurrentUser user, long rosterId, long employeeId, long sectionId, List<String> ratings,
                            String levelCode, String comment) throws SQLException {
        CertificationService.checkRatings(ratings);
        Questionnaire q = open(user, rosterId, employeeId, sectionId);
        if (!q.isFirst()) {
            throw new UserException("error.invalidInput");
        }
        String note = note(comment);
        Long certId = null;
        if (q.getPendingLevel() == null) {
            certId = new CertificationService(dataSource, clock).assess(user, employeeId, sectionId, levelCode,
                    ratings, assessmentNote(rosterId, note));
        } else if (!levelExists(levelCode)) {
            throw new UserException("cert.levelInvalid");
        }
        save(user, q, FIRST, levelCode, null, ratings.toArray(new String[0]), note, certId);
    }

    /**
     * Answers a FOLLOWUP questionnaire: the four ratings, and MOVE_UP (records a PENDING
     * assessment at the next level, with the ratings) or STAY.
     */
    public void answerFollowUp(CurrentUser user, long rosterId, long employeeId, long sectionId,
                               List<String> ratings, String decision, String comment) throws SQLException {
        CertificationService.checkRatings(ratings);
        if (!("MOVE_UP".equals(decision) || "STAY".equals(decision))) {
            throw new UserException("eval.decide");
        }
        Questionnaire q = open(user, rosterId, employeeId, sectionId);
        if (q.isFirst()) {
            throw new UserException("error.invalidInput");
        }
        String note = note(comment);
        Long certId = null;
        String level = q.getCurrentLevel();
        if ("MOVE_UP".equals(decision)) {
            if (q.getNextLevel() == null) {
                throw new UserException("error.invalidInput");
            }
            if (q.getPendingLevel() != null) {
                throw new UserException("eval.pendingWaiting", q.getPendingLevel());
            }
            certId = new CertificationService(dataSource, clock).assess(user, employeeId, sectionId,
                    q.getNextLevel(), ratings, assessmentNote(rosterId, note));
            level = q.getNextLevel();
        }
        save(user, q, FOLLOWUP, level, decision, ratings.toArray(new String[0]), note, certId);
    }

    /** The questionnaire, if it is still open and this person may answer it. */
    private Questionnaire open(CurrentUser user, long rosterId, long employeeId, long sectionId) throws SQLException {
        RosterDay day;
        try (Connection conn = dataSource.getConnection()) {
            day = rosterDao.find(conn, rosterId);
        }
        if (day == null) {
            throw new UserException("error.notFound.text");
        }
        Questionnaire q = one(rosterId, employeeId, sectionId);
        // Answered by the TL/SV who manages the section's line on that shift.
        if (!(user.isTl() || user.isSv())
                || !RosterService.canEditSection(user, q.getSection().getLineId(), day.getShiftCode())) {
            throw new UserException("eval.notAllowed");
        }
        if (q.isAnswered()) {
            throw new UserException("eval.alreadyAnswered");
        }
        return q;
    }

    private void save(final CurrentUser user, final Questionnaire q, final String kind, final String level,
                      final String decision, final String[] ratings, final String note, final Long certId)
            throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                if (dao.answered(conn, q.getRosterId()).containsKey(q.getEmployeeId() + ":"
                        + q.getSection().getSectionId())) {
                    throw new UserException("eval.alreadyAnswered");
                }
                long id = dao.insert(conn, q.getRosterId(), q.getEmployeeId(), q.getSection().getSectionId(), kind,
                        level, decision, ratings, note, certId, user.getEmployeeId(), auditDao.now());
                auditDao.log(conn, user.getEmployeeId(), null, "EVAL_ANSWER", "SHIFT_EVALUATION", id,
                        "Employee " + q.getAssociateId() + ", section " + q.getSection().getSectionCode() + ": "
                        + (FIRST.equals(kind) ? "first questionnaire, grade " + level
                        : decision + " (level " + level + ")") + ", ratings " + String.join("/", ratings)
                        + (certId == null ? "" : "; assessment " + certId + " pending approval"));
                return null;
            }
        });
    }

    private boolean levelExists(String code) throws SQLException {
        for (RefOption l : levels()) {
            if (l.getCode().equals(code)) {
                return true;
            }
        }
        return false;
    }

    private String assessmentNote(long rosterId, String comment) throws SQLException {
        RosterDay day;
        try (Connection conn = dataSource.getConnection()) {
            day = rosterDao.find(conn, rosterId);
        }
        String base = "End-of-shift questionnaire " + day.getWorkDate() + " " + day.getShiftCode();
        String text = comment == null ? base : base + ": " + comment;
        return text.length() > CertificationService.MAX_NOTE ? text.substring(0, CertificationService.MAX_NOTE) : text;
    }

    private static String note(String text) {
        String t = text == null ? "" : text.trim();
        if (t.length() > CertificationService.MAX_NOTE) {
            throw new UserException("cert.noteTooLong", CertificationService.MAX_NOTE);
        }
        return t.isEmpty() ? null : t;
    }
}
