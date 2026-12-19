package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.DiligenceDao;
import com.ajinusa.aspire.dao.LeaderDao;
import com.ajinusa.aspire.dao.RosterDao;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.LineLeaders;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.Questionnaire;
import com.ajinusa.aspire.model.Role;
import com.ajinusa.aspire.model.RosterDay;
import com.ajinusa.aspire.model.RosterEntry;
import com.ajinusa.aspire.model.RosterSection;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.util.LocalText;
import com.ajinusa.aspire.util.ShiftClock;
import com.ajinusa.aspire.util.UserException;

/**
 * TL/SV due-diligence report (Phase 9, owner 2026-12-03): what each team leader and
 * supervisor did on manpower over a period of work dates (default the last 30 days,
 * at most MAX_DAYS).
 *
 * Who sees whom: ADMIN everyone; an SV themselves and the TLs who lead a line + shift
 * in the SV's scope (their areas); a TL only themselves. Nobody else.
 *
 * A roster counts against the TLs and SVs who manage its lines on its shift TODAY
 * (the management matrix and areas keep no history; the screen says so). Only work
 * dates + shifts the plant worked count (a roster was confirmed or someone clocked in),
 * and only once the confirmation deadline has passed. A line marked "not running" that
 * day is not counted.
 *
 * Measures:
 *  - Rosters: on time (confirmed by the deadline), late, not confirmed.
 *  - Gaps, once the shift has ended, on the sections they manage (as on the roster
 *    screen): sections empty at some time, people present on a critical section who
 *    are not qualified (U/O, not expired), and a shared crew that was nowhere.
 *  - Edits and marks: edits after confirming (ROSTER_EDIT), of them clock-in
 *    attendance overridden, people marked absent by hand.
 *  - Training: questionnaires left open (shift ended), assessments recorded, signed
 *    as TL, approved and rejected, and the average days from assessment to approval.
 */
public class DiligenceService {

    /** Longest period on one report. */
    public static final int MAX_DAYS = 92;
    /** Default period: the last 30 days. */
    public static final int DEFAULT_DAYS = 30;

    private final DataSource dataSource;
    private final Clock clock;
    private final DiligenceDao dao = new DiligenceDao();
    private final RosterDao rosterDao = new RosterDao();
    private final StructureDao structureDao = new StructureDao();
    private final ShiftDao shiftDao = new ShiftDao();
    private final RosterService rosters;
    private final EvaluationService evaluations;

    public DiligenceService(DataSource dataSource) {
        this(dataSource, com.ajinusa.aspire.util.AppClock.INSTANCE);
    }

    public DiligenceService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
        this.rosters = new RosterService(dataSource, clock);
        this.evaluations = new EvaluationService(dataSource, clock);
    }

    /** May open the report at all: ADMIN, SV, TL. */
    public static boolean canOpen(CurrentUser user) {
        return user.isAdmin() || user.isSv() || user.isTl();
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Checks a period: from <= to, not after today, at most MAX_DAYS. */
    public static void checkPeriod(LocalDate from, LocalDate to, LocalDate today) {
        if (from.isAfter(to) || to.isAfter(today)) {
            throw new UserException("diligence.badPeriod");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
            throw new UserException("diligence.tooLong", MAX_DAYS);
        }
    }

    // ================================================================ results

    /** A roster confirmed late or not at all. */
    public static final class RosterItem {
        private final LocalDate date;
        private final String shiftCode;
        private final long lineId;
        private final String lineName;
        private final boolean late;
        private final String confirmedAtText;
        private final String confirmedByName;
        private final String dueText;

        RosterItem(LocalDate date, String shiftCode, long lineId, String lineName, boolean late,
                   String confirmedAtText, String confirmedByName, String dueText) {
            this.date = date;
            this.shiftCode = shiftCode;
            this.lineId = lineId;
            this.lineName = lineName;
            this.late = late;
            this.confirmedAtText = confirmedAtText;
            this.confirmedByName = confirmedByName;
            this.dueText = dueText;
        }

        public String getDateText() { return date.toString(); }
        public String getShiftCode() { return shiftCode; }
        public long getLineId() { return lineId; }
        public String getLineName() { return lineName; }
        /** true = confirmed late; false = not confirmed. */
        public boolean isLate() { return late; }
        /** "2026-12-01 07:12" (blank if not confirmed). */
        public String getConfirmedAtText() { return confirmedAtText; }
        /** Clock time of the confirmed time ("07:12"), for AM/PM on screen. */
        public String getConfirmedTimeText() { return confirmedAtText.length() >= 16 ? confirmedAtText.substring(11, 16) : ""; }
        public String getConfirmedDateText() { return confirmedAtText.length() >= 10 ? confirmedAtText.substring(0, 10) : ""; }
        public String getConfirmedByName() { return confirmedByName; }
        /** "07:00": when it was due. */
        public String getDueText() { return dueText; }
    }

    /** An empty section, an unqualified person on a critical section, or an idle shared crew. */
    public static final class GapItem {
        public static final String EMPTY = "EMPTY";
        public static final String UNQUALIFIED = "UNQUALIFIED";
        public static final String IDLE = "IDLE";
        /** No forklift driver present at some time (owner, 2026-12-10); sectionLabel = the driver's line. */
        public static final String DRIVER = "DRIVER";

        private final LocalDate date;
        private final String shiftCode;
        private final long lineId;
        private final String lineName;
        private final String kind;
        private final String sectionLabel;
        private final List<RosterSection.Shortage> times;
        private final String associateId;
        private final String personName;
        private final boolean needsSupervision;

        GapItem(LocalDate date, String shiftCode, long lineId, String lineName, String kind, String sectionLabel,
                List<RosterSection.Shortage> times, String associateId, String personName, boolean needsSupervision) {
            this.date = date;
            this.shiftCode = shiftCode;
            this.lineId = lineId;
            this.lineName = lineName;
            this.kind = kind;
            this.sectionLabel = sectionLabel;
            this.times = times;
            this.associateId = associateId;
            this.personName = personName;
            this.needsSupervision = needsSupervision;
        }

        public String getDateText() { return date.toString(); }
        public String getShiftCode() { return shiftCode; }
        public long getLineId() { return lineId; }
        public String getLineName() { return lineName; }
        public String getKind() { return kind; }
        public boolean isEmptySpot() { return EMPTY.equals(kind); }
        public boolean isUnqualified() { return UNQUALIFIED.equals(kind); }
        public boolean isIdle() { return IDLE.equals(kind); }
        public boolean isDriver() { return DRIVER.equals(kind); }
        public String getSectionLabel() { return sectionLabel; }
        /** EMPTY: when the section was empty. */
        public List<RosterSection.Shortage> getTimes() { return times; }
        public String getAssociateId() { return associateId; }
        public String getPersonName() { return personName; }
        /** UNQUALIFIED: L ("needs supervision") rather than not certified. */
        public boolean isNeedsSupervision() { return needsSupervision; }
    }

    /** An edit after confirming, or a clock-in overridden. */
    public static final class EditItem {
        private final LocalDateTime at;
        private final String details;
        private final boolean punchOverride;

        EditItem(LocalDateTime at, String details, boolean punchOverride) {
            this.at = at;
            this.details = details;
            this.punchOverride = punchOverride;
        }

        public String getDateText() { return at.toLocalDate().toString(); }
        public String getTimeText() { return String.format("%02d:%02d", at.getHour(), at.getMinute()); }
        /** The audit text (English, a record). */
        public String getDetails() { return details; }
        public boolean isPunchOverride() { return punchOverride; }
    }

    /** A person marked absent by hand. */
    public static final class AbsenceItem {
        private final DiligenceDao.Absence a;
        private final String lineName;

        AbsenceItem(DiligenceDao.Absence a, String lineName) {
            this.a = a;
            this.lineName = lineName;
        }

        public String getDateText() { return a.workDate.toString(); }
        public String getShiftCode() { return a.shiftCode; }
        public long getLineId() { return a.rosterLineId; }
        public String getLineName() { return lineName; }
        public String getAssociateId() { return a.associateId; }
        public String getName() { return a.name; }
    }

    /** A questionnaire left open after the shift ended. */
    public static final class QuestionnaireItem {
        private final LocalDate date;
        private final String shiftCode;
        private final long rosterId;
        private final String lineName;
        private final Questionnaire q;

        QuestionnaireItem(LocalDate date, String shiftCode, long rosterId, String lineName, Questionnaire q) {
            this.date = date;
            this.shiftCode = shiftCode;
            this.rosterId = rosterId;
            this.lineName = lineName;
            this.q = q;
        }

        public String getDateText() { return date.toString(); }
        public String getShiftCode() { return shiftCode; }
        public long getRosterId() { return rosterId; }
        public String getLineName() { return lineName; }
        public long getEmployeeId() { return q.getEmployeeId(); }
        public String getAssociateId() { return q.getAssociateId(); }
        public String getName() { return q.getName(); }
        public long getSectionId() { return q.getSection().getSectionId(); }
        public String getSectionName() { return q.getSection().getName(); }
    }

    /** An assessment recorded, signed as TL, approved or rejected by the person. */
    public static final class CertItem {
        public static final String ASSESSED = "ASSESSED";
        public static final String SIGNED = "SIGNED";
        public static final String APPROVED = "APPROVED";
        public static final String REJECTED = "REJECTED";

        private final DiligenceDao.Cert c;
        private final String what;
        private final LocalDateTime at;

        CertItem(DiligenceDao.Cert c, String what, LocalDateTime at) {
            this.c = c;
            this.what = what;
            this.at = at;
        }

        public long getCertId() { return c.certId; }
        public String getAssociateId() { return c.associateId; }
        public String getName() { return c.name; }
        public String getLineName() { return c.lineName; }
        public String getSectionName() { return c.sectionName; }
        public String getLevelCode() { return c.levelCode; }
        public String getStatus() { return c.status; }
        /** ASSESSED, SIGNED, APPROVED or REJECTED. */
        public String getWhat() { return what; }
        public String getDateText() { return at.toLocalDate().toString(); }
        public String getTimeText() { return String.format("%02d:%02d", at.getHour(), at.getMinute()); }
        LocalDateTime at() { return at; }
    }

    /** One TL or SV: the counts, and the lists behind them. */
    public static final class Row {
        private final DiligenceDao.Leader leader;
        private int rostersDue;
        private int onTime;
        private final List<RosterItem> rosterItems = new ArrayList<RosterItem>();
        private final List<GapItem> gaps = new ArrayList<GapItem>();
        private final List<EditItem> edits = new ArrayList<EditItem>();
        private final List<AbsenceItem> absences = new ArrayList<AbsenceItem>();
        private final List<QuestionnaireItem> questionnaires = new ArrayList<QuestionnaireItem>();
        private final List<CertItem> certs = new ArrayList<CertItem>();
        private long approveMinutes;

        Row(DiligenceDao.Leader leader) {
            this.leader = leader;
        }

        public long getEmployeeId() { return leader.employeeId; }
        public String getAssociateId() { return leader.associateId; }
        public String getName() { return leader.name; }
        public String getRole() { return leader.role; }
        public boolean isSv() { return Role.SV.equals(leader.role); }
        public String getShiftCode() { return leader.shiftCode; }

        /** Rosters they had to confirm (worked shifts, deadline passed, line running). */
        public int getRostersDue() { return rostersDue; }
        public int getOnTime() { return onTime; }
        public int getLate() { return count(true); }
        public int getNotConfirmed() { return count(false); }
        /** Share confirmed on time, in percent (rounded); -1 = nothing due. */
        public int getOnTimePercent() { return rostersDue == 0 ? -1 : Math.round(100f * onTime / rostersDue); }

        private int count(boolean late) {
            int n = 0;
            for (RosterItem r : rosterItems) {
                n += r.isLate() == late ? 1 : 0;
            }
            return n;
        }

        public int getEmptySpots() { return gapCount(GapItem.EMPTY) + gapCount(GapItem.IDLE) + gapCount(GapItem.DRIVER); }
        public int getUnqualified() { return gapCount(GapItem.UNQUALIFIED); }

        private int gapCount(String kind) {
            int n = 0;
            for (GapItem g : gaps) {
                n += g.getKind().equals(kind) ? 1 : 0;
            }
            return n;
        }

        public int getEditsAfterConfirm() { return edits.size(); }
        public int getPunchOverrides() {
            int n = 0;
            for (EditItem e : edits) {
                n += e.isPunchOverride() ? 1 : 0;
            }
            return n;
        }
        public int getManualAbsences() { return absences.size(); }
        public int getQuestionnairesOpen() { return questionnaires.size(); }
        public int getAssessed() { return certCount(CertItem.ASSESSED); }
        public int getSigned() { return certCount(CertItem.SIGNED); }
        public int getApproved() { return certCount(CertItem.APPROVED); }
        public int getRejected() { return certCount(CertItem.REJECTED); }

        private int certCount(String what) {
            int n = 0;
            for (CertItem c : certs) {
                n += c.getWhat().equals(what) ? 1 : 0;
            }
            return n;
        }

        /** Average days from assessment to approval ("1.5"; blank = none approved). */
        public String getApproveDaysText() {
            int n = getApproved();
            return n == 0 ? "" : String.format(java.util.Locale.ROOT, "%.1f", approveMinutes / 1440.0 / n);
        }

        /**
         * Anything to look at: late or missing rosters, empty spots (or no driver, idle crew).
         * Not-qualified-on-critical and open questionnaires are no longer shown (owner, 2026-12-11).
         */
        public boolean isAttention() {
            if (!rosterItems.isEmpty()) return true;
            for (GapItem g : gaps) if (!g.isUnqualified()) return true;
            return false;
        }

        /** The gaps shown on screen: everything but "not qualified on a critical section" (owner, 2026-12-11). */
        public List<GapItem> getShownGaps() {
            List<GapItem> out = new java.util.ArrayList<>();
            for (GapItem g : gaps) if (!g.isUnqualified()) out.add(g);
            return out;
        }

        /** The certification work shown: no "signed as team leader" rows (owner, 2026-12-11). */
        public List<CertItem> getShownCerts() {
            List<CertItem> out = new java.util.ArrayList<>();
            for (CertItem c : certs) if (!CertItem.SIGNED.equals(c.getWhat())) out.add(c);
            return out;
        }

        public List<RosterItem> getRosterItems() { return rosterItems; }
        public List<GapItem> getGaps() { return gaps; }
        public List<EditItem> getEdits() { return edits; }
        public List<AbsenceItem> getAbsences() { return absences; }
        public List<QuestionnaireItem> getQuestionnaires() { return questionnaires; }
        public List<CertItem> getCerts() { return certs; }
    }

    /** The whole report. */
    public static final class Report {
        private final LocalDate from;
        private final LocalDate to;
        private final List<Row> rows;
        private final Map<String, LocalText> shiftNames;
        // The filter choices (owner, 2026-12-03): everyone the viewer may see, before filtering.
        private final List<Person> supervisors = new ArrayList<Person>();
        private final List<Person> teamLeaders = new ArrayList<Person>();

        Report(LocalDate from, LocalDate to, List<Row> rows, Map<String, LocalText> shiftNames) {
            this.from = from;
            this.to = to;
            this.rows = rows;
            this.shiftNames = shiftNames;
        }

        /** Supervisors the viewer may see (filter "Supervisor"), by name. */
        public List<Person> getSupervisors() { return supervisors; }
        /** Team leaders the viewer may see (filter "Team leader"), by name. */
        public List<Person> getTeamLeaders() { return teamLeaders; }

        public String getFromText() { return from.toString(); }
        public String getToText() { return to.toString(); }
        public List<Row> getRows() { return rows; }
        /** Shift code -> name, for the lists. */
        public Map<String, LocalText> getShiftNames() { return shiftNames; }
    }

    /** A choice of the Supervisor / Team leader filters. */
    public static final class Person {
        private final long employeeId;
        private final String name;

        Person(long employeeId, String name) {
            this.employeeId = employeeId;
            this.name = name;
        }

        public long getEmployeeId() { return employeeId; }
        public String getName() { return name; }
    }

    /**
     * Narrows the report (owner, 2026-12-03). All null = everyone the viewer may see.
     *   role         SV = supervisors only, TL = team leaders only
     *   supervisorId that supervisor AND the team leaders leading a line + shift in their scope
     *   teamLeaderId that team leader only
     */
    public static final class Filter {
        public String role;
        public Long supervisorId;
        public Long teamLeaderId;

        public String getRole() { return role; }
        public Long getSupervisorId() { return supervisorId; }
        public Long getTeamLeaderId() { return teamLeaderId; }
        public boolean isAny() { return role != null || supervisorId != null || teamLeaderId != null; }
    }

    // ================================================================ building it

    /** Every TL/SV the viewer may see, with their counts. */
    public Report report(CurrentUser viewer, LocalDate from, LocalDate to) throws SQLException {
        return report(viewer, from, to, new Filter());
    }

    /** As report, narrowed by role, a supervisor (with their team leaders) or a team leader. */
    public Report report(CurrentUser viewer, LocalDate from, LocalDate to, Filter filter) throws SQLException {
        if (!canOpen(viewer)) {
            throw new UserException("diligence.notAllowed");
        }
        checkPeriod(from, to, today());
        try (Connection conn = dataSource.getConnection()) {
            return build(conn, viewer, from, to, null, filter == null ? new Filter() : filter);
        }
    }

    /** One TL/SV with the lists behind each number; refused if the viewer may not see them. */
    public Row person(CurrentUser viewer, long employeeId, LocalDate from, LocalDate to) throws SQLException {
        if (!canOpen(viewer)) {
            throw new UserException("diligence.notAllowed");
        }
        checkPeriod(from, to, today());
        try (Connection conn = dataSource.getConnection()) {
            Report r = build(conn, viewer, from, to, employeeId, new Filter());
            if (r.rows.isEmpty()) {
                throw new UserException("diligence.notAllowed");
            }
            return r.rows.get(0);
        }
    }

    public Map<String, LocalText> shiftNames() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return shiftNames(conn);
        }
    }

    private Map<String, LocalText> shiftNames(Connection conn) throws SQLException {
        Map<String, LocalText> out = new LinkedHashMap<String, LocalText>();
        for (ShiftOption s : shiftDao.active(conn)) {
            out.put(s.getCode(), s.getName());
        }
        return out;
    }

    private Report build(Connection conn, CurrentUser viewer, LocalDate from, LocalDate to, Long only,
                         Filter filter) throws SQLException {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        LineLeaders matrix = new LeaderDao().load(conn);

        // The people shown, each with their scope as it is today.
        List<Row> rows = new ArrayList<Row>();
        Map<Long, Row> byId = new HashMap<Long, Row>();
        Map<Long, CurrentUser> asUser = new HashMap<Long, CurrentUser>();
        List<Person> supervisors = new ArrayList<Person>();
        List<Person> teamLeaders = new ArrayList<Person>();
        List<DiligenceDao.Leader> leaders = dao.leaders(conn);
        // The supervisor picked in the filter, with their scope (their team = TLs in it).
        CurrentUser pickedSv = null;
        for (DiligenceDao.Leader l : leaders) {
            if (filter.supervisorId != null && l.employeeId == filter.supervisorId && Role.SV.equals(l.role)) {
                pickedSv = new CurrentUser(l.employeeId, l.associateId, "", l.name, l.role, matrix.scopeOf(l.employeeId, true));
            }
        }
        for (DiligenceDao.Leader l : leaders) {
            if (only != null && l.employeeId != only) {
                continue;
            }
            CurrentUser u = new CurrentUser(l.employeeId, l.associateId, "", l.name, l.role,
                    matrix.scopeOf(l.employeeId, Role.SV.equals(l.role)));
            if (!sees(viewer, u)) {
                continue;
            }
            (u.isSv() ? supervisors : teamLeaders).add(new Person(l.employeeId, l.name));
            if (!passes(filter, u, pickedSv)) {
                continue;
            }
            Row row = new Row(l);
            rows.add(row);
            byId.put(l.employeeId, row);
            asUser.put(l.employeeId, u);
        }
        // Supervisors first, then team leaders; by name.
        rows.sort((a, b) -> a.isSv() != b.isSv() ? (a.isSv() ? -1 : 1) : a.getName().compareToIgnoreCase(b.getName()));
        Map<String, LocalText> shiftNames = shiftNames(conn);
        Comparator<Person> byName = (a, b) -> a.getName().compareToIgnoreCase(b.getName());
        supervisors.sort(byName);
        teamLeaders.sort(byName);
        if (rows.isEmpty()) {
            Report empty = new Report(from, to, rows, shiftNames);
            empty.supervisors.addAll(supervisors);
            empty.teamLeaders.addAll(teamLeaders);
            return empty;
        }

        // The rosters: one per active main line not sharing another line's crew.
        Map<Long, String> lineNames = new HashMap<Long, String>();
        Map<Long, Long> crewWith = structureDao.crewWith(conn);
        Map<Long, Set<Long>> rosterLines = new LinkedHashMap<Long, Set<Long>>();
        for (LineRow l : StructureService.tree(structureDao.allLines(conn), null, null, "name", true)) {
            lineNames.put(l.getLineId(), l.getName());
            if (l.getDepth() == 0 && l.isActive() && !crewWith.containsKey(l.getLineId())) {
                rosterLines.put(l.getLineId(), rosters.rosterLines(conn, l.getLineId()));
            }
        }

        Set<String> worked = dao.workedShifts(conn, from, to);
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            for (String shift : shiftNames.keySet()) {
                if (!worked.contains(date + "|" + shift)) {
                    continue;
                }
                LocalDateTime deadline = rosters.deadline(conn, date, shift);
                if (now.isBefore(deadline)) {
                    continue;
                }
                ShiftClock sc = shiftDao.clock(conn, shift);
                boolean ended = !now.isBefore(date.atStartOfDay().plusMinutes(sc.startOfDay() + sc.length()));
                String dueText = String.format("%02d:%02d", deadline.getHour(), deadline.getMinute());
                Map<Long, RosterDay> days = rosterDao.forDay(conn, date, shift);
                for (Map.Entry<Long, Set<Long>> m : rosterLines.entrySet()) {
                    RosterDay day = days.get(m.getKey());
                    if (day != null && day.isNotRunning()) {
                        continue;
                    }
                    List<Row> responsible = new ArrayList<Row>();
                    for (Row row : rows) {
                        if (leadsAny(asUser.get(row.getEmployeeId()), m.getValue(), shift)) {
                            responsible.add(row);
                        }
                    }
                    if (responsible.isEmpty()) {
                        continue;
                    }
                    String lineName = lineNames.get(m.getKey());
                    boolean confirmed = day != null && day.isConfirmed() && day.getConfirmedAt() != null;
                    boolean onTime = confirmed && !day.getConfirmedAt().toLocalDateTime().isAfter(deadline);
                    for (Row row : responsible) {
                        row.rostersDue++;
                        if (onTime) {
                            row.onTime++;
                        } else {
                            row.rosterItems.add(new RosterItem(date, shift, m.getKey(), lineName, confirmed,
                                    confirmed ? day.getConfirmedAtText() : "",
                                    confirmed ? day.getConfirmedByName() : null, dueText));
                        }
                    }
                    if (day != null && ended) {
                        gaps(conn, day, lineName, responsible, asUser);
                    }
                }
            }
        }

        // Edits after confirming and clock-ins overridden.
        for (DiligenceDao.Action a : dao.rosterEdits(conn, from, to)) {
            Row row = byId.get(a.actorId);
            if (row != null) {
                row.edits.add(new EditItem(a.at, a.details,
                        a.details != null && a.details.contains("(overrides punch)")));
            }
        }
        // People marked absent by hand.
        for (DiligenceDao.Absence a : dao.manualAbsences(conn, from, to)) {
            Row row = byId.get(a.markedBy);
            if (row != null) {
                row.absences.add(new AbsenceItem(a, lineNames.get(a.rosterLineId)));
            }
        }
        // Assessments recorded, signed as TL, approved, rejected.
        for (DiligenceDao.Cert c : dao.certs(conn, from, to)) {
            add(byId, c.assessedBy, c, CertItem.ASSESSED, c.assessedAt, start, end);
            add(byId, c.tlSigner, c, CertItem.SIGNED, c.tlSignedAt, start, end);
            if (c.decidedBy != null && c.decidedAt != null && "REJECTED".equals(c.status)) {
                add(byId, c.decidedBy, c, CertItem.REJECTED, c.decidedAt, start, end);
            } else if (c.decidedBy != null && c.approved
                    && add(byId, c.decidedBy, c, CertItem.APPROVED, c.decidedAt, start, end)) {
                byId.get(c.decidedBy).approveMinutes += Math.max(0,
                        Duration.between(c.assessedAt, c.decidedAt).toMinutes());
            }
        }
        for (Row row : rows) {
            row.certs.sort((a, b) -> a.at().compareTo(b.at()));
        }
        Report report = new Report(from, to, rows, shiftNames);
        report.supervisors.addAll(supervisors);
        report.teamLeaders.addAll(teamLeaders);
        return report;
    }

    private static boolean add(Map<Long, Row> byId, Long who, DiligenceDao.Cert c, String what, LocalDateTime at,
                               LocalDateTime start, LocalDateTime end) {
        Row row = who == null ? null : byId.get(who);
        if (row == null || at == null || at.isBefore(start) || !at.isBefore(end)) {
            return false;
        }
        row.certs.add(new CertItem(c, what, at));
        return true;
    }

    /**
     * Gaps of a roster whose shift has ended, for each section's manager among the
     * responsible people (the TL/SV who leads the section's line on that shift); a shared
     * crew that was nowhere counts for everyone responsible for the roster. Questionnaires
     * left open go to the section's manager the same way.
     */
    private void gaps(Connection conn, RosterDay day, String lineName, List<Row> responsible,
                      Map<Long, CurrentUser> asUser) throws SQLException {
        String shift = day.getShiftCode();
        RosterService.Checked checked = rosters.check(conn, day);
        for (RosterSection s : checked.sections) {
            List<Row> owners = owners(responsible, asUser, s.getSection().getLineId(), shift);
            if (s.isEmptySpot()) {
                for (Row row : owners) {
                    row.gaps.add(new GapItem(day.getWorkDate(), shift, day.getLineId(), lineName, GapItem.EMPTY,
                            s.getLabel(), s.getEmptyTimes(), null, null, false));
                }
            }
            if (s.getSection().isCritical()) {
                List<RosterEntry> people = new ArrayList<RosterEntry>(s.getEntries());
                people.addAll(s.getCovers());
                for (RosterEntry e : people) {
                    if (e.isPresent() && !e.isQualified()) {
                        for (Row row : owners) {
                            row.gaps.add(new GapItem(day.getWorkDate(), shift, day.getLineId(), lineName,
                                    GapItem.UNQUALIFIED, s.getLabel(), null, e.getAssociateId(), e.getName(),
                                    e.isNeedsSupervision()));
                        }
                    }
                }
            }
        }
        // Forklift drivers (owner, 2026-12-10): no driver present at some time = a gap, for the
        // TL/SV leading the driver's line on that shift.
        for (com.ajinusa.aspire.model.DriverSpot d : checked.drivers) {
            if (d.isEmptySpot()) {
                for (Row row : owners(responsible, asUser, d.getLineId(), shift)) {
                    row.gaps.add(new GapItem(day.getWorkDate(), shift, day.getLineId(), lineName, GapItem.DRIVER,
                            d.getLineName(), d.getEmptyTimes(), null, null, false));
                }
            }
        }
        if (checked.idle) {
            for (Row row : responsible) {
                row.gaps.add(new GapItem(day.getWorkDate(), shift, day.getLineId(), lineName, GapItem.IDLE, "",
                        null, null, null, false));
            }
        }
        for (Questionnaire q : evaluations.forRoster(conn, day)) {
            if (!q.isAnswered()) {
                for (Row row : owners(responsible, asUser, q.getSection().getLineId(), shift)) {
                    row.questionnaires.add(new QuestionnaireItem(day.getWorkDate(), shift, day.getRosterId(),
                            lineName, q));
                }
            }
        }
    }

    private static List<Row> owners(List<Row> responsible, Map<Long, CurrentUser> asUser, long lineId, String shift) {
        List<Row> out = new ArrayList<Row>();
        for (Row row : responsible) {
            if (asUser.get(row.getEmployeeId()).leads(lineId, shift)) {
                out.add(row);
            }
        }
        return out;
    }

    private static boolean leadsAny(CurrentUser u, Set<Long> lines, String shift) {
        for (Long id : lines) {
            if (u.leads(id, shift)) {
                return true;
            }
        }
        return false;
    }

    /**
     * ADMIN sees everyone; an SV themselves and every TL leading a line + shift the SV
     * leads; a TL only themselves.
     */
    /** The filter keeps this TL/SV (pickedSv = the supervisor picked, or null). */
    static boolean passes(Filter f, CurrentUser leader, CurrentUser pickedSv) {
        if (f.role != null && !f.role.equals(leader.isSv() ? Role.SV : Role.TL)) {
            return false;
        }
        if (f.teamLeaderId != null && leader.getEmployeeId() != f.teamLeaderId) {
            return false;
        }
        if (f.supervisorId != null) {
            boolean self = leader.getEmployeeId() == f.supervisorId;
            boolean team = pickedSv != null && leader.isTl() && leader.sharesScope(pickedSv);
            if (!self && !team) {
                return false;
            }
        }
        return true;
    }

    static boolean sees(CurrentUser viewer, CurrentUser leader) {
        if (viewer.isAdmin() || viewer.getEmployeeId() == leader.getEmployeeId()) {
            return true;
        }
        return viewer.isSv() && leader.isTl() && leader.sharesScope(viewer);
    }
}
