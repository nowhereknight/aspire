package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.RosterDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.model.PlannedAbsence;
import com.ajinusa.aspire.model.RosterDay;
import com.ajinusa.aspire.model.RosterEntry;
import com.ajinusa.aspire.model.RosterSection;
import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.model.ShiftBreak;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.util.AssociateIds;
import com.ajinusa.aspire.util.ShiftClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Daily roster (CLAUDE.md "Daily roster"): who works where and WHEN, per MAIN line
 * (its sublines' sections included), work date and shift. People are placed on
 * SECTIONS (a section's stations are fixed by the plant structure).
 *
 * Time slots: every assignment has a from-to time within the shift (stored as
 * minutes from the shift start). Added people get the whole shift; rotations split
 * it: "from 10:30 Maria moves to section 4, José takes her place".
 * One place at a time: a person's REGULAR slots never overlap, nor do their COVER
 * slots (checked here with the employee row locked).
 *
 * Breaks (lunch): during a shift break window the crew is on break. A line that
 * stops is not checked during the window. A line that keeps running is staffed by
 * COVER slots: people from stopped lines, suggested by the cover planner (who is
 * present on the lending lines, certified U/O first, then L, most recent experience
 * on that section first) and accepted by the receiving line's TL/SV.
 *
 *  - Start: every line's DRAFT at the shift start, pre-filled from the line's last roster
 *    with people for that shift (each person once, whole shift, where they were last).
 *  - Attendance (owner, 2026-12-10) = ONE mark per person per day (`markPlant`), present or
 *    absent in the plant. "Confirm roster · Start line" (`confirm`) puts everyone present on
 *    it to work on the line (`allocate`); someone working on one line shows "Missing" on
 *    their other running rosters from then. Late = not confirmed by the deadline. A
 *    confirmed roster can still be edited; every such edit is audited.
 *
 * Who: the TL/SV who leads the main line on that shift, and ADMIN. Everyone may look.
 */
public class RosterService {

    private static final String NOT_ALLOWED = "roster.notAllowed";
    private static final String REGULAR = "REGULAR";
    private static final String COVER = "COVER";
    /**
     * Attendance of someone just placed on a roster: ABSENT until the TL marks them
     * PRESENT (owner, 2026-11-30: "each day each worker is absent unless explicitly
     * marked present"). attendance_src stays NONE = nobody marked them yet.
     */
    private static final String NOT_MARKED = "ABSENT";
    /** How far back "has worked this section" looks. */
    private static final int EXPERIENCE_MONTHS = 12;

    private final DataSource dataSource;
    private final Clock clock;
    private final AuditDao auditDao;
    private final RosterDao dao = new RosterDao();
    private final StructureDao structureDao = new StructureDao();
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final ShiftDao shiftDao = new ShiftDao();

    public RosterService(DataSource dataSource) {
        this(dataSource, com.ajinusa.aspire.util.AppClock.INSTANCE); // real time (moved only by a tester on a dev server)
    }

    public RosterService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
        this.auditDao = new AuditDao(clock);
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    // ================================================================ reading: list

    /** One main line on the roster list for a date + shift. */
    public static final class OverviewRow {
        private final LineRow line;
        private final RosterDay day;
        private final int headcount;
        private final boolean canEdit;
        private final boolean late;
        private final String dueText;
        private int emptyCount;
        private int absentCount;
        private boolean done;

        /** Confirmed ("Confirm roster · Start line", owner 2026-12-10). False for no roster / "won’t start now". */
        public boolean isDone() { return done; }

        OverviewRow(LineRow line, RosterDay day, int headcount, boolean canEdit, boolean late, String dueText) {
            this.line = line;
            this.day = day;
            this.headcount = headcount;
            this.canEdit = canEdit;
            this.late = late;
            this.dueText = dueText;
        }

        private boolean bundled;
        private String crewNames = "";

        /**
         * Phase 7 (shared crews): this line shares its crew with another main line, whose
         * roster holds both (day, headcount and alerts are that roster's). Listed on the
         * area pictures; not as a row of its own in the roster table.
         */
        public boolean isBundled() { return bundled; }
        /** The other main lines on the same roster ("" = none), e.g. "Cva QTR, Cva S.OTR". */
        public String getCrewNames() { return crewNames; }

        /** Sections empty at some time of the shift (started rosters). */
        public int getEmptyCount() { return emptyCount; }
        /** People marked absent. */
        public int getAbsentCount() { return absentCount; }
        public boolean isAlert() { return emptyCount + absentCount > 0; }

        private java.util.Set<Long> emptyLines = java.util.Collections.emptySet();

        /**
         * Area pictures (owner, 2026-12-10): the lines of this roster (main line and sublines)
         * with a section empty at some time, each line counted with the lines above it. A box
         * of such a line is yellow with a warning mark, even once the line has started.
         */
        public java.util.Set<Long> getEmptyLines() { return emptyLines; }

        public LineRow getLine() { return line; }
        /** null = not started yet. */
        public RosterDay getDay() { return day; }
        public int getHeadcount() { return headcount; }
        public boolean isCanEdit() { return canEdit; }
        /** Not done (or no roster) and its deadline has passed. */
        public boolean isLate() { return late; }
        /** Clock time it had to be done by ("07:00"). */
        public String getDueText() { return dueText; }
    }

    /**
     * When a roster of this date and shift has to be confirmed by: the shift start
     * plus ROSTER_CONFIRM_MINUTES (owner, 2026-11-30: within the first 30 minutes).
     */
    private LocalDateTime confirmDeadline(Connection conn, LocalDate date, String shift) throws SQLException {
        ShiftClock sc = shiftDao.clock(conn, shift);
        int minutes = Math.min(Settings.getInt(conn, Settings.ROSTER_CONFIRM_MINUTES), sc.length());
        return date.atStartOfDay().plusMinutes(sc.startOfDay() + minutes);
    }

    /**
     * Overdue (owner, 2026-12-10: "Confirm roster · Start line" is back): the deadline has passed
     * and the roster is not confirmed, or there is no roster at all. A line marked "won’t start
     * now" is never late (Phase 7).
     */
    private boolean late(RosterDay day, LocalDateTime deadline) {
        return (day == null || !(day.isConfirmed() || day.isNotRunning()))
                && !LocalDateTime.now(clock).isBefore(deadline);
    }

    private static String clockText(LocalDateTime t) {
        return String.format("%02d:%02d", t.getHour(), t.getMinute());
    }

    /**
     * Home page alarm (owner, 2026-11-30): the main lines this TL/SV runs on the shift
     * that is running now whose roster for that work date is not confirmed although
     * the deadline has passed. Empty for everyone else.
     */
    public List<OverviewRow> lateRosters(CurrentUser user, com.ajinusa.aspire.model.ShiftMoment now)
            throws SQLException {
        List<OverviewRow> out = new ArrayList<OverviewRow>();
        if (now.getShift() == null || !(user.isTl() || user.isSv())) {
            return out;
        }
        for (OverviewRow r : overview(user, now.getWorkDate(), now.getShiftCode())) {
            if (r.isCanEdit() && r.isLate() && !r.isBundled()) {
                out.add(r);
            }
        }
        return out;
    }

    /**
     * Home page alert (owner, 2026-11-30): the started rosters this TL/SV runs on the
     * shift running now with an empty spot or someone marked absent.
     */
    public List<OverviewRow> alertRosters(CurrentUser user, com.ajinusa.aspire.model.ShiftMoment now)
            throws SQLException {
        List<OverviewRow> out = new ArrayList<OverviewRow>();
        if (now.getShift() == null || !(user.isTl() || user.isSv())) {
            return out;
        }
        for (OverviewRow r : overview(user, now.getWorkDate(), now.getShiftCode())) {
            if (r.isCanEdit() && r.isAlert() && !r.isBundled()) {
                out.add(r);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- Phase 9 (due diligence)

    /** A started roster checked as on its screen: its sections, and whether a shared crew was nowhere. */
    static final class Checked {
        final List<RosterSection> sections;
        final boolean idle;
        /** Forklift driver spots, checked like a section (owner, 2026-12-10: due diligence). */
        List<com.ajinusa.aspire.model.DriverSpot> drivers = new ArrayList<com.ajinusa.aspire.model.DriverSpot>();

        Checked(List<RosterSection> sections, boolean idle) {
            this.sections = sections;
            this.idle = idle;
        }
    }

    /** The checks of the roster screen (empty spots, people and their certifications) for one roster. */
    Checked check(Connection conn, RosterDay day) throws SQLException {
        ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
        List<ShiftBreak> breaks = usableBreaks(conn, day.getShiftCode());
        SectionList list = sections(conn, mainLine(conn, day.getLineId()), day, sc, breaks,
                dao.runningBreaks(conn, day.getRosterId()));
        Checked out = new Checked(list, !list.idle.isEmpty());
        out.drivers = new DriverService(dataSource, clock).spots(conn, day, bundle(conn, day.getLineId()), sc, breaks);
        return out;
    }

    /** When rosters of this date + shift have to be confirmed by. */
    LocalDateTime deadline(Connection conn, LocalDate date, String shift) throws SQLException {
        return confirmDeadline(conn, date, shift);
    }
    /** Clock-in summary of one work date + shift (Phase 5): how many clocked in, and the GREY list. */
    public static final class ClockInView {
        private final int clockedIn;
        private final List<com.ajinusa.aspire.dao.PunchDao.NotPlaced> notPlaced;

        ClockInView(int clockedIn, List<com.ajinusa.aspire.dao.PunchDao.NotPlaced> notPlaced) {
            this.clockedIn = clockedIn;
            this.notPlaced = notPlaced;
        }

        /** People who clocked in for the shift (0 = no clock-in report for it yet). */
        public int getClockedIn() { return clockedIn; }
        /** GREY flag: operators who clocked in but are on no roster that date + shift. */
        public List<com.ajinusa.aspire.dao.PunchDao.NotPlaced> getNotPlaced() { return notPlaced; }
    }

    public ClockInView clockIns(LocalDate date, String shift) throws SQLException {
        com.ajinusa.aspire.dao.PunchDao punches = new com.ajinusa.aspire.dao.PunchDao();
        try (Connection conn = dataSource.getConnection()) {
            checkShift(conn, shift);
            return new ClockInView(punches.count(conn, date, shift), punches.notPlaced(conn, date, shift));
        }
    }

    public List<ShiftOption> shifts() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return shiftDao.active(conn);
        }
    }

    /** The first shift this TL/SV leads a line on (else the first shift). */
    public String defaultShift(CurrentUser user) throws SQLException {
        List<ShiftOption> shifts = shifts();
        for (ShiftOption s : shifts) {
            for (Long lineId : user.getLineIds()) {
                if (user.leads(lineId, s.getCode())) {
                    return s.getCode();
                }
            }
        }
        return shifts.isEmpty() ? null : shifts.get(0).getCode();
    }

    /**
     * The main lines to show for a date + shift: a TL/SV sees the ones they lead
     * on that shift; ADMIN and QUALITY see all active main lines.
     */
    public List<OverviewRow> overview(CurrentUser user, LocalDate date, String shift) throws SQLException {
        return overview(user, date, shift, false);
    }

    /**
     * As above; allLines = true gives every active main line whoever asks (the area
     * pictures on the roster list show any line's status: owner, 2026-12-01). Anyone
     * signed in may look at any roster; canEdit still says who may change it.
     */
    public List<OverviewRow> overview(CurrentUser user, LocalDate date, String shift, boolean allLines)
            throws SQLException {
        List<OverviewRow> out = new ArrayList<OverviewRow>();
        try (Connection conn = dataSource.getConnection()) {
            checkShift(conn, shift);
            Map<Long, RosterDay> days = dao.forDay(conn, date, shift);
            Map<Long, Integer> counts = dao.headcounts(conn, date, shift);
            LocalDateTime deadline = confirmDeadline(conn, date, shift);
            Map<Long, Long> crewWith = structureDao.crewWith(conn);
            Map<Long, String> names = lineNames(conn);
            Map<Long, int[]> alerts = new HashMap<Long, int[]>(); // roster line -> {empty, absent, done}, worked out once
            Map<Long, java.util.Set<Long>> emptyLines = new HashMap<Long, java.util.Set<Long>>(); // roster line -> lines with an empty section
            List<LineRow> plantLines = structureDao.allLines(conn);
            Map<Long, Long> parentOf = new HashMap<Long, Long>();
            for (LineRow l : plantLines) {
                if (l.getParentLineId() != null) {
                    parentOf.put(l.getLineId(), l.getParentLineId());
                }
            }
            for (LineRow line : StructureService.tree(plantLines, null, null, "name", true)) {
                if (line.getDepth() != 0 || !line.isActive()) {
                    continue;
                }
                // Shared crews (Phase 7): a line sharing its crew is on the other line's roster.
                long rosterLine = crewWith.containsKey(line.getLineId()) ? crewWith.get(line.getLineId())
                        : line.getLineId();
                boolean canEdit = canEditRoster(conn, user, rosterLine, shift);
                if (!canEdit && !allLines && !(user.isAdmin() || user.isQuality())) {
                    continue;
                }
                RosterDay day = days.get(rosterLine);
                Integer n = day == null ? null : counts.get(day.getRosterId());
                // Empty spots, absences and "done", worked out as on the roster.
                int[] a = day == null || day.isNotRunning() ? new int[3] : alerts.get(rosterLine);
                if (a == null) {
                    a = new int[3];
                    ShiftClock sc = shiftDao.clock(conn, shift);
                    List<ShiftBreak> breaks = usableBreaks(conn, shift);
                    SectionList list = sections(conn, mainLine(conn, rosterLine), day, sc, breaks,
                            dao.runningBreaks(conn, day.getRosterId()));
                    java.util.Set<Long> empties = new java.util.HashSet<Long>();
                    for (RosterSection s : list) {
                        a[0] += s.isEmptySpot() ? 1 : 0;
                        a[1] += s.getAbsentCount();
                        // The section's line and every line above it (subline -> main line).
                        for (Long l = s.isEmptySpot() ? s.getSection().getLineId() : null; l != null
                                && empties.add(l); l = parentOf.get(l)) {
                            // walking up
                        }
                    }
                    emptyLines.put(rosterLine, empties);
                    a[0] += list.idle.isEmpty() ? 0 : 1; // nobody on any line of the bundle at some time
                    // Forklift drivers (owner, 2026-12-04): no driver present / driver absent.
                    List<com.ajinusa.aspire.model.DriverSpot> spots = new DriverService(dataSource, clock)
                            .spots(conn, day, bundle(conn, rosterLine), sc, breaks);
                    for (com.ajinusa.aspire.model.DriverSpot d : spots) {
                        a[0] += d.isEmptySpot() ? 1 : 0;
                        a[1] += d.getAbsentCount();
                    }
                    alerts.put(rosterLine, a);
                }
                OverviewRow row = new OverviewRow(line, day, n == null ? 0 : n, canEdit,
                        late(day, deadline), clockText(deadline));
                row.done = day != null && !day.isNotRunning() && day.isConfirmed();
                row.emptyCount = a[0];
                row.absentCount = a[1];
                if (emptyLines.containsKey(rosterLine)) {
                    row.emptyLines = emptyLines.get(rosterLine);
                }
                row.bundled = rosterLine != line.getLineId();
                List<String> others = new ArrayList<String>();
                for (Long id : bundle(conn, rosterLine)) {
                    if (id != line.getLineId()) {
                        others.add(names.get(id));
                    }
                }
                row.crewNames = String.join(", ", others);
                out.add(row);
            }
        }
        return out;
    }

    // ================================================================ reading: one roster

    /** A break window as one roster sees it: does the line run, how many cover slots. */
    public static final class BreakView {
        private final ShiftBreak brk;
        private final boolean running;
        private final int coverCount;

        BreakView(ShiftBreak brk, boolean running, int coverCount) {
            this.brk = brk;
            this.running = running;
            this.coverCount = coverCount;
        }

        public ShiftBreak getWindow() { return brk; }
        public boolean isRunning() { return running; }
        public int getCoverCount() { return coverCount; }
    }

    /** Everything the roster screen shows for one main line, date and shift. */
    public static final class RosterView {
        private final LineRow line;
        private final LocalDate date;
        private final String shift;
        private final RosterDay day;
        private final RosterDay prefillFrom;
        private final List<RosterSection> sections;
        private final List<BreakView> breaks;
        private final boolean canEdit;
        private final String shiftFrom;
        private final String shiftTo;

        RosterView(LineRow line, LocalDate date, String shift, RosterDay day, RosterDay prefillFrom,
                   List<RosterSection> sections, List<BreakView> breaks, boolean canEdit, ShiftClock sc) {
            this.line = line;
            this.date = date;
            this.shift = shift;
            this.day = day;
            this.prefillFrom = prefillFrom;
            this.sections = sections;
            this.breaks = breaks;
            this.canEdit = canEdit;
            this.shiftFrom = sc.text(0);
            this.shiftTo = sc.text(sc.length());
        }

        public LineRow getLine() { return line; }
        public String getDateText() { return date.toString(); }
        public String getShift() { return shift; }
        /** null = not started. */
        public RosterDay getDay() { return day; }
        /** The confirmed roster a new one would copy (null = none: starts empty). */
        public RosterDay getPrefillFrom() { return prefillFrom; }
        public List<RosterSection> getSections() { return sections; }

        /** section_id -> its roster section (layout picture cards list who is on it). */
        public Map<Long, RosterSection> getSectionMap() {
            Map<Long, RosterSection> out = new HashMap<Long, RosterSection>();
            for (RosterSection s : sections) {
                out.put(s.getSection().getSectionId(), s);
            }
            return out;
        }

        public List<BreakView> getBreaks() { return breaks; }
        public boolean isCanEdit() { return canEdit; }
        public String getShiftFrom() { return shiftFrom; }
        public String getShiftTo() { return shiftTo; }

        private int questionnaires;
        private int questionnairesOpen;
        private boolean late;
        private String dueText;
        private List<Long> bundleLineIds = new ArrayList<Long>();
        private String crewNames = "";
        private List<LineRow> bundleLines = new ArrayList<LineRow>();
        private List<OwnRoster> ownRosters = new ArrayList<OwnRoster>();

        /**
         * Shared crews: lines of this roster that still have their OWN roster with people for
         * this date + shift (made before they shared): those people are hidden there and
         * "already on a roster" (owner, 2026-12-03); "Bring them into this roster" fixes it.
         */
        public List<OwnRoster> getOwnRosters() { return ownRosters; }
        private List<RosterSection.Shortage> idleTimes = new ArrayList<RosterSection.Shortage>();
        private boolean canSetRunning;
        private boolean shiftEnded;
        /** The roster's shift is over (a past day: "Roster was not made this day", owner 2026-12-04). */
        public boolean isShiftEnded() { return shiftEnded; }
        private boolean shiftStarted;
        /** The roster's shift has started (Move / Swap then defaults to "from now"). */
        public boolean isShiftStarted() { return shiftStarted; }
        private List<StopView> stops = new ArrayList<StopView>();
        private String stopNowText;

        /**
         * Phase 7 (shared crews): the main lines on this roster, this one first, then the
         * lines that share its crew. One line for an ordinary roster.
         */
        public List<Long> getBundleLineIds() { return bundleLineIds; }
        /** The other main lines on this roster ("" = none). */
        public String getCrewNames() { return crewNames; }
        /** Shared crews: the main lines on this roster (for the "Move crew to ..." buttons). */
        public List<LineRow> getBundleLines() { return bundleLines; }
        /**
         * Shared crews (owner, 2026-12-03): confirmed = the crew is the pool; nobody new is
         * added, people move between the lines with "Move crew".
         */
        public boolean isPoolLocked() { return false; } // roster groups (owner, 2026-12-04): no crew pool

        private Long tabLineId;
        private Long runningLineId;
        private String nowText;

        /** Shared crew roster: one tab per line (owner, 2026-12-03). */
        public boolean isShared() { return false; } // roster groups (owner, 2026-12-04): no tabs, no crew moves
        /** Roster group (owner, 2026-12-04): several main lines on this one roster. */
        public boolean isGroup() { return bundleLines.size() > 1; }
        /** The line whose tab is shown (shared crews). */
        public Long getTabLineId() { return tabLineId; }
        /** The line the crew is on now (most people placed at this moment), or null = nobody placed. */
        public Long getRunningLineId() { return runningLineId; }
        /** The tab shown is the line the crew is on now (or nobody is placed yet: the first line). */
        public boolean isTabRunning() {
            return tabLineId != null && (runningLineId == null ? tabLineId.equals(bundleLineIds.get(0))
                    : tabLineId.equals(runningLineId));
        }
        /** "HH:mm": now on this roster's shift (its start before it, its last minute after it). */
        public String getNowText() { return nowText; }
        /** Name of the tab shown. */
        public String getTabName() {
            for (LineRow l : bundleLines) {
                if (tabLineId != null && l.getLineId() == tabLineId) {
                    return l.getName();
                }
            }
            return "";
        }
        /** People of the crew placed on the tab's line (planned), for the tab label. */
        public int plannedOn(long unitLineId) {
            int n = 0;
            for (RosterSection s : sections) {
                if (s.getUnitLineId() == unitLineId) {
                    n += s.getPlanned().size();
                }
            }
            return n;
        }
        /** Shared crews: times when nobody is placed on any line of the roster (refuses confirming). */
        public List<RosterSection.Shortage> getIdleTimes() { return idleTimes; }
        /** May mark the line "not running" (or "runs after all") for this date: same people as editing. */
        public boolean isCanSetRunning() { return canSetRunning; }
        /** Times the line was stopped (owner, 2026-12-04), oldest first. */
        public List<StopView> getStops() { return stops; }
        /** Stopped right now (a stop with no restart that has begun; a planned one has not). */
        public boolean isStopped() {
            for (StopView s : stops) {
                if (s.getTo() == null && !s.isPlanned()) {
                    return true;
                }
            }
            return false;
        }
        /** A stop set for later this shift (owner, 2026-12-10): its "HH:MM", or null. Running until then. */
        public String getPlannedStop() {
            for (StopView s : stops) {
                if (s.getTo() == null && s.isPlanned()) {
                    return s.getFrom();
                }
            }
            return null;
        }
        /** "HH:MM" now inside the shift (the start before it, the end after it): default stop/restart time. */
        public String getStopNowText() { return stopNowText; }

        /** End-of-shift questionnaires for new employees on this roster. */
        public int getQuestionnaires() { return questionnaires; }
        public int getQuestionnairesOpen() { return questionnairesOpen; }
        /** Not done (or no roster) and its deadline has passed. */
        public boolean isLate() { return late; }
        /** Clock time it has to be done by ("07:00"). */
        public String getDueText() { return dueText; }

        private boolean done;
        /** Confirmed: the TL / SV pressed "Confirm roster · Start line" (owner, 2026-12-10). */
        public boolean isDone() { return done; }

        private String[] confirmBlock;
        private Coverage coverage;
        /** Not confirmed yet and it cannot be: the message key saying why (null = it can be). */
        public String getConfirmBlockKey() { return confirmBlock == null ? null : confirmBlock[0]; }
        /** The message's arguments (names, or percent, minimum, covered, spots). */
        public String[] getConfirmBlockArgs() {
            return confirmBlock == null ? null : java.util.Arrays.copyOfRange(confirmBlock, 1, confirmBlock.length);
        }
        /** How well the roster is covered (null once confirmed / not running): for the start pop-up. */
        public Coverage getCoverage() { return coverage; }

        /** Different people of the line's own crew. */
        public int getHeadcount() {
            Set<Long> people = new HashSet<Long>();
            for (RosterSection s : sections) {
                for (RosterEntry e : s.getEntries()) {
                    people.add(e.getEmployeeId());
                }
            }
            return people.size();
        }

        /**
         * "People: actual / required" on the roster strip (owner, 2026-12-21). Actual = different
         * people of the crew present now on a section of this roster; required = the sections that
         * must be staffed (active, not optional), one person each, as the coverage counts them.
         * Forklift drivers have their own card and are not in either number.
         */
        public int getActualCount() {
            Set<Long> people = new HashSet<Long>();
            for (RosterSection s : sections) {
                for (RosterEntry e : s.getEntries()) {
                    if (e.isPresent()) {
                        people.add(e.getEmployeeId());
                    }
                }
            }
            return people.size();
        }

        /** See {@link #getActualCount()}. */
        public int getRequiredCount() {
            int n = 0;
            for (RosterSection s : sections) {
                n += s.isNeeded() ? 1 : 0; // a group line not running today is not required
            }
            return n;
        }

        /** Red flags: critical sections short + empty sections + people marked absent. */
        public int getRedCount() {
            int n = 0;
            for (RosterSection s : sections) {
                n += s.isUnderstaffed() ? 1 : 0;
            }
            return n + getEmptyCount() + getAbsentCount();
        }

        /** Shared crews: nobody is placed on any line of the roster at some time of the shift. */
        public boolean isIdle() { return !idleTimes.isEmpty(); }

        private List<com.ajinusa.aspire.model.DriverSpot> drivers = new ArrayList<com.ajinusa.aspire.model.DriverSpot>();
        private List<com.ajinusa.aspire.dao.DriverDao.Driver> spares =
                new ArrayList<com.ajinusa.aspire.dao.DriverDao.Driver>();

        /** Forklift driver spots (owner, 2026-12-04): one per line of the roster that has a driver. */
        public List<com.ajinusa.aspire.model.DriverSpot> getDrivers() { return drivers; }
        /** Spare drivers free for this date + shift (for "Replace with a spare"). */
        public List<com.ajinusa.aspire.dao.DriverDao.Driver> getSpares() { return spares; }

        /** Lines whose driver spot has nobody placed at some time ("" = none): confirming is refused. */
        public String getDriverUnplacedText() {
            List<String> out = new ArrayList<String>();
            for (com.ajinusa.aspire.model.DriverSpot d : drivers) {
                if (d.isUnplaced()) {
                    out.add(d.getLineName());
                }
            }
            return String.join(", ", out);
        }

        /** Sections with nobody PLACED at some time: confirming is refused until filled. */
        public List<String> getUnplacedNames() {
            List<String> out = new ArrayList<String>();
            if (day != null) {
                for (RosterSection s : sections) {
                    if (s.isUnplaced()) {
                        out.add(s.getLabel());
                    }
                }
            }
            return out;
        }

        /** The same, as "Section 1, Section 2" ("" if none). */
        public String getUnplacedText() {
            return String.join(", ", getUnplacedNames());
        }

        /**
         * Alert (owner, 2026-11-30): sections with nobody on them at some time (started rosters
         * only); a shared-crew roster with nobody on any of its lines at some time counts once more.
         */
        public int getEmptyCount() {
            int n = 0;
            if (day != null) {
                for (RosterSection s : sections) {
                    n += s.isEmptySpot() ? 1 : 0;
                }
                n += idleTimes.isEmpty() ? 0 : 1;
                for (com.ajinusa.aspire.model.DriverSpot d : drivers) {
                    n += d.isEmptySpot() ? 1 : 0; // no forklift driver present at some time
                }
            }
            return n;
        }

        /** Alert: people of the crew marked absent (each counted once). */
        public int getAbsentCount() {
            Set<Long> absent = new HashSet<Long>();
            for (RosterSection s : sections) {
                for (RosterEntry e : s.getEntries()) {
                    if (e.isAbsent()) {
                        absent.add(e.getEmployeeId());
                    }
                }
            }
            int drivers = 0;
            for (com.ajinusa.aspire.model.DriverSpot d : this.drivers) {
                drivers += d.getAbsentCount();
            }
            return absent.size() + drivers;
        }

        /** Yellow flags: slots of people not qualified on their section (absent ones not counted). */
        public int getYellowCount() {
            int n = 0;
            for (RosterSection s : sections) {
                for (RosterEntry e : s.getEntries()) {
                    n += !e.isAbsent() && !e.isQualified() ? 1 : 0;
                }
                for (RosterEntry e : s.getCovers()) {
                    n += !e.isQualified() ? 1 : 0;
                }
            }
            return n;
        }
    }

    public RosterView view(CurrentUser user, long lineId, LocalDate date, String shift) throws SQLException {
        return view(user, lineId, date, shift, null);
    }

    /**
     * @param tab shared crews (owner, 2026-12-03): the main line whose tab is shown; null (or
     *            not on this roster) = the line the crew is on now
     */
    public RosterView view(CurrentUser user, long lineId, LocalDate date, String shift, Long tab)
            throws SQLException {
        RosterView rv = viewAll(user, lineId, date, shift);
        // Roster groups (owner, 2026-12-04): no tabs; every line of the group is shown with
        // its own line button, like sublines.
        if (!rv.isShared()) {
            return rv;
        }
        try (Connection conn = dataSource.getConnection()) {
            ShiftClock sc = shiftDao.clock(conn, shift);
            // "Now" on this roster's shift: before it = its start, after it = its last minute.
            LocalDateTime start = date.atStartOfDay().plusMinutes(sc.startOfDay());
            long m = java.time.Duration.between(start, LocalDateTime.now(clock)).toMinutes();
            int at = (int) Math.max(0, Math.min(sc.length() - 1, m));
            rv.nowText = sc.text(at);
            // The line the crew is on now = the line with most people placed at that moment.
            Map<Long, Integer> onLine = new HashMap<Long, Integer>();
            for (RosterSection s : rv.sections) {
                for (RosterEntry e : s.getEntries()) {
                    if (e.covers(at)) {
                        onLine.merge(s.getUnitLineId(), 1, Integer::sum);
                    }
                }
            }
            long running = rv.bundleLineIds.get(0);
            int most = 0;
            for (Map.Entry<Long, Integer> x : onLine.entrySet()) {
                if (x.getValue() > most) {
                    most = x.getValue();
                    running = x.getKey();
                }
            }
            rv.runningLineId = most > 0 ? running : null;
            rv.tabLineId = tab != null && rv.bundleLineIds.contains(tab) ? tab : running;
            if (rv.day != null) {
                for (com.ajinusa.aspire.model.CrewPlan p : dao.plans(conn, rv.day.getRosterId())) {
                    for (RosterSection s : rv.sections) {
                        if (s.getSection().getSectionId() == p.getSectionId() && s.getUnitLineId() == p.getLineId()) {
                            s.getPlanned().add(p);
                        }
                    }
                }
            }
        }
        return rv;
    }

    private RosterView viewAll(CurrentUser user, long lineId, LocalDate date, String shift) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            checkShift(conn, shift);
            // A line sharing its crew opens the roster that holds it (Phase 7).
            LineRow line = mainLine(conn, rosterLineId(conn, mainLine(conn, lineId).getLineId()));
            lineId = line.getLineId();
            RosterDay day = dao.find(conn, date, shift, lineId);
            RosterDay prefill = day == null ? dao.lastWithCrewBefore(conn, lineId, shift, date) : null;
            ShiftClock sc = shiftDao.clock(conn, shift);
            List<ShiftBreak> breaks = usableBreaks(conn, shift);
            Set<Long> running = day == null ? new HashSet<Long>() : dao.runningBreaks(conn, day.getRosterId());
            SectionList sections = sections(conn, line, day, sc, breaks, running);
            List<BreakView> views = new ArrayList<BreakView>();
            for (ShiftBreak b : breaks) {
                int covers = 0;
                for (RosterSection s : sections) {
                    for (RosterEntry e : s.getCovers()) {
                        covers += e.getSlotStart() < b.getEndMin() && e.getSlotEnd() > b.getStartMin() ? 1 : 0;
                    }
                }
                views.add(new BreakView(b, running.contains(b.getBreakId()), covers));
            }
            com.ajinusa.aspire.model.LineLeaders leaders = new com.ajinusa.aspire.dao.LeaderDao().load(conn);
            for (RosterSection s : sections) {
                s.setEditable(mayChangeSection(conn, user, lineId, s.getSection().getLineId(), shift));
                com.ajinusa.aspire.model.LineLeaders.Leader l = leaders.effective(s.getSection().getLineId(), shift);
                s.setManagerName(l == null ? null : l.getName());
            }
            boolean canEdit = canEditRoster(conn, user, lineId, shift);
            // Nothing to change on a line that does not run that day (only "runs after all").
            RosterView rv = new RosterView(line, date, shift, day, prefill, sections, views,
                    canEdit && (day == null || !day.isNotRunning()), sc);
            LocalDateTime deadline = confirmDeadline(conn, date, shift);
            rv.dueText = clockText(deadline);
            rv.shiftEnded = !LocalDateTime.now(clock).isBefore(
                    date.atStartOfDay().plusMinutes(sc.startOfDay() + sc.length()));
            rv.canSetRunning = canEdit && !date.isBefore(today().minusDays(1)) && (day == null || !day.isConfirmed());
            if (day != null && !day.isNotRunning()) {
                rv.stops = stopViews(conn, day, sc); // line stopped from a time (owner, 2026-12-04)
                rv.stopNowText = sc.text(Math.min(minutesNow(sc, day), sc.length() - 1));
                rv.shiftStarted = minutesNow(sc, day) > 0;
            }
            rv.bundleLineIds = bundle(conn, lineId);
            Map<Long, String> names = lineNames(conn);
            List<String> others = new ArrayList<String>();
            for (Long id : rv.bundleLineIds) {
                rv.bundleLines.add(structureDao.findLine(conn, id));
                if (id != lineId) {
                    others.add(names.get(id));
                    // Its own roster for this date + shift still has people (made before it shared).
                    RosterDay own = dao.find(conn, date, shift, id);
                    int n = own == null ? 0 : dao.entryCount(conn, own.getRosterId());
                    if (n > 0) {
                        rv.ownRosters.add(new OwnRoster(names.get(id), n));
                    }
                }
            }
            rv.crewNames = String.join(", ", others);
            // Forklift drivers (owner, 2026-12-04): a spot per line with a driver.
            DriverService drivers = new DriverService(dataSource, clock);
            rv.drivers = drivers.spots(conn, day, rv.bundleLineIds, sc, breaks);
            for (com.ajinusa.aspire.model.DriverSpot d : rv.drivers) {
                d.setEditable(rv.canEdit);
            }
            if (rv.canEdit && !rv.drivers.isEmpty()) {
                rv.spares = new com.ajinusa.aspire.dao.DriverDao().spares(conn, date, shift);
            }
            if (day != null) {
                rv.nowText = drivers.nowText(day, sc);
            }
            for (int[] r : sections.idle) {
                rv.idleTimes.add(new RosterSection.Shortage(sc.text(r[0]), sc.text(r[1]), 0, 1));
            }
            rv.done = day != null && !day.isNotRunning() && day.isConfirmed();
            rv.late = late(day, deadline);
            // "Confirm roster · Start line" (owner, 2026-12-10): why it cannot be pressed yet.
            if (day != null && !day.isNotRunning() && !day.isConfirmed()) {
                rv.coverage = coverage(sections, sections.idle, rv.drivers, sc,
                        Settings.getInt(conn, Settings.ROSTER_MIN_START_PERCENT));
                rv.confirmBlock = rv.coverage.getBlock();
            }
            if (day != null) {
                for (com.ajinusa.aspire.model.Questionnaire q
                        : new EvaluationService(dataSource, clock).forRoster(conn, day)) {
                    rv.questionnaires++;
                    rv.questionnairesOpen += q.isAnswered() ? 0 : 1;
                }
            }
            return rv;
        }
    }

    /** One roster's date, shift and line (null if it does not exist). */
    public RosterDay rosterDay(long rosterId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.find(conn, rosterId);
        }
    }

    /** One slot with what the "change" screen needs. */
    public static final class EntryView {
        private final RosterEntry entry;
        private final RosterDay day;
        private final LineRow line;
        private final List<RosterSection> sections;
        private final boolean canEdit;
        private final String shiftFrom;
        private final String shiftTo;

        EntryView(RosterEntry entry, RosterDay day, LineRow line, List<RosterSection> sections, boolean canEdit,
                  ShiftClock sc) {
            this.entry = entry;
            this.day = day;
            this.line = line;
            this.sections = sections;
            this.canEdit = canEdit;
            this.shiftFrom = sc.text(0);
            this.shiftTo = sc.text(sc.length());
        }

        public RosterEntry getEntry() { return entry; }
        public RosterDay getDay() { return day; }
        public LineRow getLine() { return line; }
        /** Sections the person can be placed on (active sections of the line and its sublines). */
        public List<RosterSection> getSections() { return sections; }
        public boolean isCanEdit() { return canEdit; }
        public String getShiftFrom() { return shiftFrom; }
        public String getShiftTo() { return shiftTo; }
    }

    public EntryView entry(CurrentUser user, long assignmentId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            RosterEntry e = dao.entry(conn, assignmentId);
            if (e == null) {
                throw new UserException("error.notFound.text");
            }
            RosterDay day = dao.find(conn, e.getRosterId());
            LineRow line = mainLine(conn, day.getLineId());
            ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
            times(e, sc);
            // Only sections this user manages: the slot's own, and where to move it.
            List<RosterSection> mine = new ArrayList<RosterSection>();
            for (RosterSection s : sections(conn, line, null, sc, new ArrayList<ShiftBreak>(), new HashSet<Long>())) {
                if (mayChangeSection(conn, user, day.getLineId(), s.getSection().getLineId(), day.getShiftCode())) {
                    mine.add(s);
                }
            }
            boolean canEdit = !day.isNotRunning() && mayChangeSection(conn, user, day.getLineId(),
                    structureDao.findSection(conn, e.getSectionId()).getLineId(), day.getShiftCode());
            return new EntryView(e, day, line, mine, canEdit, sc);
        }
    }

    // ================================================================ people to add

    /** Most people the "type ahead" list shows. */
    public static final int PICK_LIMIT = 10;

    /** One person in the "type ahead" list: free, or already on a roster (shown greyed out). */
    public static final class PickPerson {
        private final UserRow person;
        private final String busyLine;
        private final String busyKey;
        /** Also on this line's roster (another line; can still be picked), or null. */
        private String alsoLine;

        PickPerson(UserRow person, String busyLine, boolean busyHere) {
            this(person, busyLine, busyLine == null ? null : busyHere ? "roster.pickBusyHere" : "roster.pickBusy");
        }

        PickPerson(UserRow person, String busyLine, String busyKey) {
            this.person = person;
            this.busyLine = busyLine;
            this.busyKey = busyKey;
        }

        public UserRow getPerson() { return person; }
        /** Line of the roster they are already on that date + shift (null = free). */
        public String getBusyLine() { return busyLine; }
        public boolean isBusy() { return busyKey != null; }
        /** Already on the roster being filled in. */
        public boolean isBusyHere() { return "roster.pickBusyHere".equals(busyKey); }
        /** Why they cannot be picked (message key, {0} = busyLine), or null. */
        public String getBusyKey() { return busyKey; }
        /** Line of another roster they are on that date + shift (they can still be picked), or null. */
        public String getAlsoLine() { return alsoLine; }
    }

    /**
     * "Type ahead" for a line's tab on a shared roster (owner, 2026-12-03): the crew of this
     * roster can be picked; someone already placed on that line is greyed out ("Already
     * placed on this line"); people not in the crew are greyed out too ("Not in this crew").
     */
    public List<PickPerson> findCrew(String text, long rosterId, long unitLineId) throws SQLException {
        return findCrew(text, rosterId, unitLineId, null);
    }

    /**
     * As above, for one section's box. A CRITICAL section (owner, 2026-12-03) offers only the
     * crew members qualified there (U/O, not expired); the others are greyed out ("Not
     * certified on this section"). With no text typed, the qualified crew members are listed.
     */
    public List<PickPerson> findCrew(String text, long rosterId, long unitLineId, Long sectionId)
            throws SQLException {
        List<PickPerson> free = new ArrayList<PickPerson>();
        List<PickPerson> busy = new ArrayList<PickPerson>();
        String q = text == null ? "" : text.trim();
        try (Connection conn = dataSource.getConnection()) {
            RosterDay day = dao.find(conn, rosterId);
            SectionRow section = sectionId == null || day == null ? null : structureDao.findSection(conn, sectionId);
            Set<Long> pool = null; // null = anyone of the crew
            if (section != null && (section.isCritical() || TrainingService.needsTrainings(conn, sectionId))) {
                Set<Long> p = dao.qualifiedPool(conn, Collections.singleton(sectionId), day.getWorkDate()).get(sectionId);
                pool = p == null ? new HashSet<Long>() : p;
            }
            if (q.isEmpty() && pool == null) {
                return free;
            }
            Set<Long> crew = new LinkedHashSet<Long>();
            for (RosterEntry e : dao.entries(conn, rosterId)) {
                if (REGULAR.equals(e.getKind())) {
                    crew.add(e.getEmployeeId());
                }
            }
            Map<Long, String> placed = new HashMap<Long, String>();
            for (com.ajinusa.aspire.model.CrewPlan p : dao.plans(conn, rosterId)) {
                if (p.getLineId() == unitLineId) {
                    SectionRow s = structureDao.findSection(conn, p.getSectionId());
                    placed.put(p.getEmployeeId(), s == null ? "?" : s.getName());
                }
            }
            List<UserRow> found = new ArrayList<UserRow>();
            if (q.isEmpty()) {
                // Nothing typed (critical section): the crew members certified there.
                for (Long id : crew) {
                    UserRow w = pool.contains(id) ? employeeDao.findUser(conn, id) : null;
                    if (w != null) {
                        found.add(w);
                    }
                }
            } else {
                found = candidates(conn, q);
            }
            for (UserRow w : found) {
                if (!crew.contains(w.getEmployeeId())) {
                    busy.add(new PickPerson(w, null, "crew.pickNotCrew"));
                } else if (pool != null && !pool.contains(w.getEmployeeId())) {
                    busy.add(new PickPerson(w, null, "crew.pickNotCertified"));
                } else if (placed.containsKey(w.getEmployeeId())) {
                    busy.add(0, new PickPerson(w, placed.get(w.getEmployeeId()), "crew.pickPlaced"));
                } else {
                    free.add(new PickPerson(w, null, (String) null));
                }
            }
        }
        free.addAll(busy);
        return free.size() > PICK_LIMIT ? new ArrayList<PickPerson>(free.subList(0, PICK_LIMIT)) : free;
    }

    /**
     * Active employees whose employee ID or name contains the text (for the "type
     * ahead" list when adding someone to a roster), free people first, then by name.
     * People already on a roster (any line) for the roster's date + shift are still
     * listed (owner, 2026-12-03), with the line of that roster, so the TL sees where they
     * are; they cannot be picked.
     *
     * @param rosterId the roster being filled in (null = nobody counts as busy)
     */
    public List<PickPerson> findPeople(String text, Long rosterId) throws SQLException {
        return findPeople(text, rosterId, null);
    }

    /**
     * As above, for one section's box. A CRITICAL section (owner, 2026-12-03) offers only the
     * people qualified there (U/O, active, not expired on the roster's date), and with no
     * text typed lists that whole pool (so the TL can pick from it).
     */
    public List<PickPerson> findPeople(String text, Long rosterId, Long sectionId) throws SQLException {
        return findPeople(text, rosterId, sectionId, null);
    }

    /**
     * As above. Only people of ONE shift are listed (owner, 2026-12-04: "only those of the
     * shift I am at"): the roster's shift, else the given shift (null = any); people with no
     * shift on record are listed too (they may work either). Typing an exact employee ID in
     * the box still works for someone of the other shift (an exception the TL decides).
     */
    public List<PickPerson> findPeople(String text, Long rosterId, Long sectionId, String shift)
            throws SQLException {
        List<PickPerson> free = new ArrayList<PickPerson>();
        List<PickPerson> busy = new ArrayList<PickPerson>();
        String q = text == null ? "" : text.trim();
        try (Connection conn = dataSource.getConnection()) {
            RosterDay day = rosterId == null ? null : dao.find(conn, rosterId);
            final String onShift = day != null ? day.getShiftCode() : (shift == null || shift.isEmpty() ? null : shift);
            SectionRow section = sectionId == null || day == null ? null : structureDao.findSection(conn, sectionId);
            Set<Long> pool = null; // null = anyone
            if (section != null && (section.isCritical() || TrainingService.needsTrainings(conn, sectionId))) {
                Set<Long> p = dao.qualifiedPool(conn, Collections.singleton(sectionId), day.getWorkDate()).get(sectionId);
                pool = p == null ? new HashSet<Long>() : p;
            }
            if (q.isEmpty() && pool == null) {
                return free;
            }
            List<UserRow> found = new ArrayList<UserRow>();
            if (q.isEmpty()) {
                for (Long id : pool) {
                    UserRow w = employeeDao.findUser(conn, id);
                    if (w != null) {
                        found.add(w);
                    }
                }
                found.sort(Comparator.comparing((UserRow w) -> w.getLastName() + ", " + w.getFirstName(),
                        String.CASE_INSENSITIVE_ORDER));
            } else {
                for (UserRow w : candidates(conn, q)) {
                    if (pool == null || pool.contains(w.getEmployeeId())) {
                        found.add(w);
                    }
                }
            }
            if (onShift != null) {
                found.removeIf(w -> w.getShiftCode() != null && !onShift.equals(w.getShiftCode()));
            }
            // employee -> the roster they are on (regular slots; the first one of the shift)
            Map<Long, Long> onRoster = new HashMap<Long, Long>();
            Set<Long> here = new HashSet<Long>(); // on the roster being filled in
            Map<Long, RosterDay> days = new HashMap<Long, RosterDay>();
            if (day != null) {
                for (RosterEntry e : dao.slotsOfDay(conn, day.getWorkDate(), day.getShiftCode())) {
                    if (REGULAR.equals(e.getKind())) {
                        onRoster.putIfAbsent(e.getEmployeeId(), e.getRosterId());
                        if (e.getRosterId() == day.getRosterId()) {
                            here.add(e.getEmployeeId());
                        }
                    }
                }
                for (RosterDay d : dao.forDay(conn, day.getWorkDate(), day.getShiftCode()).values()) {
                    days.put(d.getRosterId(), d);
                }
            }
            Map<Long, String> names = onRoster.isEmpty() ? new HashMap<Long, String>() : lineNames(conn);
            for (UserRow w : found) {
                Long r = onRoster.get(w.getEmployeeId());
                if (r == null) {
                    free.add(new PickPerson(w, null, false));
                } else if (here.contains(w.getEmployeeId())) {
                    busy.add(new PickPerson(w, names.get(day.getLineId()), true));
                } else {
                    // On another line's roster (owner, 2026-12-04): can still be picked, with a note.
                    RosterDay d = days.get(r);
                    PickPerson p = new PickPerson(w, null, false);
                    p.alsoLine = d == null ? "?" : names.get(d.getLineId());
                    free.add(p);
                }
            }
        }
        free.addAll(busy);
        return free.size() > PICK_LIMIT ? new ArrayList<PickPerson>(free.subList(0, PICK_LIMIT)) : free;
    }

    /** Active employees matching the text by ID or name (a generous batch; callers filter and cut). */
    private List<UserRow> candidates(Connection conn, String text) throws SQLException {
        return employeeDao.searchUsers(conn, text, "ACTIVE", false,
                PageRequest.parse("1", "50", "name", "asc", EmployeeDao.USER_SORT_KEYS, "name", true)).getRows();
    }

    // ================================================================ changes

    /** What starting a roster did, for the message on screen. */
    public static final class StartResult {
        private final long rosterId;
        private final boolean copiedFromEarlier;
        private final int copied;
        private final int skipped;

        StartResult(long rosterId, boolean copiedFromEarlier, int copied, int skipped) {
            this.rosterId = rosterId;
            this.copiedFromEarlier = copiedFromEarlier;
            this.copied = copied;
            this.skipped = skipped;
        }

        public long getRosterId() { return rosterId; }
        /** False = there was no earlier confirmed roster: started empty. */
        public boolean isCopiedFromEarlier() { return copiedFromEarlier; }
        public int getCopied() { return copied; }
        public int getSkipped() { return skipped; }
        /** "Line started" on a paused roster: people already on it, kept as they were (2026-12-10). */
        private int kept;
        public int getKept() { return kept; }
    }

    /**
     * Starts the DRAFT roster for a main line, date and shift, pre-filled from the last
     * confirmed one: each person of its crew once, for the whole shift, on the section
     * where they started that day.
     */
    public StartResult start(final CurrentUser user, final long lineId, final LocalDate date, final String shift)
            throws SQLException {
        return Tx.run(dataSource, new Tx.Work<StartResult>() {
            @Override
            public StartResult run(Connection conn) throws SQLException {
                checkShift(conn, shift);
                LineRow line = mainLine(conn, rosterLineId(conn, mainLine(conn, lineId).getLineId()));
                if (!canEditRoster(conn, user, line.getLineId(), shift)) {
                    throw new UserException(NOT_ALLOWED);
                }
                if (!line.isActive()) {
                    throw new UserException("roster.lineInactive");
                }
                if (dao.find(conn, date, shift, line.getLineId()) != null) {
                    throw new UserException("roster.exists");
                }
                return startDay(conn, user.getEmployeeId(), line, date, shift);
            }
        });
    }

    /**
     * Creates the roster and copies the people of the last confirmed roster of that line +
     * shift (each once, whole shift, ABSENT until marked present). Skipped: people no
     * longer active, sections no longer active, people already on a roster that date + shift.
     *
     * @param actorId who started it, or null = ASPIRE at the shift start
     */
    StartResult startDay(Connection conn, Long actorId, LineRow line, LocalDate date, String shift)
            throws SQLException {
        long rosterId = dao.insertDay(conn, date, shift, line.getLineId(), actorId, auditDao.now());
        RosterDay day = dao.find(conn, rosterId);
        StartResult r = copyCrew(conn, actorId, day);
        // Each line's forklift driver for the shift (owner, 2026-12-04), attendance pending.
        new DriverService(dataSource, clock).placeAssigned(conn, day, bundle(conn, line.getLineId()), actorId);
        RosterDay from = dao.lastWithCrewBefore(conn, line.getLineId(), shift, date);
        auditDao.log(conn, actorId, null, "ROSTER_START", "ROSTER", rosterId,
                "Roster " + line.getLineCode() + " " + date + " " + shift + ": started"
                + (actorId == null ? " automatically at the shift start" : "")
                + (from == null ? " empty" : ", copied " + r.getCopied() + " from " + from.getWorkDate()
                + (r.getSkipped() > 0 ? " (" + r.getSkipped() + " skipped)" : "")));
        return r;
    }

    /**
     * Puts the crew of the line's last confirmed roster for that shift on this (empty)
     * roster: each person once, whole shift, on the section where they started that day,
     * ABSENT until marked present. Skipped: people no longer active, sections no longer on
     * the roster, people already on a roster that date + shift. Days the line did not run
     * are never copied (only CONFIRMED rosters are), so after a day off the line starts
     * again with the crew of the last day it ran (owner, 2026-12-03).
     */
    private StartResult copyCrew(Connection conn, Long actorId, RosterDay day) throws SQLException {
        int length = shiftDao.clock(conn, day.getShiftCode()).length();
        int copied = 0;
        int skipped = 0;
        RosterDay from = dao.lastWithCrewBefore(conn, day.getLineId(), day.getShiftCode(), day.getWorkDate());
        if (from != null) {
            Set<Long> sectionIds = activeSectionIds(conn, rosterLines(conn, day.getLineId()));
            // Each person once: where they were LAST (owner, 2026-12-05: "reuse workers that
            // worked there last time unless workers have been swapped"), so a swap or a move
            // during the shift carries over. Overtime (Phase 8): people of the other shift who
            // stayed are not this shift's crew; a slot someone was swapped onto for the
            // overtime hours counts only if they have no other slot.
            Map<Long, RosterEntry> last = new LinkedHashMap<Long, RosterEntry>();
            for (RosterEntry e : dao.entries(conn, from.getRosterId())) {
                RosterEntry seen = last.get(e.getEmployeeId());
                if (!REGULAR.equals(e.getKind()) || e.isOvertime()) {
                    continue;
                }
                boolean better = seen == null || (seen.isSwap() && !e.isSwap())
                        || (seen.isSwap() == e.isSwap() && e.getSlotEnd() > seen.getSlotEnd());
                if (better) {
                    last.put(e.getEmployeeId(), e);
                }
            }
            // People who worked (marked present) first: when someone covered an absent
            // person's place, the place goes to who actually worked it. A section never gets
            // more people than it takes (1, or 2 where ADMIN added a second person).
            List<RosterEntry> order = new ArrayList<RosterEntry>();
            for (RosterEntry e : last.values()) {
                if (e.isPresent()) {
                    order.add(e);
                }
            }
            for (RosterEntry e : last.values()) {
                if (!e.isPresent()) {
                    order.add(e);
                }
            }
            Map<Long, Integer> placed = new HashMap<Long, Integer>();
            // Planned whole days off (Phase 11): left off the crew that day.
            Set<Long> dayOff = new HashSet<Long>();
            for (Map.Entry<Long, List<PlannedAbsence>> a : new com.ajinusa.aspire.dao.AbsenceDao()
                    .forShift(conn, day.getWorkDate(), day.getShiftCode()).entrySet()) {
                for (PlannedAbsence p : a.getValue()) {
                    if (p.isDays()) {
                        dayOff.add(a.getKey());
                    }
                }
            }
            for (RosterEntry e : order) {
                if (dayOff.contains(e.getEmployeeId())) {
                    skipped++;
                    continue;
                }
                UserRow w = employeeDao.findUser(conn, e.getEmployeeId());
                SectionRow section = sectionIds.contains(e.getSectionId())
                        ? structureDao.findSection(conn, e.getSectionId()) : null;
                int here = placed.containsKey(e.getSectionId()) ? placed.get(e.getSectionId()) : 0;
                // Critical sections: only people still qualified there (owner, 2026-12-03).
                boolean ok = w != null && w.isActive() && section != null && here < section.getMaxPeople()
                        && busy(conn, day, e.getEmployeeId(), REGULAR, 0, length, null) == null
                        && mayWork(conn, day, e.getSectionId(), e.getEmployeeId());
                if (!ok) {
                    skipped++;
                    continue;
                }
                dao.insertEntry(conn, day, e.getEmployeeId(), e.getSectionId(), 0, length, REGULAR,
                        NOT_MARKED, "COPIED", actorId, auditDao.now());
                placed.put(e.getSectionId(), here + 1);
                copied++;
            }
            // Shared crews (owner, 2026-12-03): each person's place on every line (the tabs)
            // comes along too, for the people copied; people usually take the same places.
            if (bundle(conn, day.getLineId()).size() > 1) {
                Set<Long> mains = new HashSet<Long>(bundle(conn, day.getLineId()));
                Set<Long> kept = new HashSet<Long>();
                for (RosterEntry e : dao.entries(conn, day.getRosterId())) {
                    kept.add(e.getEmployeeId());
                }
                for (com.ajinusa.aspire.model.CrewPlan p : dao.plans(conn, from.getRosterId())) {
                    if (kept.contains(p.getEmployeeId()) && mains.contains(p.getLineId())
                            && sectionIds.contains(p.getSectionId())
                            && mayWork(conn, day, p.getSectionId(), p.getEmployeeId())) {
                        dao.setPlan(conn, day.getRosterId(), p.getLineId(), p.getEmployeeId(), p.getSectionId(),
                                actorId, auditDao.now());
                    }
                }
            }
        }
        return new StartResult(day.getRosterId(), from != null, copied, skipped);
    }

    /**
     * "This line does not run" for one date + shift (Phase 7, owner 2026-12-03): the TL/SV of
     * the line or ADMIN, ahead or on the day (not for dates before yesterday). A roster not
     * started yet is created as NOT_RUN; a draft becomes NOT_RUN and KEEPS its people and
     * drivers (owner, 2026-12-10: only "Clear roster" clears a roster), ready for when the line
     * starts; while paused they count as on no roster (free to work elsewhere, not expected at
     * work). A confirmed roster is the record of who worked and cannot be marked. Not late, not
     * checked, never copied.
     *
     * @return how many people stay on the paused roster, or -1 if it was already marked
     */
    public int markNotRunning(final CurrentUser user, final long lineId, final LocalDate date, final String shift)
            throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                checkShift(conn, shift);
                LineRow line = mainLine(conn, rosterLineId(conn, mainLine(conn, lineId).getLineId()));
                if (!canEditRoster(conn, user, line.getLineId(), shift)) {
                    throw new UserException(NOT_ALLOWED);
                }
                if (date.isBefore(today().minusDays(1))) {
                    throw new UserException("roster.notRunningPast");
                }
                RosterDay day = dao.find(conn, date, shift, line.getLineId());
                int people = 0;
                if (day == null) {
                    long rosterId = dao.insertDay(conn, date, shift, line.getLineId(), user.getEmployeeId(),
                            auditDao.now());
                    dao.setStatus(conn, rosterId, "DRAFT", "NOT_RUN");
                    day = dao.find(conn, rosterId);
                } else {
                    dao.lock(conn, day.getRosterId());
                    day = dao.find(conn, day.getRosterId());
                    if (day.isNotRunning()) {
                        return -1;
                    }
                    if (day.isConfirmed()) {
                        throw new UserException("roster.notRunningConfirmed");
                    }
                    Set<Long> on = new HashSet<Long>();
                    for (RosterEntry e : dao.entries(conn, day.getRosterId())) {
                        on.add(e.getEmployeeId());
                    }
                    people = on.size();
                    // People and drivers stay on it (owner, 2026-12-10): nothing is cleared.
                    if (dao.setStatus(conn, day.getRosterId(), "DRAFT", "NOT_RUN") != 1) {
                        throw new UserException("roster.alreadyConfirmed");
                    }
                }
                auditDao.log(conn, user.getEmployeeId(), null, "ROSTER_NOT_RUNNING", "ROSTER", day.getRosterId(),
                        rosterText(conn, day) + ": line not running"
                        + (people > 0 ? ", " + people + " people kept on the roster" : ""));
                return people;
            }
        });
    }

    /** What a bulk "starting now" / "won’t start now" on the roster list did (owner, 2026-12-10). */
    public static final class BulkRunResult {
        private final List<String> changed = new ArrayList<String>();
        private final List<String> unchanged = new ArrayList<String>();
        private final Map<String, com.ajinusa.aspire.util.Msg> failed = new LinkedHashMap<String, com.ajinusa.aspire.util.Msg>();

        /** Lines changed (line names). */
        public List<String> getChanged() { return changed; }
        /** Lines already so (nothing to do). */
        public List<String> getUnchanged() { return unchanged; }
        /** Lines refused, with why (e.g. a confirmed roster cannot be marked not running). */
        public Map<String, com.ajinusa.aspire.util.Msg> getFailed() { return failed; }

        private final List<BulkLine> gaps = new ArrayList<BulkLine>();
        private final List<BulkLine> tooLow = new ArrayList<BulkLine>();
        /** "Starting now": lines above the minimum but with gaps; started only once the person says OK. */
        public List<BulkLine> getGaps() { return gaps; }
        /** "Starting now": lines below the minimum coverage; their roster runs but the line is not started. */
        public List<BulkLine> getTooLow() { return tooLow; }
    }

    /** One line of a bulk "Starting now" that needs a word from the person (kept in the session). */
    public static final class BulkLine implements java.io.Serializable {
        private static final long serialVersionUID = 1L;
        private final long rosterId;
        private final String lineName;
        private final Coverage coverage;

        BulkLine(long rosterId, String lineName, Coverage coverage) {
            this.rosterId = rosterId;
            this.lineName = lineName;
            this.coverage = coverage;
        }

        public long getRosterId() { return rosterId; }
        public String getLineName() { return lineName; }
        public Coverage getCoverage() { return coverage; }
    }

    /**
     * Roster list, several lines ticked at once (owner, 2026-12-10), for one date + shift:
     * <ul>
     *   <li>{@code runs} = "Starting now": no roster yet = started (crew of the last roster);
     *       marked "won’t start now" = runs again with its people ({@link #runsAfterAll}). Then
     *       the line is STARTED (confirmed, {@link #confirm}) by the coverage rule (owner,
     *       2026-12-10): every spot covered = started; at or above ROSTER_MIN_START_PERCENT with
     *       gaps = listed in {@code gaps} (the person says OK, then {@link #confirmMany});
     *       below = listed in {@code tooLow} (not started). Already confirmed = nothing.</li>
     *   <li>not {@code runs} = "Line won’t start now" ({@link #markNotRunning}; people kept).</li>
     * </ul>
     * Each line on its own (one refused does not stop the others); same rules and audit as the
     * single buttons. A line of a roster group counts once (its group's roster).
     */
    public BulkRunResult setRunningMany(CurrentUser user, List<Long> lineIds, LocalDate date, String shift,
                                        boolean runs) throws SQLException {
        BulkRunResult out = new BulkRunResult();
        Set<Long> seen = new HashSet<Long>();
        for (Long id : lineIds) {
            LineRow line;
            RosterDay day;
            try (Connection conn = dataSource.getConnection()) {
                line = structureDao.findLine(conn, id);
                if (line == null) {
                    continue;
                }
                long rosterLine = rosterLineId(conn, mainLine(conn, id).getLineId());
                if (!seen.add(rosterLine)) {
                    continue; // same roster as a line done already
                }
                day = dao.find(conn, date, shift, rosterLine);
            }
            try {
                if (!runs) {
                    if (markNotRunning(user, id, date, shift) < 0) {
                        out.unchanged.add(line.getName());
                    } else {
                        out.changed.add(line.getName());
                    }
                } else if (day != null && day.isConfirmed()) {
                    out.unchanged.add(line.getName()); // started already
                } else {
                    long rosterId;
                    if (day == null) {
                        start(user, id, date, shift);
                        try (Connection conn = dataSource.getConnection()) {
                            rosterId = dao.find(conn, date, shift, rosterLineId(conn, mainLine(conn, id).getLineId()))
                                    .getRosterId();
                        }
                    } else {
                        if (day.isNotRunning()) {
                            runsAfterAll(user, day.getRosterId());
                        }
                        rosterId = day.getRosterId();
                    }
                    Coverage cov;
                    try (Connection conn = dataSource.getConnection()) {
                        // Refused here when this person may not start this roster (same check as Confirm).
                        cov = coverageIn(conn, editable(conn, user, rosterId));
                    }
                    if (cov.getBlock() != null) {
                        out.tooLow.add(new BulkLine(rosterId, line.getName(), cov));
                    } else if (cov.isGaps()) {
                        out.gaps.add(new BulkLine(rosterId, line.getName(), cov));
                    } else {
                        confirm(user, rosterId, false);
                        out.changed.add(line.getName());
                    }
                }
            } catch (UserException e) {
                out.failed.put(line.getName(), e.getMsg());
            }
        }
        return out;
    }

    /**
     * Bulk "Starting now", second step: the person said OK to start these rosters with their gaps.
     * Each is confirmed on its own ({@link #confirm} with gaps accepted, so the minimum is still
     * checked as it stands now); refusals are listed by line.
     */
    public BulkRunResult confirmMany(CurrentUser user, List<Long> rosterIds) throws SQLException {
        BulkRunResult out = new BulkRunResult();
        for (Long rosterId : new LinkedHashSet<Long>(rosterIds)) {
            String name = String.valueOf(rosterId);
            try {
                try (Connection conn = dataSource.getConnection()) {
                    RosterDay day = dao.find(conn, rosterId);
                    if (day == null) {
                        continue;
                    }
                    name = structureDao.findLine(conn, day.getLineId()).getName();
                    if (day.isConfirmed()) {
                        out.unchanged.add(name);
                        continue;
                    }
                }
                confirm(user, rosterId, true);
                out.changed.add(name);
            } catch (UserException e) {
                out.failed.put(name, e.getMsg());
            }
        }
        return out;
    }

    /**
     * "Runs after all" (Phase 7): a roster marked not running becomes a draft again. Its people
     * are kept as they were (owner, 2026-12-10); only an empty one is filled with the crew of the
     * line's last roster, as if it had just started.
     */
    public StartResult runsAfterAll(final CurrentUser user, final long rosterId) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<StartResult>() {
            @Override
            public StartResult run(Connection conn) throws SQLException {
                RosterDay day = dao.find(conn, rosterId);
                if (day == null) {
                    throw new UserException("error.notFound.text");
                }
                if (!canEditRoster(conn, user, day.getLineId(), day.getShiftCode())) {
                    throw new UserException(NOT_ALLOWED);
                }
                dao.lock(conn, rosterId);
                if (dao.setStatus(conn, rosterId, "NOT_RUN", "DRAFT") != 1) {
                    throw new UserException("roster.isRunning");
                }
                day = dao.find(conn, rosterId);
                Set<Long> kept = new HashSet<Long>();
                for (RosterEntry e : dao.entries(conn, rosterId)) {
                    kept.add(e.getEmployeeId());
                }
                StartResult r = kept.isEmpty() ? copyCrew(conn, user.getEmployeeId(), day)
                        : new StartResult(rosterId, false, 0, 0);
                r.kept = kept.size();
                new DriverService(dataSource, clock).placeAssigned(conn, day, bundle(conn, day.getLineId()),
                        user.getEmployeeId());
                auditDao.log(conn, user.getEmployeeId(), null, "ROSTER_RUNS", "ROSTER", rosterId,
                        rosterText(conn, day) + ": line runs after all"
                        + (!kept.isEmpty() ? ", " + kept.size() + " people kept"
                           : r.isCopiedFromEarlier() ? ", copied " + r.getCopied() + " people" : ", empty"));
                return r;
            }
        });
    }

    /**
     * At the start of each shift (owner, 2026-11-30: 6:30 AM and 6:30 PM) ASPIRE starts the
     * new roster of EVERY active main line (owner, 2026-12-05: no "Roster not started" any
     * more): the people of the line's last roster on that shift, where they were last,
     * everyone ABSENT until marked present; a line that never had anyone gets an empty one.
     * The earlier roster keeps its marks as the record of who worked. Rosters already there
     * (also "won’t start now") and lines of a roster group other than its first are left
     * alone. Safe to call again and again (every minute): returns how many rosters it started.
     */
    public int startShiftRosters(final LocalDate date, final String shift) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                if (!shiftDao.isActive(conn, shift)) {
                    return 0;
                }
                int started = 0;
                Map<Long, RosterDay> existing = dao.forDay(conn, date, shift);
                Map<Long, Long> crewWith = structureDao.crewWith(conn);
                // Phase 11 (owner, 2026-12-05): on a day off (weekend, holiday, shutdown) only the
                // lines planned to run start; the others start as "Line won’t start now" (no
                // alarms). If one runs anyway the TL taps "Line started · Set roster" (runsAfterAll).
                com.ajinusa.aspire.dao.PlanDao plans = new com.ajinusa.aspire.dao.PlanDao();
                // Weekend per shift (owner, 2026-12-05): days Sat + Sun, nights Fri + Sat.
                boolean dayOff = plans.isDayOff(conn, date, shift);
                Set<Long> planned = dayOff ? plans.plannedRuns(conn, date, shift) : Collections.<Long>emptySet();
                for (LineRow line : StructureService.tree(structureDao.allLines(conn), null, null, "name", true)) {
                    // Lines sharing a crew are on the other line's roster (Phase 7).
                    if (line.getDepth() != 0 || !line.isActive() || existing.containsKey(line.getLineId())
                            || crewWith.containsKey(line.getLineId())) {
                        continue;
                    }
                    if (dayOff && !planned.contains(line.getLineId())) {
                        long rosterId = dao.insertDay(conn, date, shift, line.getLineId(), null, auditDao.now());
                        dao.setStatus(conn, rosterId, "DRAFT", "NOT_RUN");
                        auditDao.log(conn, null, null, "ROSTER_NOT_RUNNING", "ROSTER", rosterId,
                                line.getLineCode() + " " + date + " " + shift
                                + ": day off, not on the weekend plan (automatically at the shift start)");
                    } else {
                        startDay(conn, null, line, date, shift);
                    }
                    started++;
                }
                return started;
            }
        });
    }

    /**
     * How well a roster is covered, for "Confirm roster · Start line" (owner, 2026-12-10: a line
     * does not have to be 100 % set to start; it may run with the main line only, or at half its
     * manpower). A SPOT = an active section that must be staffed (not optional) of the line and its
     * sublines; it is covered when someone placed on it is present (marked present and not working
     * on another line). Spots not covered are listed (empty, absent, attendance pending), and so
     * are forklift driver spots with no driver present (not counted in the percent).
     */
    public static final class Coverage implements java.io.Serializable {
        private static final long serialVersionUID = 1L;
        private int spots;
        private int covered;
        private int minPercent;
        private final List<String> gaps = new ArrayList<String>();
        private final List<String[]> gapList = new ArrayList<String[]>();
        private String[] block;

        /** Spots (sections that must be staffed) of the line and its sublines. */
        public int getSpots() { return spots; }
        /** Spots with someone present. */
        public int getCovered() { return covered; }
        /** Covered share, rounded down (100 when there are no spots). */
        public int getPercent() { return spots == 0 ? 100 : (int) Math.floor(100.0 * covered / spots); }
        /** ROSTER_MIN_START_PERCENT. */
        public int getMinPercent() { return minPercent; }
        /** Below the minimum: the line cannot be started yet. */
        public boolean isBelowMinimum() { return getPercent() < minPercent; }
        /** Spots not covered: {label, kind} (kind = empty, absent, pending, driver). */
        public List<String[]> getGapList() { return gapList; }
        /** Something not covered (the person must agree before the line is started). */
        public boolean isGaps() { return !gapList.isEmpty(); }
        /** Why it cannot be started: {message key, text}, or null. */
        public String[] getBlock() { return block; }
        /** Gaps as one line of text ("Section 1 (empty), Section 3 (absent)"), English words. */
        String gapsText() { return String.join(", ", gaps); }
    }

    /** The coverage of one roster as it stands now (sections, idle times and driver spots read here). */
    private Coverage coverageIn(Connection conn, RosterDay day) throws SQLException {
        ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
        List<ShiftBreak> breaks = usableBreaks(conn, day.getShiftCode());
        SectionList list = sections(conn, mainLine(conn, day.getLineId()), day, sc, breaks,
                dao.runningBreaks(conn, day.getRosterId()));
        List<com.ajinusa.aspire.model.DriverSpot> drivers = new DriverService(dataSource, clock)
                .spots(conn, day, bundle(conn, day.getLineId()), sc, breaks);
        return coverage(list, list.idle, drivers, sc, Settings.getInt(conn, Settings.ROSTER_MIN_START_PERCENT));
    }

    /** Works out the coverage of a roster (see {@link Coverage}). */
    static Coverage coverage(List<RosterSection> sections, List<int[]> idle,
                             List<com.ajinusa.aspire.model.DriverSpot> drivers, ShiftClock sc, int minPercent) {
        Coverage c = new Coverage();
        c.minPercent = minPercent;
        for (RosterSection s : sections) {
            if (!s.isNeeded()) {
                continue; // optional, inactive, or its line does not run today (roster groups)
            }
            c.spots++;
            boolean present = false;
            boolean pending = false;
            for (RosterEntry e : s.getEntries()) {
                present |= e.isPresent();
                pending |= e.getPlant() == null && !e.isOvertime() && !e.isSwap();
            }
            if (present) {
                c.covered++;
            } else {
                String kind = s.getEntries().isEmpty() ? "empty" : pending ? "pending" : "absent";
                c.gapList.add(new String[] {s.getLabel(), kind});
                c.gaps.add(s.getLabel() + " (" + kind + ")");
            }
        }
        for (com.ajinusa.aspire.model.DriverSpot d : drivers) {
            boolean present = false;
            for (com.ajinusa.aspire.model.DriverSpot.Row r : d.getRows()) {
                present |= r.isPresent();
            }
            if (!present) {
                c.gapList.add(new String[] {d.getLineName(), "driver"});
                c.gaps.add(d.getLineName() + " (no forklift driver)");
            }
        }
        if (!idle.isEmpty()) {
            List<String> times = new ArrayList<String>();
            for (int[] r : idle) {
                times.add(sc.text(r[0]) + "-" + sc.text(r[1]));
            }
            c.block = new String[] {"roster.crewIdle", String.join(", ", times)};
        } else if (c.isBelowMinimum()) {
            c.block = new String[] {"roster.coverageTooLow", c.getPercent() + "%", c.minPercent + "%",
                    c.covered + " / " + c.spots};
        }
        return c;
    }

    /**
     * Adds a person to a section of the roster for the whole shift.
     *
     * @param typed    what the TL typed: an employee ID, or a name (or part of one) that
     *                 matches exactly one active employee not on a roster yet
     * @param pickedId the employee picked from the "type ahead" list (null = use typed)
     * @return the employee added
     */
    public long add(final CurrentUser user, final long rosterId, final String typed, final Long pickedId,
                    final long sectionId) throws SQLException {
        if (pickedId == null && (typed == null || typed.trim().isEmpty())) {
            throw new UserException("roster.typeId");
        }
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                RosterDay day = editable(conn, user, rosterId);
                if (poolLocked(conn, day)) {
                    throw new UserException("crew.poolLocked");
                }
                SectionRow section = sectionOfRoster(conn, day, sectionId);
                requireSection(conn, user, day, section);
                UserRow worker = pickedId != null ? employeeDao.findUser(conn, pickedId) : resolve(conn, typed, day);
                if (worker == null || !worker.isActive()) {
                    throw new UserException("roster.noSuchEmployee", typed == null ? "" : typed.trim());
                }
                int length = shiftDao.clock(conn, day.getShiftCode()).length();
                // One person per section (owner, 2026-12-03): the person gets the part of the shift
                // where the section has room: the whole shift if nobody is on it; from 10:30 PM if
                // someone staying on overtime holds it until then; none = the section is full.
                int[] free = freeStretch(onSection(conn, day, section.getSectionId()), length, section.getMaxPeople());
                if (free == null) {
                    place(conn, day, worker.getEmployeeId(), REGULAR, 0, length, null); // "already on ..." comes first
                    throw new UserException(section.getMaxPeople() > 1 ? "roster.sectionFullTwo" : "roster.sectionFull",
                            section.getName());
                }
                place(conn, day, worker.getEmployeeId(), REGULAR, free[0], free[1], null);
                requireQualified(conn, day, section, worker.getEmployeeId());
                long added = dao.insertEntry(conn, day, worker.getEmployeeId(), section.getSectionId(), free[0],
                        free[1], REGULAR, NOT_MARKED, "MANUAL", user.getEmployeeId(), auditDao.now());
                putToWorkIfStarted(conn, user, day, worker.getEmployeeId(), added);
                if (bundle(conn, day.getLineId()).size() > 1) {
                    // Shared crew: this is also their place on that line's tab.
                    dao.setPlan(conn, rosterId, unitOf(conn, day, section.getLineId()), worker.getEmployeeId(),
                            section.getSectionId(), user.getEmployeeId(), auditDao.now());
                }
                auditIfConfirmed(conn, user, day, "Employee " + worker.getAssociateId() + " added to section "
                        + section.getSectionCode());
                return worker.getEmployeeId();
            }
        });
    }

    /** Someone just added to a roster who has no certification on that section. */
    public static final class ToCertify implements java.io.Serializable {
        private static final long serialVersionUID = 1L;
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final long sectionId;
        private final String sectionName;
        private final String stationNames;
        private final boolean pending;

        ToCertify(long employeeId, String associateId, String name, long sectionId, String sectionName,
                  String stationNames, boolean pending) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.sectionId = sectionId;
            this.sectionName = sectionName;
            this.stationNames = stationNames;
            this.pending = pending;
        }

        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        public long getSectionId() { return sectionId; }
        public String getSectionName() { return sectionName; }
        public String getStationNames() { return stationNames; }
        /** An assessment is already waiting for approval (nothing to record now). */
        public boolean isPending() { return pending; }
    }

    /**
     * Of the people just added ({employeeId, sectionId} pairs), the ones with NO
     * certification on that section (none, or only an expired one, on the roster's work
     * date). Shown in the pop-up after "Add all" (owner, 2026-11-30): certify on the spot
     * or later. NON-CRITICAL sections only (owner, 2026-12-03): on a critical section an
     * uncertified person keeps the yellow flag and the "Assess" button, but no pop-up.
     * Certifications belong to the person, not to the roster: removing or
     * moving the person later does not touch them.
     */
    public List<ToCertify> toCertify(long rosterId, List<long[]> added) throws SQLException {
        List<ToCertify> out = new ArrayList<ToCertify>();
        if (added.isEmpty()) {
            return out;
        }
        try (Connection conn = dataSource.getConnection()) {
            RosterDay day = dao.find(conn, rosterId);
            if (day == null) {
                return out;
            }
            Set<Long> sectionIds = new LinkedHashSet<Long>();
            for (long[] a : added) {
                sectionIds.add(a[1]);
            }
            Set<String> certified = new HashSet<String>();
            for (RosterDao.ActiveCert c : dao.activeCerts(conn, sectionIds)) {
                if (c.expiresOn == null || !c.expiresOn.isBefore(day.getWorkDate())) {
                    certified.add(c.employeeId + ":" + c.sectionId);
                }
            }
            com.ajinusa.aspire.dao.CertificationDao certDao = new com.ajinusa.aspire.dao.CertificationDao();
            for (long[] a : added) {
                if (certified.contains(a[0] + ":" + a[1])) {
                    continue;
                }
                UserRow w = employeeDao.findUser(conn, a[0]);
                SectionRow s = structureDao.findSection(conn, a[1]);
                if (w == null || s == null || s.isCritical()) {
                    continue; // critical sections: no certifying on the spot (owner, 2026-12-03)
                }
                out.add(new ToCertify(w.getEmployeeId(), w.getAssociateId(), w.getLastName() + ", " + w.getFirstName(),
                        s.getSectionId(), s.getName(), s.getStationNames(),
                        certDao.count(conn, a[0], a[1], "PENDING") > 0));
            }
        }
        return out;
    }

    /**
     * The active employee a typed text means: an employee ID (also the "1234 · Name"
     * the list fills in), else a name or part of one that matches exactly one active
     * employee who is not on a roster yet for this date + shift. Several such matches:
     * asks to pick from the list. Only people already on a roster match: the first of
     * them (so the caller says where they are). None: null.
     */
    private UserRow resolve(Connection conn, String typed, RosterDay day) throws SQLException {
        String text = typed.trim();
        int dot = text.indexOf('·');
        String idPart = dot > 0 ? text.substring(0, dot).trim() : text;
        EmployeeDao.Account account = employeeDao.findAccountByAssociateId(conn, AssociateIds.normalize(idPart));
        if (account != null && "ACTIVE".equals(account.status)) {
            return employeeDao.findUser(conn, account.employeeId);
        }
        List<UserRow> matches = candidates(conn, text);
        // Taken = already on THIS roster (owner, 2026-12-04: other lines' rosters do not block).
        Set<Long> taken = new HashSet<Long>();
        for (RosterEntry e : dao.entries(conn, day.getRosterId())) {
            if (REGULAR.equals(e.getKind())) {
                taken.add(e.getEmployeeId());
            }
        }
        List<UserRow> free = new ArrayList<UserRow>();
        for (UserRow w : matches) {
            if (!taken.contains(w.getEmployeeId())) {
                free.add(w);
            }
        }
        if (free.size() > 1) {
            throw new UserException("roster.severalMatch", text);
        }
        if (free.size() == 1) {
            return free.get(0);
        }
        return matches.isEmpty() ? null : matches.get(0);
    }

    /**
     * Changes one slot: its section and its from-to times ("HH:MM", inside the shift).
     * The person's other slots must not overlap the new times.
     */
    public void update(final CurrentUser user, final long assignmentId, final long sectionId, final String fromText,
                       final String toText) throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                RosterEntry e = entryOf(conn, assignmentId);
                RosterDay day = editable(conn, user, e.getRosterId());
                ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
                int from = sc.minutes(fromText, false);
                int to = sc.minutes(toText, true);
                if (from < 0 || to < 0 || to <= from) {
                    throw new UserException("roster.badTimes", sc.text(0), sc.text(sc.length()));
                }
                requireEntry(conn, user, day, e);
                SectionRow section = sectionOfRoster(conn, day, sectionId);
                requireSection(conn, user, day, section);
                if (e.getSectionId() == sectionId && e.getSlotStart() == from && e.getSlotEnd() == to) {
                    return null;
                }
                place(conn, day, e.getEmployeeId(), e.getKind(), from, to, assignmentId);
                if (e.getSectionId() != sectionId) {
                    requireQualified(conn, day, section, e.getEmployeeId());
                }
                if (REGULAR.equals(e.getKind())) {
                    requireRoom(conn, day, section, from, to, assignmentId);
                }
                dao.updateSlot(conn, assignmentId, sectionId, from, to, user.getEmployeeId(), auditDao.now());
                auditIfConfirmed(conn, user, day, "Employee " + e.getAssociateId() + " now on section "
                        + section.getSectionCode() + " " + sc.text(from) + "-" + sc.text(to));
                return null;
            }
        });
    }

    /**
     * Rotation: from a time inside a person's slot, the person moves to another section
     * (or leaves the line: toSectionId null) and, optionally, someone else takes their
     * place on the section until the end of the slot. One step, one transaction.
     */
    public void rotate(final CurrentUser user, final long assignmentId, final String atText, final Long toSectionId,
                       final String replacementTyped, final Long replacementPick) throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                RosterEntry e = entryOf(conn, assignmentId);
                if (!REGULAR.equals(e.getKind())) {
                    throw new UserException("error.invalidInput");
                }
                RosterDay day = editable(conn, user, e.getRosterId());
                requireEntry(conn, user, day, e);
                ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
                int at = sc.minutes(atText, false);
                if (at <= e.getSlotStart() || at >= e.getSlotEnd()) {
                    throw new UserException("roster.badRotateTime", sc.text(e.getSlotStart()), sc.text(e.getSlotEnd()));
                }
                // Neither a new section nor a replacement = the person simply leaves at that time.
                boolean hasReplacement = replacementPick != null
                        || (replacementTyped != null && !replacementTyped.trim().isEmpty());
                StringBuilder what = new StringBuilder("Rotation at " + sc.text(at) + ": employee "
                        + e.getAssociateId());
                int end = e.getSlotEnd();
                dao.updateSlot(conn, assignmentId, e.getSectionId(), e.getSlotStart(), at, user.getEmployeeId(),
                        auditDao.now());
                if (toSectionId != null) {
                    SectionRow to = sectionOfRoster(conn, day, toSectionId);
                    requireSection(conn, user, day, to);
                    place(conn, day, e.getEmployeeId(), REGULAR, at, end, null);
                    if (to.getSectionId() != e.getSectionId()) {
                        requireQualified(conn, day, to, e.getEmployeeId());
                        requireRoom(conn, day, to, at, end, null);
                    }
                    dao.insertEntry(conn, day, e.getEmployeeId(), to.getSectionId(), at, end, REGULAR,
                            e.getSlotAttendance(), "ROTATION", user.getEmployeeId(), auditDao.now());
                    what.append(" moves to section ").append(to.getSectionCode());
                } else {
                    what.append(" leaves the line");
                }
                if (hasReplacement) {
                    UserRow r = replacementPick != null ? employeeDao.findUser(conn, replacementPick)
                            : resolve(conn, replacementTyped, day);
                    if (r == null || !r.isActive()) {
                        throw new UserException("roster.noSuchEmployee",
                                replacementTyped == null ? "" : replacementTyped.trim());
                    }
                    if (poolLocked(conn, day) && !onThisRoster(conn, day, r.getEmployeeId())) {
                        throw new UserException("crew.poolLocked");
                    }
                    place(conn, day, r.getEmployeeId(), REGULAR, at, end, null);
                    requireQualified(conn, day, structureDao.findSection(conn, e.getSectionId()), r.getEmployeeId());
                    long taken = dao.insertEntry(conn, day, r.getEmployeeId(), e.getSectionId(), at, end, REGULAR,
                            NOT_MARKED, "ROTATION", user.getEmployeeId(), auditDao.now());
                    putToWorkIfStarted(conn, user, day, r.getEmployeeId(), taken);
                    what.append("; employee ").append(r.getAssociateId()).append(" takes the place");
                }
                auditIfConfirmed(conn, user, day, what.toString());
                return null;
            }
        });
    }

    /**
     * Move / Swap (owner, 2026-12-05: an easier way to change people already placed, also from
     * the main line to a subline): one step, one transaction. The person of slot assignmentId
     * goes to section toSectionId of the same roster (main line or a subline); with
     * withAssignmentId (someone on that section) the two trade places.
     * wholeShift = their slots just change section (fixing a mistake); otherwise from NOW
     * (the shift start if it has not started): a slot running across now is split, the part
     * before stays where it was (the record), the rest moves. Attendance goes with the person.
     * Same rules as everywhere: the user manages both sections, critical sections take
     * qualified people only, a section never holds more people than it takes.
     * Returns who moved where (one or two people), for the message and the certify pop-up
     * (owner, 2026-12-05: same as after "Add all": no certification on the new section = assess).
     */
    public SwapResult swap(final CurrentUser user, final long assignmentId, final long toSectionId,
                           final Long withAssignmentId, final boolean wholeShift) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<SwapResult>() {
            @Override
            public SwapResult run(Connection conn) throws SQLException {
                RosterEntry a = entryOf(conn, assignmentId);
                if (!REGULAR.equals(a.getKind())) {
                    throw new UserException("error.invalidInput");
                }
                RosterDay day = editable(conn, user, a.getRosterId());
                requireEntry(conn, user, day, a);
                SectionRow to = sectionOfRoster(conn, day, toSectionId);
                requireSection(conn, user, day, to);
                if (to.getSectionId() == a.getSectionId()) {
                    throw new UserException("roster.swapSame");
                }
                SectionRow from = structureDao.findSection(conn, a.getSectionId());
                ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
                int t = wholeShift ? 0 : minutesNow(sc, day);
                if (!wholeShift && t >= sc.length()) {
                    throw new UserException("roster.swapShiftOver"); // ended: "Whole shift" fixes the record
                }
                if (!wholeShift && a.getSlotEnd() <= t) {
                    throw new UserException("roster.swapSlotOver", a.getName());
                }
                RosterEntry b = null;
                if (withAssignmentId != null) {
                    b = dao.entry(conn, withAssignmentId);
                    // Someone else changed the roster meanwhile: the pop-up was out of date.
                    if (b == null || b.getRosterId() != day.getRosterId() || !REGULAR.equals(b.getKind())
                            || b.getSectionId() != to.getSectionId() || b.getEmployeeId() == a.getEmployeeId()
                            || (!wholeShift && b.getSlotEnd() <= t)) {
                        throw new UserException("roster.swapChanged");
                    }
                }
                requireQualified(conn, day, to, a.getEmployeeId());
                if (b != null) {
                    requireQualified(conn, day, from, b.getEmployeeId());
                }
                dao.lockEmployee(conn, a.getEmployeeId());
                moveSlot(conn, user, day, a, to.getSectionId(), wholeShift ? -1 : t);
                if (b != null) {
                    dao.lockEmployee(conn, b.getEmployeeId());
                    moveSlot(conn, user, day, b, from.getSectionId(), wholeShift ? -1 : t);
                }
                // Room is checked once everyone is where they go (a swap passes through "full").
                roomAfter(conn, day, to, wholeShift ? a.getSlotStart() : Math.max(t, a.getSlotStart()), a.getSlotEnd());
                if (b != null) {
                    roomAfter(conn, day, from, wholeShift ? b.getSlotStart() : Math.max(t, b.getSlotStart()),
                            b.getSlotEnd());
                }
                StringBuilder what = new StringBuilder(wholeShift ? "Whole shift" : "From " + sc.text(t))
                        .append(": employee ").append(a.getAssociateId()).append(" section ")
                        .append(from.getSectionCode()).append(" -> ").append(to.getSectionCode());
                SwapResult out = new SwapResult(day.getRosterId());
                out.names.add(a.getName());
                out.moved.add(new long[] {a.getEmployeeId(), to.getSectionId()});
                if (b != null) {
                    what.append("; employee ").append(b.getAssociateId()).append(" section ")
                            .append(to.getSectionCode()).append(" -> ").append(from.getSectionCode()).append(" (swap)");
                    out.names.add(b.getName());
                    out.moved.add(new long[] {b.getEmployeeId(), from.getSectionId()});
                }
                auditIfConfirmed(conn, user, day, what.toString());
                return out;
            }
        });
    }

    /** What a Move / Swap did: names, and {employee, new section} per person moved. */
    public static final class SwapResult {
        private final long rosterId;
        private final List<String> names = new ArrayList<String>();
        private final List<long[]> moved = new ArrayList<long[]>();

        SwapResult(long rosterId) {
            this.rosterId = rosterId;
        }

        public long getRosterId() { return rosterId; }
        public List<String> getNames() { return names; }
        public List<long[]> getMoved() { return moved; }
    }

    /**
     * One slot to another section: all of it (at < 0, or at or before its start), or from
     * "at" (the slot is cut at "at" and a new slot runs on the other section to its end,
     * same attendance and mark).
     */
    private void moveSlot(Connection conn, CurrentUser user, RosterDay day, RosterEntry x, long sectionId, int at)
            throws SQLException {
        java.sql.Timestamp now = auditDao.now();
        if (at < 0 || at <= x.getSlotStart()) {
            dao.updateSlot(conn, x.getAssignmentId(), sectionId, x.getSlotStart(), x.getSlotEnd(),
                    user.getEmployeeId(), now);
            return;
        }
        dao.updateSlot(conn, x.getAssignmentId(), x.getSectionId(), x.getSlotStart(), at, user.getEmployeeId(), now);
        long id = dao.insertEntry(conn, day, x.getEmployeeId(), sectionId, at, x.getSlotEnd(), REGULAR,
                x.getSlotAttendance(), "ROTATION", user.getEmployeeId(), now);
        dao.updateEntryAttendance(conn, id, x.getSlotAttendance(), x.getSlotSource(), user.getEmployeeId(), now);
    }

    /** After the moves: the section holds no more people than it takes between from and to. */
    private void roomAfter(Connection conn, RosterDay day, SectionRow section, int from, int to) throws SQLException {
        if (to > from && peak(onSection(conn, day, section.getSectionId()), from, to) > section.getMaxPeople()) {
            throw new UserException(section.getMaxPeople() > 1 ? "roster.sectionFullTwo" : "roster.sectionFull",
                    section.getName());
        }
    }

    /**
     * Marks a person PRESENT, ABSENT or UNKNOWN (= pending again) from a roster: the person's ONE
     * mark for the day (owner, 2026-12-10), the same on every roster they are on and on the
     * attendance list. Marked present here while this roster is confirmed = they work here
     * from now (allocated; "Missing" on their other running rosters from then).
     */
    public void setAttendance(final CurrentUser user, final long assignmentId, final String attendance)
            throws SQLException {
        if (!("PRESENT".equals(attendance) || "ABSENT".equals(attendance) || "UNKNOWN".equals(attendance))) {
            throw new UserException("error.invalidInput");
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                RosterEntry e = entryOf(conn, assignmentId);
                RosterDay day = editable(conn, user, e.getRosterId());
                requireEntry(conn, user, day, e);
                if (!REGULAR.equals(e.getKind())) {
                    return null;
                }
                markPlant(conn, user.getEmployeeId(), day.getWorkDate(), day.getShiftCode(), e.getEmployeeId(),
                        "UNKNOWN".equals(attendance) ? null : attendance, "MANUAL", day);
                return null;
            }
        });
    }

    /**
     * Sets a person's ONE attendance mark for a work date + shift (owner, 2026-12-10: attendance
     * is a daily flag; where they work is the roster's business) and keeps the rosters in step:
     * <ul>
     *   <li>absent, or back to pending: they are allocated nowhere (no slot of theirs counts);</li>
     *   <li>present: if marked from a roster that is confirmed (the line started), they work
     *       there from now; else, if they are on exactly ONE confirmed running roster, there.
     *       On rosters not confirmed yet nothing is allocated: confirming does it.</li>
     * </ul>
     * Audited ATTENDANCE_MARK (and "overrides punch" when a clock-in mark is changed by hand).
     *
     * @param mark   PRESENT, ABSENT, or null = pending
     * @param source MANUAL, PUNCH or AUTO (both actorId null; AUTO = still pending at the deadline)
     * @param via    the roster it was marked from, or null (attendance list, clock-ins)
     * @return true if the mark changed
     */
    public boolean markPlant(Connection conn, Long actorId, LocalDate date, String shift, long employeeId,
                             String mark, String source, RosterDay via) throws SQLException {
        com.ajinusa.aspire.dao.AttendanceDao marks = new com.ajinusa.aspire.dao.AttendanceDao();
        String[] before = marks.markRow(conn, employeeId, date, shift);
        String was = before == null ? null : before[0];
        if (mark == null ? was == null : mark.equals(was) && source.equals(before[1])) {
            return false;
        }
        java.sql.Timestamp at = auditDao.now();
        if (mark == null) {
            marks.clearMark(conn, employeeId, date, shift);
        } else {
            marks.setMark(conn, employeeId, date, shift, mark, source, actorId, at);
        }
        if (!"PRESENT".equals(mark)) {
            // Not working anywhere today: no slot of theirs is allocated (or "missing") any more.
            for (RosterEntry o : dao.slotsOf(conn, date, shift, employeeId)) {
                if (REGULAR.equals(o.getKind()) && !o.isOvertime() && !o.isSwap()
                        && !("ABSENT".equals(o.getSlotAttendance()) && "NONE".equals(o.getSlotSource()))) {
                    dao.updateEntryAttendance(conn, o.getAssignmentId(), "ABSENT", "NONE", actorId, at);
                }
            }
        } else {
            RosterDay target = via != null && via.isConfirmed() ? via : null;
            if (target == null) {
                Set<Long> confirmed = new LinkedHashSet<Long>();
                Map<Long, RosterDay> days = new HashMap<Long, RosterDay>();
                for (RosterDay d : dao.forDay(conn, date, shift).values()) {
                    days.put(d.getRosterId(), d);
                }
                for (RosterEntry o : dao.slotsOf(conn, date, shift, employeeId)) {
                    RosterDay d = days.get(o.getRosterId());
                    if (REGULAR.equals(o.getKind()) && d != null && d.isConfirmed()) {
                        confirmed.add(d.getRosterId());
                    }
                }
                if (confirmed.size() == 1) {
                    target = days.get(confirmed.iterator().next());
                }
            }
            if (target != null) {
                allocate(conn, actorId, target, employeeId, allocFrom(conn, target));
            }
        }
        String who = employeeDao.findUser(conn, employeeId) == null ? String.valueOf(employeeId)
                : employeeDao.findUser(conn, employeeId).getAssociateId();
        String what = date + " " + shift + ": employee " + who + " attendance " + (was == null ? "PENDING" : was)
                + " -> " + (mark == null ? "PENDING" : mark)
                + ("PUNCH".equals(source) ? " (clock-in report)" : "")
                + ("AUTO".equals(source) ? " (still pending after the attendance deadline)" : "")
                + (before != null && "PUNCH".equals(before[1]) && "MANUAL".equals(source) ? " (overrides punch)" : "")
                + (via != null ? " (on " + rosterText(conn, via) + ")" : "");
        auditDao.log(conn, actorId, null, "ATTENDANCE_MARK", "EMPLOYEE", employeeId, what);
        return true;
    }

    /**
     * From when a person put to work on this roster now works there: the shift start before the
     * shift, now while it runs, the shift start again once it has ended (fixing the record).
     */
    private int allocFrom(Connection conn, RosterDay day) throws SQLException {
        ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
        int t = minutesNow(sc, day);
        return t >= sc.length() ? 0 : t;
    }

    /**
     * Allocates a person to this roster's line from a minute of the shift (owner, 2026-12-10):
     * their regular slots here from then are "working here" (a slot running across that minute
     * is cut there; the earlier part stays as it was), and on every OTHER running roster of the
     * date + shift their slots from then are "Missing" (working on this line): the place there
     * is empty and its alarm goes off. Audited ROSTER_EDIT on each other roster changed.
     */
    void allocate(Connection conn, Long actorId, RosterDay day, long employeeId, int from) throws SQLException {
        ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
        java.sql.Timestamp at = auditDao.now();
        Map<Long, RosterDay> days = new HashMap<Long, RosterDay>();
        for (RosterDay d : dao.forDay(conn, day.getWorkDate(), day.getShiftCode()).values()) {
            days.put(d.getRosterId(), d);
        }
        Map<Long, Integer> changedOn = new LinkedHashMap<Long, Integer>();
        String associateId = null;
        for (RosterEntry o : dao.slotsOf(conn, day.getWorkDate(), day.getShiftCode(), employeeId)) {
            associateId = o.getAssociateId();
            RosterDay other = days.get(o.getRosterId());
            boolean here = o.getRosterId() == day.getRosterId();
            if (other == null || other.isNotRunning() || !REGULAR.equals(o.getKind()) || o.isOvertime() || o.isSwap()
                    || o.getSlotEnd() <= from) {
                continue;
            }
            String want = here ? "PRESENT" : "ABSENT";
            if (want.equals(o.getSlotAttendance()) && "MANUAL".equals(o.getSlotSource())) {
                continue; // already so
            }
            long target = o.getAssignmentId();
            // A slot running across "from" is cut only when its earlier part means something
            // else (here: they worked on another line then; there: they worked there then).
            // Otherwise the whole slot takes the new state (e.g. a roster confirmed late: the
            // people placed and present on it worked there from the start).
            boolean keepEarlier = here
                    ? "ABSENT".equals(o.getSlotAttendance()) && "MANUAL".equals(o.getSlotSource())
                    : "PRESENT".equals(o.getSlotAttendance());
            if (o.getSlotStart() < from && keepEarlier) {
                // The earlier part stays as it was (the record); from then on, the new state.
                dao.updateSlot(conn, o.getAssignmentId(), o.getSectionId(), o.getSlotStart(), from, actorId, at);
                target = dao.insertEntry(conn, other, employeeId, o.getSectionId(), from, o.getSlotEnd(), REGULAR,
                        "ABSENT", "ROTATION", actorId, at);
            }
            dao.updateEntryAttendance(conn, target, want, "MANUAL", actorId, at);
            if (!here) {
                changedOn.merge(other.getRosterId(), 1, Integer::sum);
            }
        }
        for (Long rosterId : changedOn.keySet()) {
            RosterDay other = days.get(rosterId);
            auditDao.log(conn, actorId, null, "ROSTER_EDIT", "ROSTER", rosterId, rosterText(conn, other)
                    + ": employee " + associateId + " missing from " + sc.text(from)
                    + " (working on " + rosterText(conn, day) + ")");
        }
    }

    /**
     * Someone placed on a roster that is already confirmed (the line runs) and marked present
     * works there from now (owner, 2026-12-10): their new slot starts now (it cannot start
     * earlier: they were not here then), and they are allocated from then.
     */
    private void putToWorkIfStarted(Connection conn, CurrentUser user, RosterDay day, long employeeId,
                                    long assignmentId) throws SQLException {
        if (!day.isConfirmed()
                || !"PRESENT".equals(new com.ajinusa.aspire.dao.AttendanceDao().mark(conn, employeeId,
                        day.getWorkDate(), day.getShiftCode()))) {
            return;
        }
        RosterEntry e = dao.entry(conn, assignmentId);
        int from = allocFrom(conn, day);
        if (e.getSlotStart() < from && from < e.getSlotEnd()) {
            dao.updateSlot(conn, assignmentId, e.getSectionId(), from, e.getSlotEnd(), user.getEmployeeId(),
                    auditDao.now());
        }
        allocate(conn, user.getEmployeeId(), day, employeeId, Math.max(e.getSlotStart(), from));
    }

    /**
     * "Working here" (owner, 2026-12-10): a person marked present who is waiting on a confirmed
     * roster, or "Missing" because they work on another line, works on this line from now
     * (the other line shows them missing from then). They must be marked present first.
     */
    public void workHere(final CurrentUser user, final long assignmentId) throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                RosterEntry e = entryOf(conn, assignmentId);
                RosterDay day = editable(conn, user, e.getRosterId());
                requireEntry(conn, user, day, e);
                if (!e.isPlantPresent()) {
                    throw new UserException("roster.markPresentFirst", e.getName());
                }
                allocate(conn, user.getEmployeeId(), day, e.getEmployeeId(), allocFrom(conn, day));
                auditIfConfirmed(conn, user, day, "Employee " + e.getAssociateId() + " working here from "
                        + shiftDao.clock(conn, day.getShiftCode()).text(allocFrom(conn, day)));
                return null;
            }
        });
    }

    /**
     * A TL/SV who placed someone and then assessed them from the roster (certify pop-up after
     * "Add all", or the row's "Assess" button) has them in front of them (owner, 2026-12-04):
     * their place on that section of that roster is marked PRESENT, like the "Present" button
     * (same checks and audit). Not changed: already marked for the day (present, or absent: the
     * TL's own mark wins). A person not placed there, or a roster this user may not change, is
     * left alone: returns false, the assessment stands.
     */
    public boolean markPresentAfterAssess(CurrentUser user, long rosterId, long employeeId, long sectionId)
            throws SQLException {
        Long assignmentId = null;
        try (Connection conn = dataSource.getConnection()) {
            for (RosterEntry e : dao.entries(conn, rosterId)) {
                if (e.getEmployeeId() == employeeId && e.getSectionId() == sectionId && REGULAR.equals(e.getKind())
                        && e.getPlant() == null) {
                    assignmentId = e.getAssignmentId();
                    break;
                }
            }
        }
        if (assignmentId == null) {
            return false;
        }
        try {
            setAttendance(user, assignmentId, "PRESENT");
            return true;
        } catch (UserException e) {
            return false; // e.g. the roster is not this user's to change, or not running
        }
    }

    /**
     * Attendance pending becomes absent (owner, 2026-12-21: "pending people past 6:45 am or pm are
     * marked absent"): once ATTENDANCE_ABSENT_MINUTES (15) have passed since the shift started, and
     * while it runs, everyone placed on a running roster of this date + shift (sections or forklift)
     * who still has no mark is marked ABSENT, source AUTO, by nobody (ASPIRE). Same effect as the
     * Absent button; a TL / SV can still mark them present, and a clock-in report imported later
     * still turns them present (only MANUAL marks are kept by the import). Safe to call every
     * minute. Returns how many people were marked.
     */
    public int markPendingAbsent(final LocalDate date, final String shift) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                if (!shiftDao.isActive(conn, shift)) {
                    return 0;
                }
                ShiftClock sc = shiftDao.clock(conn, shift);
                LocalDateTime start = date.atStartOfDay().plusMinutes(sc.startOfDay());
                long into = java.time.Duration.between(start, LocalDateTime.now(clock)).toMinutes();
                int limit = Settings.getInt(conn, Settings.ATTENDANCE_ABSENT_MINUTES);
                if (into < limit || into >= sc.length()) {
                    return 0;
                }
                int n = 0;
                for (Long id : new com.ajinusa.aspire.dao.AttendanceDao().pendingPlaced(conn, date, shift)) {
                    if (markPlant(conn, null, date, shift, id, "ABSENT", "AUTO", null)) {
                        n++;
                    }
                }
                return n;
            }
        });
    }

    /** Minutes into the roster's shift now: before it = 0, after it = its length. */
    private int minutesNow(ShiftClock sc, RosterDay day) {
        LocalDateTime start = day.getWorkDate().atStartOfDay().plusMinutes(sc.startOfDay());
        long m = java.time.Duration.between(start, LocalDateTime.now(clock)).toMinutes();
        return (int) Math.max(0, Math.min(sc.length(), m));
    }

    /** Takes one slot off the roster. */
    public void remove(final CurrentUser user, final long assignmentId) throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                RosterEntry e = entryOf(conn, assignmentId);
                RosterDay day = editable(conn, user, e.getRosterId());
                requireEntry(conn, user, day, e);
                ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
                dao.deleteEntry(conn, assignmentId);
                if (!onThisRoster(conn, day, e.getEmployeeId())) {
                    dao.deletePlans(conn, day.getRosterId(), e.getEmployeeId()); // left the crew: no places either
                }
                auditIfConfirmed(conn, user, day, "Employee " + e.getAssociateId() + " removed ("
                        + e.getKind().toLowerCase() + " " + sc.text(e.getSlotStart()) + "-" + sc.text(e.getSlotEnd())
                        + ", was " + e.getAttendance() + ")");
                return null;
            }
        });
    }

    /**
     * "Clear roster" (owner, 2026-12-01): takes everyone off a roster that is not confirmed
     * yet, so the TL can start over (e.g. the copy from yesterday was wrong). Only the
     * sections this person may change (a subline with its own TL stays as it is; ADMIN:
     * all). A confirmed roster is the record of who worked and cannot be cleared.
     * Certifications are not touched. Returns how many slots were removed.
     */
    public int clear(final CurrentUser user, final long rosterId) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                // The ONLY way a roster is emptied (owner, 2026-12-10), also one marked
                // "won’t start now" (it keeps its people otherwise).
                RosterDay day = editable(conn, user, rosterId, true);
                // Rosters are recorded as done by themselves now (owner, 2026-12-05), so a done
                // roster can still be cleared while its shift runs; once the shift has ended it
                // is the record of who worked.
                ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
                boolean ended = !LocalDateTime.now(clock).isBefore(
                        day.getWorkDate().atStartOfDay().plusMinutes(sc.startOfDay() + sc.length()));
                if (day.isConfirmed() && ended) {
                    throw new UserException("roster.clearConfirmed");
                }
                int removed = 0;
                Set<Long> people = new HashSet<Long>();
                for (RosterEntry e : dao.entries(conn, rosterId)) {
                    SectionRow s = structureDao.findSection(conn, e.getSectionId());
                    if (s != null && mayChangeSection(conn, user, day.getLineId(), s.getLineId(), day.getShiftCode())) {
                        dao.deleteEntry(conn, e.getAssignmentId());
                        people.add(e.getEmployeeId());
                        removed++;
                    }
                }
                for (Long p : people) {
                    if (!onThisRoster(conn, day, p)) {
                        dao.deletePlans(conn, rosterId, p); // shared crews: their places go too
                    }
                }
                if (removed > 0) {
                    auditDao.log(conn, user.getEmployeeId(), null, "ROSTER_CLEAR", "ROSTER", rosterId,
                            rosterText(conn, day) + ": cleared, " + people.size() + " people taken off ("
                            + removed + " slots)");
                }
                return removed;
            }
        });
    }

    /**
     * "Confirm roster · Start line" (owner, 2026-12-10; replaces the roster that was "complete"
     * by itself): the TL / SV of the line (or ADMIN) says the placements are where people really
     * work. It does not have to be 100 % covered (owner, 2026-12-10): refused only below
     * ROSTER_MIN_START_PERCENT of its spots covered ({@link #coverage}); with spots empty, absent
     * or attendance pending (or no forklift driver present) above that, the person must say OK
     * ({@code acceptGaps}; else `roster.confirmGapsAsk`). Then everyone marked present on it is
     * ALLOCATED to the line (from the shift start if confirmed before it, else from now): their
     * other running rosters show them "Missing" from then. People still pending are allocated
     * when marked present later. Late = after the deadline. Returns the line's name.
     */
    public String confirm(final CurrentUser user, final long rosterId) throws SQLException {
        return confirm(user, rosterId, false);
    }

    /** As {@link #confirm(CurrentUser, long)}; {@code acceptGaps} = the person agreed to start with gaps. */
    public String confirm(final CurrentUser user, final long rosterId, final boolean acceptGaps) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<String>() {
            @Override
            public String run(Connection conn) throws SQLException {
                RosterDay day = editable(conn, user, rosterId);
                if (day.isConfirmed()) {
                    throw new UserException("roster.alreadyConfirmed");
                }
                dao.lock(conn, rosterId);
                LocalDateTime deadline = confirmDeadline(conn, day.getWorkDate(), day.getShiftCode());
                boolean isLate = late(day, deadline);
                ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
                Coverage cov = coverageIn(conn, day);
                if (cov.getBlock() != null) {
                    throw new UserException(cov.getBlock()[0],
                            (Object[]) java.util.Arrays.copyOfRange(cov.getBlock(), 1, cov.getBlock().length));
                }
                if (cov.isGaps() && !acceptGaps) {
                    throw new UserException("roster.confirmGapsAsk", cov.getPercent() + "%");
                }
                if (dao.confirm(conn, rosterId, user.getEmployeeId(), auditDao.now()) != 1) {
                    throw new UserException("roster.alreadyConfirmed");
                }
                day = dao.find(conn, rosterId);
                int from = allocFrom(conn, day);
                Set<Long> people = new HashSet<Long>();
                Set<Long> working = new LinkedHashSet<Long>();
                for (RosterEntry e : dao.entries(conn, rosterId)) {
                    if (REGULAR.equals(e.getKind())) {
                        people.add(e.getEmployeeId());
                        // Present and not working on another line at the moment: they work here.
                        if (e.isPlantPresent() && !e.isMissing() && e.getSlotEnd() > from) {
                            working.add(e.getEmployeeId());
                        }
                    }
                }
                for (Long p : working) {
                    allocate(conn, user.getEmployeeId(), day, p, from);
                }
                auditDao.log(conn, user.getEmployeeId(), null, "ROSTER_CONFIRM", "ROSTER", rosterId,
                        rosterText(conn, day) + ": confirmed, line started, " + people.size() + " people ("
                        + working.size() + " working here from " + sc.text(from) + "); "
                        + cov.getCovered() + " of " + cov.getSpots() + " spots covered (" + cov.getPercent() + "%)"
                        + (cov.isGaps() ? ", started with gaps agreed: " + cov.gapsText() : "")
                        + (isLate ? "; LATE: due " + day.getWorkDate() + " " + clockText(deadline) : ""));
                return structureDao.findLine(conn, day.getLineId()).getName();
            }
        });
    }

    /** Says whether the line keeps running during a break window (default: it stops). */
    public void setRunning(final CurrentUser user, final long rosterId, final long breakId, final boolean running)
            throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                RosterDay day = editable(conn, user, rosterId);
                ShiftBreak b = breakOf(conn, day, breakId);
                dao.setRunning(conn, rosterId, breakId, running);
                auditIfConfirmed(conn, user, day, "Line " + (running ? "runs" : "stops") + " during break "
                        + b.getStartTime() + "-" + b.getEndTime());
                return null;
            }
        });
    }

    // ================================================================ lunch cover planner

    /** A line that can lend people for a break window (its line stops then). */
    public static final class Lender {
        private final long rosterId;
        private final String lineName;
        private final int present;
        private final boolean chosen;
        private int used;

        Lender(long rosterId, String lineName, int present, boolean chosen) {
            this.rosterId = rosterId;
            this.lineName = lineName;
            this.present = present;
            this.chosen = chosen;
        }

        public long getRosterId() { return rosterId; }
        public String getLineName() { return lineName; }
        /** People on that line at the start of the window, not marked absent. */
        public int getPresent() { return present; }
        public boolean isChosen() { return chosen; }
        /** How many the plan takes from this line. */
        public int getUsed() { return used; }
    }

    /** One place to fill during the window, with the suggested person (or none). */
    public static final class Suggestion {
        private final SectionRow section;
        private final String sectionLineName;
        private final boolean critical;
        private final Long employeeId;
        private final String associateId;
        private final String name;
        private final String fromLine;
        private final String levelCode;
        private final int days;
        private final String lastDay;

        Suggestion(SectionRow section, String sectionLineName, boolean critical, Long employeeId, String associateId,
                   String name, String fromLine, String levelCode, int days, String lastDay) {
            this.section = section;
            this.sectionLineName = sectionLineName;
            this.critical = critical;
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.fromLine = fromLine;
            this.levelCode = levelCode;
            this.days = days;
            this.lastDay = lastDay;
        }

        public SectionRow getSection() { return section; }
        public String getSectionLineName() { return sectionLineName; }
        public boolean isCritical() { return critical; }
        /** null = nobody suitable is available. */
        public Long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        public String getFromLine() { return fromLine; }
        public String getLevelCode() { return levelCode; }
        public boolean isNeedsSupervision() { return "L".equals(levelCode); }
        /** Days worked on this section in the last 12 months (confirmed rosters). */
        public int getDays() { return days; }
        /** Last day worked on this section ("" = never). */
        public String getLastDay() { return lastDay; }
    }

    /** The planner's answer for one roster and break window. */
    public static final class CoverPlan {
        private final RosterView roster;
        private final ShiftBreak brk;
        private final boolean running;
        private final List<Lender> lenders;
        private final List<Suggestion> suggestions;

        CoverPlan(RosterView roster, ShiftBreak brk, boolean running, List<Lender> lenders,
                  List<Suggestion> suggestions) {
            this.roster = roster;
            this.brk = brk;
            this.running = running;
            this.lenders = lenders;
            this.suggestions = suggestions;
        }

        public RosterView getRoster() { return roster; }
        public ShiftBreak getWindow() { return brk; }
        public boolean isRunning() { return running; }
        public List<Lender> getLenders() { return lenders; }
        public List<Suggestion> getSuggestions() { return suggestions; }

        public int getFilled() {
            int n = 0;
            for (Suggestion s : suggestions) {
                n += s.getEmployeeId() != null ? 1 : 0;
            }
            return n;
        }
    }

    /**
     * Suggests who covers each place of a line during a break window, from the crews of
     * the chosen lending lines (lines that stop during the window).
     *
     * Places: for each section, as many as the crew on it at the start of the window
     * (for a critical section at least its minimum of qualified people), minus cover
     * already planned. People: on a lending line's roster at the start of the window,
     * not marked absent, not covering somewhere else already. For each place (critical
     * sections first) the best free person: certified U/O on that section first, then
     * L ("with supervision"); among those, who worked that section most recently, then
     * most often. People with neither are never suggested.
     *
     * @param lendingRosterIds rosters to take people from; null = every line that stops
     */
    public CoverPlan coverPlan(CurrentUser user, long rosterId, long breakId, Collection<Long> lendingRosterIds)
            throws SQLException {
        RosterView view;
        try (Connection conn = dataSource.getConnection()) {
            RosterDay day = dao.find(conn, rosterId);
            if (day == null) {
                throw new UserException("error.notFound.text");
            }
            view = view(user, day.getLineId(), day.getWorkDate(), day.getShiftCode());
        }
        if (!view.isCanEdit()) {
            throw new UserException(NOT_ALLOWED);
        }
        try (Connection conn = dataSource.getConnection()) {
            RosterDay day = view.getDay();
            ShiftBreak b = breakOf(conn, day, breakId);
            int at = b.getStartMin();
            boolean running = dao.runningBreaks(conn, rosterId).contains(breakId);

            // Lending lines: every other roster of the day whose line stops during the window.
            Map<Long, String> lineNames = lineNames(conn);
            List<RosterEntry> daySlots = dao.slotsOfDay(conn, day.getWorkDate(), day.getShiftCode());
            Map<Long, RosterDay> days = dao.forDay(conn, day.getWorkDate(), day.getShiftCode());
            Set<Long> busyCovering = new HashSet<Long>();
            for (RosterEntry e : daySlots) {
                if (COVER.equals(e.getKind()) && e.getSlotStart() < b.getEndMin() && e.getSlotEnd() > at) {
                    busyCovering.add(e.getEmployeeId());
                }
            }
            List<Lender> lenders = new ArrayList<Lender>();
            Map<Long, Lender> lenderByRoster = new HashMap<Long, Lender>();
            Map<Long, RosterEntry> pool = new LinkedHashMap<Long, RosterEntry>(); // employee -> home slot
            for (RosterDay other : days.values()) {
                if (other.getRosterId() == rosterId || dao.runningBreaks(conn, other.getRosterId()).contains(breakId)) {
                    continue;
                }
                boolean chosen = lendingRosterIds == null || lendingRosterIds.contains(other.getRosterId());
                Set<Long> present = new HashSet<Long>();
                for (RosterEntry e : daySlots) {
                    if (e.getRosterId() == other.getRosterId() && REGULAR.equals(e.getKind()) && e.covers(at)
                            && !e.isAbsent()) {
                        present.add(e.getEmployeeId());
                        if (chosen && !busyCovering.contains(e.getEmployeeId())) {
                            pool.put(e.getEmployeeId(), e);
                        }
                    }
                }
                Lender l = new Lender(other.getRosterId(), lineNames.get(other.getLineId()), present.size(), chosen);
                lenders.add(l);
                lenderByRoster.put(other.getRosterId(), l);
            }
            lenders.sort(Comparator.comparing(Lender::getLineName, String.CASE_INSENSITIVE_ORDER));

            // Places to fill, critical sections first.
            List<RosterSection> places = new ArrayList<RosterSection>(view.getSections());
            // Only sections this user manages (a subline with its own TL plans its own cover).
            places.removeIf(s -> !s.getSection().isActive() || !s.isEditable());
            places.sort((x, y) -> Boolean.compare(y.getSection().isCritical(), x.getSection().isCritical()));
            Set<Long> sectionIds = new LinkedHashSet<Long>();
            for (RosterSection s : places) {
                sectionIds.add(s.getSection().getSectionId());
            }
            Map<String, RosterDao.ActiveCert> certs = new HashMap<String, RosterDao.ActiveCert>();
            for (RosterDao.ActiveCert c : dao.activeCerts(conn, sectionIds)) {
                certs.put(c.employeeId + ":" + c.sectionId, c);
            }
            Map<String, RosterDao.Experience> exp = new HashMap<String, RosterDao.Experience>();
            for (RosterDao.Experience x : dao.experience(conn, sectionIds, day.getWorkDate().minusMonths(EXPERIENCE_MONTHS))) {
                exp.put(x.employeeId + ":" + x.sectionId, x);
            }

            Set<Long> used = new HashSet<Long>();
            List<Suggestion> suggestions = new ArrayList<Suggestion>();
            for (RosterSection s : places) {
                SectionRow sec = s.getSection();
                Set<Long> crew = new HashSet<Long>();
                for (RosterEntry e : s.getEntries()) {
                    if (e.covers(at) && !e.isAbsent()) {
                        crew.add(e.getEmployeeId());
                    }
                }
                int need = crew.size();
                if (sec.isCritical()) {
                    need = Math.max(need, sec.getNeedOnRoster());
                }
                for (RosterEntry c : s.getCovers()) {
                    need -= c.getSlotStart() < b.getEndMin() && c.getSlotEnd() > at ? 1 : 0;
                }
                for (int i = 0; i < need; i++) {
                    RosterEntry best = null;
                    int bestRank = 9;
                    RosterDao.Experience bestExp = null;
                    for (RosterEntry p : pool.values()) {
                        if (used.contains(p.getEmployeeId())) {
                            continue;
                        }
                        RosterDao.ActiveCert c = certs.get(p.getEmployeeId() + ":" + sec.getSectionId());
                        boolean expired = c != null && c.expiresOn != null && c.expiresOn.isBefore(day.getWorkDate());
                        // Critical sections: U/O only (owner, 2026-12-03); others: U/O, then L.
                        int rank = c == null || expired ? 9 : c.qualified ? 0
                                : "L".equals(c.levelCode) && !sec.isCritical() ? 1 : 9;
                        if (rank == 9) {
                            continue;
                        }
                        RosterDao.Experience x = exp.get(p.getEmployeeId() + ":" + sec.getSectionId());
                        if (best == null || rank < bestRank || (rank == bestRank && better(x, bestExp))) {
                            best = p;
                            bestRank = rank;
                            bestExp = x;
                        }
                    }
                    if (best == null) {
                        suggestions.add(new Suggestion(sec, s.getLineName(), sec.isCritical(), null, null, null, null,
                                null, 0, ""));
                        continue;
                    }
                    used.add(best.getEmployeeId());
                    Lender from = lenderByRoster.get(best.getRosterId());
                    from.used++;
                    RosterDao.ActiveCert c = certs.get(best.getEmployeeId() + ":" + sec.getSectionId());
                    suggestions.add(new Suggestion(sec, s.getLineName(), sec.isCritical(), best.getEmployeeId(),
                            best.getAssociateId(), best.getName(), from.getLineName(), c.levelCode,
                            bestExp == null ? 0 : bestExp.days, bestExp == null ? "" : bestExp.lastDay.toString()));
                }
            }
            return new CoverPlan(view, b, running, lenders, suggestions);
        }
    }

    /** Experience a better than b: worked more recently, then more often. */
    private static boolean better(RosterDao.Experience a, RosterDao.Experience b) {
        if (a == null) {
            return false;
        }
        if (b == null) {
            return true;
        }
        int c = a.lastDay.compareTo(b.lastDay);
        return c != 0 ? c > 0 : a.days > b.days;
    }

    /**
     * Accepts cover for a break window: the line runs during the window, and each
     * (section -> person) gets a COVER slot for the whole window. All or nothing.
     *
     * @param picks section_id -> employee_id
     */
    public void acceptCover(final CurrentUser user, final long rosterId, final long breakId,
                            final Map<Long, List<Long>> picks) throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                RosterDay day = editable(conn, user, rosterId);
                ShiftBreak b = breakOf(conn, day, breakId);
                dao.setRunning(conn, rosterId, breakId, true);
                List<String> done = new ArrayList<String>();
                for (Map.Entry<Long, List<Long>> pick : picks.entrySet()) {
                    SectionRow section = sectionOfRoster(conn, day, pick.getKey());
                    requireSection(conn, user, day, section);
                    for (Long employeeId : pick.getValue()) {
                        UserRow w = employeeDao.findUser(conn, employeeId);
                        if (w == null || !w.isActive()) {
                            throw new UserException("roster.noSuchEmployee", String.valueOf(employeeId));
                        }
                        place(conn, day, employeeId, COVER, b.getStartMin(), b.getEndMin(), null);
                        requireQualified(conn, day, section, employeeId);
                        dao.insertEntry(conn, day, employeeId, section.getSectionId(), b.getStartMin(), b.getEndMin(),
                                COVER, "PRESENT", "COVER", user.getEmployeeId(), auditDao.now());
                        done.add(w.getAssociateId() + " on " + section.getSectionCode());
                    }
                }
                auditDao.log(conn, user.getEmployeeId(), null, "ROSTER_COVER", "ROSTER", rosterId,
                        rosterText(conn, day) + ": runs during break " + b.getStartTime() + "-" + b.getEndTime()
                        + "; cover " + (done.isEmpty() ? "none" : String.join(", ", done)));
                return null;
            }
        });
    }

    // ================================================================ move crew (shared crews)

    /** A line's own roster that still has people although the line shares a crew. */
    public static final class OwnRoster {
        private final String lineName;
        private final int slots;

        OwnRoster(String lineName, int slots) {
            this.lineName = lineName;
            this.slots = slots;
        }

        public String getLineName() { return lineName; }
        public int getSlots() { return slots; }
    }

    /** One person the crew move can take to the other line. */
    public static final class CrewMoveRow {
        private final RosterEntry entry;
        private final String fromSection;
        private final String fromLine;
        private final Long suggestedSectionId;
        private final boolean fromHistory;

        CrewMoveRow(RosterEntry entry, String fromSection, String fromLine, Long suggestedSectionId,
                    boolean fromHistory) {
            this.entry = entry;
            this.fromSection = fromSection;
            this.fromLine = fromLine;
            this.suggestedSectionId = suggestedSectionId;
            this.fromHistory = fromHistory;
        }

        public RosterEntry getEntry() { return entry; }
        public String getFromSection() { return fromSection; }
        public String getFromLine() { return fromLine; }
        /** Section ASPIRE suggests on the target line (null = none, the TL picks). */
        public Long getSuggestedSectionId() { return suggestedSectionId; }
        /** The suggestion is where they worked there before (else just a free section). */
        public boolean isFromHistory() { return fromHistory; }
    }

    /** What the "Move crew" page shows. */
    public static final class CrewMove {
        private final RosterView roster;
        private final LineRow target;
        private final String atText;
        private final List<CrewMoveRow> rows;
        private final List<RosterSection> targetSections;

        CrewMove(RosterView roster, LineRow target, String atText, List<CrewMoveRow> rows,
                 List<RosterSection> targetSections) {
            this.roster = roster;
            this.target = target;
            this.atText = atText;
            this.rows = rows;
            this.targetSections = targetSections;
        }

        public RosterView getRoster() { return roster; }
        public LineRow getTarget() { return target; }
        /** "HH:mm" (24-hour, for the time box). */
        public String getAtText() { return atText; }
        public List<CrewMoveRow> getRows() { return rows; }
        /** Sections of the target line (and its sublines) the user may place people on. */
        public List<RosterSection> getTargetSections() { return targetSections; }
        /** Roster not confirmed yet: this only chooses the line where the crew starts. */
        public boolean isStarting() { return !roster.getDay().isConfirmed(); }
    }

    /**
     * "Move crew" (owner, 2026-12-03): on a shared-crew roster the whole crew (mostly) moves
     * from one line to another, in any order and as often as needed (A -> B -> A ...). Lists
     * everyone placed at that time on the OTHER lines of the roster, each with a suggested
     * section on the target line: where they worked there most recently (confirmed rosters,
     * 12 months), else the first section nobody else is suggested for.
     *
     * @param atText "HH:mm"; null = now if this roster is the shift running now, else the shift start
     */
    public CrewMove crewMove(CurrentUser user, long rosterId, long toLineId, String atText,
                             com.ajinusa.aspire.model.ShiftMoment now) throws SQLException {
        RosterView view;
        try (Connection conn = dataSource.getConnection()) {
            RosterDay day = dao.find(conn, rosterId);
            if (day == null) {
                throw new UserException("error.notFound.text");
            }
            view = view(user, day.getLineId(), day.getWorkDate(), day.getShiftCode());
        }
        if (!view.isCanEdit()) {
            throw new UserException(NOT_ALLOWED);
        }
        try (Connection conn = dataSource.getConnection()) {
            RosterDay day = view.getDay();
            ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
            Set<Long> targetLines = crewTarget(conn, day, toLineId);
            int at;
            if (!day.isConfirmed()) {
                at = 0; // not confirmed yet: only "Start on <line>" (see startOrConfirmed)
            } else if (atText == null) {
                boolean running = now != null && day.getShiftCode().equals(now.getShiftCode())
                        && day.getWorkDate().equals(now.getWorkDate());
                at = running ? Math.min(now.getMinutesIn(), sc.length() - 1) : 0;
            } else {
                at = crewTime(sc, atText);
            }
            List<RosterSection> targets = new ArrayList<RosterSection>();
            Set<Long> targetIds = new LinkedHashSet<Long>();
            for (RosterSection s : view.getSections()) {
                if (targetLines.contains(s.getSection().getLineId()) && s.getSection().isActive() && s.isEditable()) {
                    targets.add(s);
                    targetIds.add(s.getSection().getSectionId());
                }
            }
            // Where each person worked on the target line before.
            Map<Long, RosterDao.Experience> best = new HashMap<Long, RosterDao.Experience>();
            for (RosterDao.Experience x : dao.experience(conn, targetIds,
                    day.getWorkDate().minusMonths(EXPERIENCE_MONTHS))) {
                if (better(x, best.get(x.employeeId))) {
                    best.put(x.employeeId, x);
                }
            }
            List<CrewMoveRow> rows = new ArrayList<CrewMoveRow>();
            Set<Long> suggested = new HashSet<Long>();
            List<RosterEntry> movers = new ArrayList<RosterEntry>();
            Map<Long, RosterSection> blockOf = new HashMap<Long, RosterSection>();
            for (RosterSection s : view.getSections()) {
                if (targetLines.contains(s.getSection().getLineId()) || !s.isEditable()) {
                    continue; // already on the target line, or not this user's to move
                }
                for (RosterEntry e : s.getEntries()) {
                    if (e.covers(at)) {
                        movers.add(e);
                        blockOf.put(e.getAssignmentId(), s);
                    }
                }
            }
            // Their place on that line's tab first (owner, 2026-12-03), then where they worked
            // there before; the others get the sections left over.
            Map<Long, Long> planned = new HashMap<Long, Long>();
            for (com.ajinusa.aspire.model.CrewPlan p : dao.plans(conn, rosterId)) {
                if (p.getLineId() == toLineId && targetIds.contains(p.getSectionId())) {
                    planned.put(p.getEmployeeId(), p.getSectionId());
                }
            }
            Map<Long, Long> pick = new HashMap<Long, Long>();
            for (RosterEntry e : movers) {
                Long p = planned.get(e.getEmployeeId());
                RosterDao.Experience x = best.get(e.getEmployeeId());
                Long s = p != null ? p : x != null ? Long.valueOf(x.sectionId) : null;
                if (s != null) {
                    pick.put(e.getAssignmentId(), s);
                    suggested.add(s);
                }
            }
            for (RosterEntry e : movers) {
                if (pick.containsKey(e.getAssignmentId())) {
                    continue;
                }
                for (Long id : targetIds) {
                    if (!suggested.contains(id)) {
                        pick.put(e.getAssignmentId(), id);
                        suggested.add(id);
                        break;
                    }
                }
            }
            for (RosterEntry e : movers) {
                RosterSection s = blockOf.get(e.getAssignmentId());
                rows.add(new CrewMoveRow(e, s.getSection().getName(), s.getLineName(), pick.get(e.getAssignmentId()),
                        planned.containsKey(e.getEmployeeId()) || best.containsKey(e.getEmployeeId())));
            }
            return new CrewMove(view, structureDao.findLine(conn, toLineId), sc.text(at), rows, targets);
        }
    }

    /**
     * Moves the crew (owner, 2026-12-03): from the time, each chosen person goes to the
     * section given on the target line until the end of their slot (a rotation each; at the
     * slot's own start the slot simply changes section). All or nothing.
     *
     * @param moves assignment_id -> section_id on the target line
     * @return how many people moved
     */
    public int moveCrew(final CurrentUser user, final long rosterId, final long toLineId, final String atText,
                        final Map<Long, Long> moves) throws SQLException {
        if (moves.isEmpty()) {
            throw new UserException("crew.nobodyTicked");
        }
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                RosterDay day = editable(conn, user, rosterId);
                Set<Long> targetLines = crewTarget(conn, day, toLineId);
                ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
                int at = crewTime(sc, atText);
                startOrConfirmed(day, at);
                // Places already known (line + person); the line each person leaves keeps their
                // place there, so switching back is one tap too (owner, 2026-12-03).
                Set<String> known = new HashSet<String>();
                for (com.ajinusa.aspire.model.CrewPlan p : dao.plans(conn, rosterId)) {
                    known.add(p.getLineId() + ":" + p.getEmployeeId());
                }
                List<String> done = new ArrayList<String>();
                for (Map.Entry<Long, Long> m : moves.entrySet()) {
                    RosterEntry e = entryOf(conn, m.getKey());
                    if (e.getRosterId() != rosterId || !REGULAR.equals(e.getKind())) {
                        throw new UserException("error.invalidInput");
                    }
                    if (!e.covers(at)) {
                        throw new UserException("crew.slotChanged", e.getName());
                    }
                    requireEntry(conn, user, day, e);
                    SectionRow to = sectionOfRoster(conn, day, m.getValue());
                    if (!targetLines.contains(to.getLineId())) {
                        throw new UserException("error.invalidInput");
                    }
                    requireSection(conn, user, day, to);
                    if (to.getSectionId() != e.getSectionId()) {
                        requireQualified(conn, day, to, e.getEmployeeId());
                    }
                    long fromUnit = unitOf(conn, day, structureDao.findSection(conn, e.getSectionId()).getLineId());
                    if (known.add(fromUnit + ":" + e.getEmployeeId())) {
                        dao.setPlan(conn, rosterId, fromUnit, e.getEmployeeId(), e.getSectionId(), user.getEmployeeId(),
                                auditDao.now());
                    }
                    if (at == e.getSlotStart()) {
                        // From the slot's own start (e.g. the shift start): just another section.
                        place(conn, day, e.getEmployeeId(), REGULAR, e.getSlotStart(), e.getSlotEnd(),
                                e.getAssignmentId());
                        dao.updateSlot(conn, e.getAssignmentId(), to.getSectionId(), e.getSlotStart(),
                                e.getSlotEnd(), user.getEmployeeId(), auditDao.now());
                    } else {
                        dao.updateSlot(conn, e.getAssignmentId(), e.getSectionId(), e.getSlotStart(), at,
                                user.getEmployeeId(), auditDao.now());
                        place(conn, day, e.getEmployeeId(), REGULAR, at, e.getSlotEnd(), null);
                        dao.insertEntry(conn, day, e.getEmployeeId(), to.getSectionId(), at, e.getSlotEnd(), REGULAR,
                                e.getSlotAttendance(), "ROTATION", user.getEmployeeId(), auditDao.now());
                    }
                    // Their place on that line (its tab) is where they went (owner, 2026-12-03).
                    dao.setPlan(conn, rosterId, toLineId, e.getEmployeeId(), to.getSectionId(), user.getEmployeeId(),
                            auditDao.now());
                    done.add(e.getAssociateId() + " to " + to.getSectionCode());
                }
                auditIfConfirmed(conn, user, day, "Crew moved to line "
                        + structureDao.findLine(conn, toLineId).getLineCode() + " at " + sc.text(at) + ": "
                        + String.join(", ", done));
                return done.size();
            }
        });
    }

    // ================================================================ tabs of a shared roster

    /**
     * Shared crews (owner, 2026-12-03, one tab per line): places a person of the crew on a
     * section of one line, for when the crew works there ("Switch crew to <line>"). Only
     * people of this roster's crew (placed on it); one place per person per line.
     *
     * @param typed employee ID or name; pickedId = picked from the list (null = use typed)
     * @return the employee placed
     */
    public long plan(final CurrentUser user, final long rosterId, final long sectionId, final String typed,
                     final Long pickedId) throws SQLException {
        if (pickedId == null && (typed == null || typed.trim().isEmpty())) {
            throw new UserException("roster.typeId");
        }
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                RosterDay day = editable(conn, user, rosterId);
                if (bundle(conn, day.getLineId()).size() < 2) {
                    throw new UserException("error.invalidInput");
                }
                SectionRow section = sectionOfRoster(conn, day, sectionId);
                requireSection(conn, user, day, section);
                Set<Long> crew = new HashSet<Long>();
                for (RosterEntry e : dao.entries(conn, rosterId)) {
                    if (REGULAR.equals(e.getKind())) {
                        crew.add(e.getEmployeeId());
                    }
                }
                Long who = pickedId;
                if (who == null) {
                    List<Long> found = new ArrayList<Long>();
                    for (UserRow w : candidates(conn, typed.trim())) {
                        if (crew.contains(w.getEmployeeId())) {
                            found.add(w.getEmployeeId());
                        }
                    }
                    if (found.size() > 1) {
                        throw new UserException("roster.severalMatch", typed.trim());
                    }
                    who = found.isEmpty() ? null : found.get(0);
                }
                if (who == null || !crew.contains(who)) {
                    throw new UserException("crew.planCrewOnly");
                }
                requireQualified(conn, day, section, who);
                long unit = unitOf(conn, day, section.getLineId());
                // One person per section (owner, 2026-12-03), counting the others planned there.
                int planned = 0;
                for (com.ajinusa.aspire.model.CrewPlan p : dao.plans(conn, rosterId)) {
                    planned += p.getSectionId() == section.getSectionId() && p.getLineId() == unit
                            && p.getEmployeeId() != who ? 1 : 0;
                }
                if (planned >= section.getMaxPeople()) {
                    throw new UserException(section.getMaxPeople() > 1 ? "roster.sectionFullTwo" : "roster.sectionFull",
                            section.getName());
                }
                dao.setPlan(conn, rosterId, unit, who, section.getSectionId(), user.getEmployeeId(), auditDao.now());
                auditIfConfirmed(conn, user, day, "Employee " + employeeDao.findUser(conn, who).getAssociateId()
                        + " placed on section " + section.getSectionCode() + " for when the crew is on line "
                        + structureDao.findLine(conn, unit).getLineCode());
                return who;
            }
        });
    }

    /** Takes a person's place on one line of a shared roster off the plan. */
    public void unplan(final CurrentUser user, final long rosterId, final long unitLineId, final long employeeId)
            throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                RosterDay day = editable(conn, user, rosterId);
                for (com.ajinusa.aspire.model.CrewPlan p : dao.plans(conn, rosterId)) {
                    if (p.getLineId() == unitLineId && p.getEmployeeId() == employeeId) {
                        requireSection(conn, user, day, structureDao.findSection(conn, p.getSectionId()));
                        dao.deletePlan(conn, rosterId, unitLineId, employeeId);
                        auditIfConfirmed(conn, user, day, "Employee " + p.getAssociateId()
                                + " no longer placed on line " + structureDao.findLine(conn, unitLineId).getLineCode());
                    }
                }
                return null;
            }
        });
    }

    /** What "Switch crew" did. */
    public static final class SwitchResult {
        private final int moved;
        private final List<String> stayed;

        SwitchResult(int moved, List<String> stayed) {
            this.moved = moved;
            this.stayed = stayed;
        }

        public int getMoved() { return moved; }
        /** People on the other lines with no place on the target line: they stay where they are. */
        public List<String> getStayed() { return stayed; }
    }

    /**
     * "Switch crew to <line>" (owner, 2026-12-03): one tap; from the time, everyone of the
     * crew on the other lines goes to their place on that line (its tab). People with no
     * place there stay where they are (listed). Before the roster is confirmed only at the
     * shift start ("Start on <line>").
     */
    public SwitchResult switchCrew(CurrentUser user, long rosterId, long toLineId, String atText)
            throws SQLException {
        Map<Long, Long> moves = new LinkedHashMap<Long, Long>();
        List<String> stayed = new ArrayList<String>();
        try (Connection conn = dataSource.getConnection()) {
            RosterDay day = dao.find(conn, rosterId);
            if (day == null) {
                throw new UserException("error.notFound.text");
            }
            Set<Long> target = crewTarget(conn, day, toLineId);
            ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
            int at = day.isConfirmed() ? crewTime(sc, atText) : 0;
            Map<Long, Long> place = new HashMap<Long, Long>();
            for (com.ajinusa.aspire.model.CrewPlan p : dao.plans(conn, rosterId)) {
                if (p.getLineId() == toLineId) {
                    place.put(p.getEmployeeId(), p.getSectionId());
                }
            }
            for (RosterEntry e : dao.entries(conn, rosterId)) {
                if (!REGULAR.equals(e.getKind()) || !e.covers(at)) {
                    continue;
                }
                SectionRow s = structureDao.findSection(conn, e.getSectionId());
                if (s == null || target.contains(s.getLineId())) {
                    continue; // already on the target line
                }
                Long to = place.get(e.getEmployeeId());
                if (to == null) {
                    stayed.add(e.getName());
                } else {
                    moves.put(e.getAssignmentId(), to);
                }
            }
            if (moves.isEmpty()) {
                throw new UserException("crew.nothingPlanned", structureDao.findLine(conn, toLineId).getName());
            }
            atText = sc.text(at);
        }
        return new SwitchResult(moveCrew(user, rosterId, toLineId, atText, moves), stayed);
    }

    /** The main line of the roster (tab) a section's line belongs to. */
    private long unitOf(Connection conn, RosterDay day, long sectionLineId) throws SQLException {
        for (Long main : bundle(conn, day.getLineId())) {
            if (family(conn, main).contains(sectionLineId)) {
                return main;
            }
        }
        return day.getLineId();
    }

    /**
     * Shared crews (owner, 2026-12-03): the people on a line's OWN roster of a date + shift
     * join the shared roster of the line it shares its crew with (created as a draft if
     * needed; a "not running" one runs after all). Sections, times and attendance are kept;
     * the line's own roster is left empty. Returns slots moved.
     */
    int mergeInto(Connection conn, Long actorId, RosterDay member, long leadLineId) throws SQLException {
        RosterDay lead = dao.find(conn, member.getWorkDate(), member.getShiftCode(), leadLineId);
        if (lead == null) {
            dao.insertDay(conn, member.getWorkDate(), member.getShiftCode(), leadLineId, actorId, auditDao.now());
            lead = dao.find(conn, member.getWorkDate(), member.getShiftCode(), leadLineId);
        } else if (lead.isNotRunning()) {
            dao.setStatus(conn, lead.getRosterId(), "NOT_RUN", "DRAFT");
        }
        dao.lock(conn, lead.getRosterId());
        int n = dao.moveEntries(conn, member.getRosterId(), lead.getRosterId());
        auditDao.log(conn, actorId, null, "ROSTER_MERGE", "ROSTER", lead.getRosterId(),
                rosterText(conn, lead) + ": " + n + " slots moved in from the own roster of line "
                + structureDao.findLine(conn, member.getLineId()).getLineCode() + " (" + member.getStatus()
                + "; shared crew)");
        return n;
    }

    /**
     * "Bring them into this roster" (owner, 2026-12-03): lines sharing this roster's crew that
     * still have their own roster with people for this date + shift (made before they shared)
     * have those people moved here. Returns slots moved.
     */
    public int mergeOwnRosters(final CurrentUser user, final long lineId, final LocalDate date, final String shift)
            throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                checkShift(conn, shift);
                long lead = rosterLineId(conn, mainLine(conn, lineId).getLineId());
                if (!canEditRoster(conn, user, lead, shift)) {
                    throw new UserException(NOT_ALLOWED);
                }
                int n = 0;
                for (Long member : bundle(conn, lead)) {
                    RosterDay own = member == lead ? null : dao.find(conn, date, shift, member);
                    if (own != null && dao.entryCount(conn, own.getRosterId()) > 0) {
                        n += mergeInto(conn, user.getEmployeeId(), own, lead);
                    }
                }
                return n;
            }
        });
    }

    /**
     * The lines (target main line + sublines) a crew can move to. The roster must share a
     * crew (before confirming, only the shift start: see startOrConfirmed).
     */
    private Set<Long> crewTarget(Connection conn, RosterDay day, long toLineId) throws SQLException {
        List<Long> mains = bundle(conn, day.getLineId());
        if (mains.size() < 2 || !mains.contains(toLineId)) {
            throw new UserException("error.invalidInput");
        }
        return family(conn, toLineId);
    }

    /**
     * Before the roster is confirmed, the crew can only be put on the line where it STARTS
     * (a move at the shift start); moves during the shift come after confirming
     * (owner, 2026-12-03: confirm the starting line first, then move that crew).
     */
    private static void startOrConfirmed(RosterDay day, int at) {
        if (!day.isConfirmed() && at != 0) {
            throw new UserException("crew.confirmFirst");
        }
    }

    /**
     * Shared crews (owner, 2026-12-03): once the roster is confirmed, its crew is the pool.
     * Nobody new is added; people only move between the lines (Move crew, Rotate). Lunch
     * cover from other lines is not affected.
     */
    private boolean poolLocked(Connection conn, RosterDay day) throws SQLException {
        // Roster groups (owner, 2026-12-04): no crew pool; people are added as on any roster.
        return false;
    }

    /** The person has a regular slot on this roster. */
    private boolean onThisRoster(Connection conn, RosterDay day, long employeeId) throws SQLException {
        for (RosterEntry e : dao.slotsOf(conn, day.getWorkDate(), day.getShiftCode(), employeeId)) {
            if (e.getRosterId() == day.getRosterId() && REGULAR.equals(e.getKind())) {
                return true;
            }
        }
        return false;
    }

    /** Minutes from the shift start of a move time: inside the shift, before its end. */
    private static int crewTime(ShiftClock sc, String atText) {
        int at = sc.minutes(atText, false);
        if (at < 0 || at >= sc.length()) {
            throw new UserException("crew.badTime", sc.text(0), sc.text(sc.length()));
        }
        return at;
    }

    // ================================================================ rules (shared)

    /**
     * May open and run this roster (start, confirm, lunch cover): ADMIN, or a TL/SV who
     * manages the main line or any of its sublines on that shift (management matrix).
     */
    boolean canEditRoster(Connection conn, CurrentUser user, long mainLineId, String shift) throws SQLException {
        if (user.isAdmin()) {
            return true;
        }
        if (!(user.isTl() || user.isSv())) {
            return false;
        }
        // Shared crews (Phase 7): every line on the roster, the lines sharing its crew included.
        for (Long id : rosterLines(conn, mainLineId)) {
            if (user.leads(id, shift)) {
                return true;
            }
        }
        return false;
    }

    /**
     * May change the people on a section: ADMIN, or the TL/SV who manages the section's
     * line on that shift (a subline with a TL of its own is that TL's).
     */
    static boolean canEditSection(CurrentUser user, long sectionLineId, String shift) {
        return user.isAdmin() || ((user.isTl() || user.isSv()) && user.leads(sectionLineId, shift));
    }

    /**
     * As canEditSection, and on a shared-crew roster (Phase 7, owner 2026-12-03) any TL/SV of
     * any line on it may place people on any of its sections (the crew moves between them).
     */
    private boolean mayChangeSection(Connection conn, CurrentUser user, long rosterLineId, long sectionLineId,
                                     String shift) throws SQLException {
        return canEditSection(user, sectionLineId, shift)
                || (bundle(conn, rosterLineId).size() > 1 && canEditRoster(conn, user, rosterLineId, shift));
    }

    private void requireSection(Connection conn, CurrentUser user, RosterDay day, SectionRow section)
            throws SQLException {
        if (!mayChangeSection(conn, user, day.getLineId(), section.getLineId(), day.getShiftCode())) {
            throw new UserException("roster.notYourSection");
        }
    }

    /** The slot's section must be one this user manages. */
    private void requireEntry(Connection conn, CurrentUser user, RosterDay day, RosterEntry e) throws SQLException {
        requireSection(conn, user, day, structureDao.findSection(conn, e.getSectionId()));
    }

    /** The roster (locked), after checking the user may edit it. Not for a line marked not running. */
    private RosterDay editable(Connection conn, CurrentUser user, Long rosterId) throws SQLException {
        return editable(conn, user, rosterId, false);
    }

    /** As above; {@code allowPaused} = also a roster marked "won’t start now" (Clear roster). */
    private RosterDay editable(Connection conn, CurrentUser user, Long rosterId, boolean allowPaused)
            throws SQLException {
        RosterDay day = rosterId == null ? null : dao.find(conn, rosterId);
        if (day == null) {
            throw new UserException("error.notFound.text");
        }
        if (!canEditRoster(conn, user, day.getLineId(), day.getShiftCode())) {
            throw new UserException(NOT_ALLOWED);
        }
        dao.lock(conn, rosterId);
        day = dao.find(conn, rosterId); // re-read after the lock
        if (day.isNotRunning() && !allowPaused) {
            throw new UserException("roster.isNotRunning");
        }
        return day;
    }

    private RosterEntry entryOf(Connection conn, long assignmentId) throws SQLException {
        RosterEntry e = dao.entry(conn, assignmentId);
        if (e == null) {
            throw new UserException("roster.entryGone");
        }
        return e;
    }

    /**
     * Checks a person can take a slot (locks the employee row first): no slot of the
     * same kind (REGULAR or COVER) on any roster of that date + shift overlaps it.
     */
    void place(Connection conn, RosterDay day, long employeeId, String kind, int from, int to,
                       Long ignoreAssignmentId) throws SQLException {
        dao.lockEmployee(conn, employeeId);
        RosterEntry clash = busy(conn, day, employeeId, kind, from, to, ignoreAssignmentId);
        if (clash == null) {
            return;
        }
        if (clash.getRosterId() == day.getRosterId()) {
            throw new UserException("roster.alreadyHere");
        }
        RosterDay other = dao.find(conn, clash.getRosterId());
        String otherLine = structureDao.findLine(conn, other.getLineId()).getName();
        if (bundle(conn, day.getLineId()).contains(other.getLineId())) {
            // A line of this shared roster still has its own roster (made before it shared).
            throw new UserException("roster.onOwnRoster", otherLine);
        }
        throw new UserException("roster.onOtherLine", otherLine);
    }

    /**
     * A slot of the same kind that overlaps from-to, or null. REGULAR slots clash on THIS
     * roster only (owner, 2026-12-04: a person may be on several lines' rosters at once; the
     * line they are marked present on wins, see setAttendance); COVER slots on any roster.
     */
    private RosterEntry busy(Connection conn, RosterDay day, long employeeId, String kind, int from, int to,
                             Long ignoreAssignmentId) throws SQLException {
        for (RosterEntry e : dao.slotsOf(conn, day.getWorkDate(), day.getShiftCode(), employeeId)) {
            boolean same = ignoreAssignmentId != null && e.getAssignmentId() == ignoreAssignmentId;
            if (REGULAR.equals(kind) && e.getRosterId() != day.getRosterId()) {
                continue;
            }
            if (!same && kind.equals(e.getKind()) && e.getSlotStart() < to && e.getSlotEnd() > from) {
                return e;
            }
        }
        return null;
    }

    /**
     * One person per section (owner, 2026-12-03), two where ADMIN added a second person:
     * placing someone on the section from-to must not put more people on it at any moment.
     * People marked absent (by the TL or the clock-in report) leave their place free for a
     * replacement; people not marked yet still hold it.
     */
    private void requireRoom(Connection conn, RosterDay day, SectionRow section, int from, int to,
                             Long ignoreAssignmentId) throws SQLException {
        List<RosterEntry> on = new ArrayList<RosterEntry>();
        for (RosterEntry e : onSection(conn, day, section.getSectionId())) {
            if (ignoreAssignmentId == null || e.getAssignmentId() != ignoreAssignmentId) {
                on.add(e);
            }
        }
        if (peak(on, from, to) >= section.getMaxPeople()) {
            throw new UserException(section.getMaxPeople() > 1 ? "roster.sectionFullTwo" : "roster.sectionFull",
                    section.getName());
        }
    }

    /**
     * Critical sections take qualified people only (owner, 2026-12-03): an ACTIVE certification
     * at U or O on that section, not expired on the roster's work date. Anyone else (L, I, none,
     * expired) is refused, whichever way they would be placed. Non-critical sections: anyone.
     */
    private void requireQualified(Connection conn, RosterDay day, SectionRow section, long employeeId)
            throws SQLException {
        // Roster groups (owner, 2026-12-21): a line marked "won't run today" takes nobody.
        if (lineOff(conn, day, section)) {
            throw new UserException("roster.lineOffNoPlacing", structureDao.findLine(conn, rootLineId(conn,
                    section.getLineId())).getName());
        }
        // Trainings (owner, 2026-12-05): a section whose stations need trainings takes only people
        // holding every one of them, valid on the work date, AND U/O on the section.
        boolean trained = TrainingService.needsTrainings(conn, section.getSectionId());
        if ((section.isCritical() || trained) && !qualifiedOn(conn, day, section.getSectionId(), employeeId)) {
            UserRow w = employeeDao.findUser(conn, employeeId);
            throw new UserException(section.isCritical() ? "roster.criticalNotQualified" : "roster.trainedNotQualified",
                    w == null ? String.valueOf(employeeId) : w.getLastName() + ", " + w.getFirstName(), section.getName());
        }
        if (trained) {
            List<String> missing = TrainingService.missing(conn, section.getSectionId(), employeeId, day.getWorkDate());
            if (!missing.isEmpty()) {
                UserRow w = employeeDao.findUser(conn, employeeId);
                throw new UserException("roster.missingTraining",
                        w == null ? String.valueOf(employeeId) : w.getLastName() + ", " + w.getFirstName(),
                        section.getName(), String.join(", ", missing));
            }
        }
    }

    /** May be placed on that section: not critical, or qualified there (and holds its trainings). */
    private boolean mayWork(Connection conn, RosterDay day, long sectionId, long employeeId) throws SQLException {
        SectionRow s = structureDao.findSection(conn, sectionId);
        if (s == null || lineOff(conn, day, s)) {
            return false;
        }
        boolean trained = TrainingService.needsTrainings(conn, sectionId);
        return (!(s.isCritical() || trained) || qualifiedOn(conn, day, sectionId, employeeId))
                && (!trained || TrainingService.missing(conn, sectionId, employeeId, day.getWorkDate()).isEmpty());
    }

    /** Current qualified (U/O, ACTIVE, not expired on the roster's work date) on that section. */
    private boolean qualifiedOn(Connection conn, RosterDay day, long sectionId, long employeeId) throws SQLException {
        for (RosterDao.ActiveCert c : dao.activeCerts(conn, Collections.singleton(sectionId))) {
            if (c.employeeId == employeeId && c.qualified
                    && (c.expiresOn == null || !c.expiresOn.isBefore(day.getWorkDate()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Most people holding a place on a section at the same time between from and to: REGULAR
     * slots, not marked absent (cover during breaks and absent people do not count).
     */
    static int peak(List<RosterEntry> entries, int from, int to) {
        int most = 0;
        for (RosterEntry a : entries) {
            if (!holdsPlace(a) || a.getSlotEnd() <= from || a.getSlotStart() >= to) {
                continue;
            }
            // Count at the moment this slot (or the asked stretch) starts.
            int t = Math.max(from, a.getSlotStart());
            int n = 0;
            for (RosterEntry b : entries) {
                n += holdsPlace(b) && b.covers(t) ? 1 : 0;
            }
            most = Math.max(most, n);
        }
        return most;
    }

    private List<RosterEntry> onSection(Connection conn, RosterDay day, long sectionId) throws SQLException {
        List<RosterEntry> on = new ArrayList<RosterEntry>();
        for (RosterEntry e : dao.entries(conn, day.getRosterId())) {
            if (e.getSectionId() == sectionId) {
                on.add(e);
            }
        }
        return on;
    }

    /**
     * The longest stretch {from, to} of the shift (minutes) where the section has room for one
     * more person, or null if it has none at any time.
     */
    static int[] freeStretch(List<RosterEntry> entries, int length, int maxPeople) {
        int[] count = new int[length];
        for (RosterEntry e : entries) {
            if (holdsPlace(e)) {
                for (int m = Math.max(0, e.getSlotStart()); m < Math.min(length, e.getSlotEnd()); m++) {
                    count[m]++;
                }
            }
        }
        int[] best = null;
        int start = -1;
        for (int m = 0; m <= length; m++) {
            boolean room = m < length && count[m] < maxPeople;
            if (room && start < 0) {
                start = m;
            } else if (!room && start >= 0) {
                if (best == null || m - start > best[1] - best[0]) {
                    best = new int[] {start, m};
                }
                start = -1;
            }
        }
        return best;
    }

    private static boolean holdsPlace(RosterEntry e) {
        return REGULAR.equals(e.getKind()) && !(e.isAbsent() && !e.isNotMarked());
    }

    /** An active section of the roster's line or its sublines. */
    private SectionRow sectionOfRoster(Connection conn, RosterDay day, long sectionId) throws SQLException {
        SectionRow s = structureDao.findSection(conn, sectionId);
        if (s == null || !s.isActive() || !rosterLines(conn, day.getLineId()).contains(s.getLineId())) {
            throw new UserException("error.invalidInput");
        }
        return s;
    }

    private ShiftBreak breakOf(Connection conn, RosterDay day, long breakId) throws SQLException {
        ShiftBreak b = shiftDao.findBreak(conn, breakId);
        if (b == null || !b.isActive() || !b.isUsable() || !b.getShiftCode().equals(day.getShiftCode())) {
            throw new UserException("error.invalidInput");
        }
        return b;
    }

    List<ShiftBreak> usableBreaks(Connection conn, String shift) throws SQLException {
        List<ShiftBreak> out = new ArrayList<ShiftBreak>();
        for (ShiftBreak b : shiftDao.breaks(conn, shift, false)) {
            if (b.isUsable()) {
                out.add(b);
            }
        }
        return out;
    }

    private void auditIfConfirmed(Connection conn, CurrentUser user, RosterDay day, String what) throws SQLException {
        if (day.isConfirmed()) {
            auditDao.log(conn, user.getEmployeeId(), null, "ROSTER_EDIT", "ROSTER", day.getRosterId(),
                    rosterText(conn, day) + " (confirmed): " + what);
        }
    }

    String rosterText(Connection conn, RosterDay day) throws SQLException {
        return "Roster " + structureDao.findLine(conn, day.getLineId()).getLineCode() + " " + day.getWorkDate()
                + " " + day.getShiftCode();
    }

    private void checkShift(Connection conn, String shift) throws SQLException {
        if (shift == null || !shiftDao.isActive(conn, shift)) {
            throw new UserException("error.invalidInput");
        }
    }

    /** A main line (rosters are per main line). */
    LineRow mainLine(Connection conn, long lineId) throws SQLException {
        LineRow line = structureDao.findLine(conn, lineId);
        if (line == null || line.getParentLineId() != null) {
            throw new UserException("error.notFound.text");
        }
        return line;
    }

    Map<Long, String> lineNames(Connection conn) throws SQLException {
        Map<Long, String> out = new HashMap<Long, String>();
        for (LineRow l : structureDao.allLines(conn)) {
            out.put(l.getLineId(), l.getName());
        }
        return out;
    }

    /**
     * Shared crews (Phase 7, owner 2026-12-03): the main line whose roster holds this main
     * line: the line it shares its crew with (set by ADMIN), else itself.
     */
    long rosterLineId(Connection conn, long mainLineId) throws SQLException {
        Long with = structureDao.crewWith(conn).get(mainLineId);
        return with == null ? mainLineId : with;
    }

    /**
     * The main lines on one roster: the roster's own line first, then the lines sharing its
     * crew, by name. Just the line itself for an ordinary roster.
     */
    List<Long> bundle(Connection conn, long rosterLineId) throws SQLException {
        List<Long> out = new ArrayList<Long>();
        out.add(rosterLineId);
        Map<Long, Long> crewWith = structureDao.crewWith(conn);
        for (LineRow l : StructureService.tree(structureDao.allLines(conn), null, null, "name", true)) {
            Long with = crewWith.get(l.getLineId());
            if (l.getDepth() == 0 && with != null && with == rosterLineId) {
                out.add(l.getLineId());
            }
        }
        return out;
    }

    /** Every line on one roster: its main lines (see bundle) and all their sublines. */
    Set<Long> rosterLines(Connection conn, long rosterLineId) throws SQLException {
        Set<Long> out = new LinkedHashSet<Long>();
        for (Long id : bundle(conn, rosterLineId)) {
            out.addAll(family(conn, id));
        }
        return out;
    }

    /**
     * The section blocks of a roster, plus (shared crews, Phase 7) the stretches of the shift
     * ({from, to} minutes) when nobody is placed on any line of the roster.
     */
    private static final class SectionList extends ArrayList<RosterSection> {
        private static final long serialVersionUID = 1L;
        final List<int[]> idle = new ArrayList<int[]>();
    }

    /** The line and all lines below it. */
    private Set<Long> family(Connection conn, long lineId) throws SQLException {
        Map<Long, List<Long>> children = new HashMap<Long, List<Long>>();
        for (LineRow l : structureDao.allLines(conn)) {
            if (l.getParentLineId() != null) {
                children.computeIfAbsent(l.getParentLineId(), k -> new ArrayList<Long>()).add(l.getLineId());
            }
        }
        Set<Long> out = new LinkedHashSet<Long>();
        List<Long> todo = new ArrayList<Long>();
        todo.add(lineId);
        while (!todo.isEmpty()) {
            Long id = todo.remove(0);
            if (out.add(id) && children.containsKey(id)) {
                todo.addAll(children.get(id));
            }
        }
        return out;
    }

    private Set<Long> activeSectionIds(Connection conn, Set<Long> lineIds) throws SQLException {
        Set<Long> out = new LinkedHashSet<Long>();
        for (Long lineId : lineIds) {
            for (SectionRow s : structureDao.sectionsOfLine(conn, lineId)) {
                if (s.isActive()) {
                    out.add(s.getSectionId());
                }
            }
        }
        return out;
    }

    /** Clock texts of a slot. */
    private static void times(RosterEntry e, ShiftClock sc) {
        e.setTimes(sc.text(e.getSlotStart()), sc.text(e.getSlotEnd()),
                e.getSlotStart() == 0 && e.getSlotEnd() == sc.length());
    }

    /**
     * The break windows plus the times the line was STOPPED (owner, 2026-12-04; table
     * roster_stop): each stop is added as a window the line does not run in (a negative id, so
     * never in the "runs during this break" set). An open stop runs to the shift end.
     */
    List<ShiftBreak> withStops(Connection conn, RosterDay day, List<ShiftBreak> breaks, ShiftClock sc)
            throws SQLException {
        List<int[]> stops = dao.stops(conn, day.getRosterId());
        if (stops.isEmpty()) {
            return breaks;
        }
        List<ShiftBreak> out = new ArrayList<ShiftBreak>(breaks);
        for (int[] s : stops) {
            int to = s[2] < 0 ? sc.length() : s[2];
            out.add(new ShiftBreak(-s[0], day.getShiftCode(), null, sc.text(s[1]), sc.text(to), true, s[1], to));
        }
        return out;
    }

    /** Stopped stretches of a roster for the screen: {from text, to text or null = still stopped}. */
    public static final class StopView {
        private final String from;
        private final String to;
        private final boolean planned;

        StopView(String from, String to, boolean planned) {
            this.from = from;
            this.to = to;
            this.planned = planned;
        }

        public String getFrom() { return from; }
        /** null = still stopped. */
        public String getTo() { return to; }
        /** Starts later than now (owner, 2026-12-10): the line runs until then. */
        public boolean isPlanned() { return planned; }
    }

    /**
     * "Line stopped" (owner, 2026-12-04): from a time ("HH:MM", default now) the line does not
     * run; nothing is checked until it restarts. TL/SV of the line or ADMIN; not on a roster
     * marked not running. Audited ROSTER_STOP.
     */
    public void stopLine(final CurrentUser user, final long rosterId, final String atText) throws SQLException {
        stopLine(user, rosterId, atText, false);
    }

    /**
     * Stop "Now" or at a "Future time" (owner, 2026-12-10): {@code future} = the time must be later
     * than now (`roster.stopNotLater`); the line is shown running until then ({@link StopView#isPlanned}).
     */
    public void stopLine(final CurrentUser user, final long rosterId, final String atText, final boolean future)
            throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                RosterDay day = editable(conn, user, rosterId);
                ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
                if (future && (atText == null || atText.trim().isEmpty())) {
                    throw new UserException("roster.stopPickTime");
                }
                int at = stopTime(sc, day, atText); // no time = now (the screen's "Now" sends none)
                if (future && at <= minutesNow(sc, day)) {
                    throw new UserException("roster.stopNotLater", sc.text(minutesNow(sc, day)));
                }
                for (int[] s : dao.stops(conn, rosterId)) {
                    if (s[2] < 0) {
                        throw new UserException("roster.alreadyStopped");
                    }
                    if (at < s[2] && at >= s[1]) {
                        throw new UserException("roster.stopOverlaps");
                    }
                }
                if (at >= sc.length()) {
                    throw new UserException("roster.badStopTime", sc.text(0), sc.text(sc.length()));
                }
                dao.insertStop(conn, rosterId, at, user.getEmployeeId(), auditDao.now());
                auditDao.log(conn, user.getEmployeeId(), null, "ROSTER_STOP", "ROSTER", rosterId,
                        rosterText(conn, day) + ": line " + (future ? "set to stop at " : "stopped from ") + sc.text(at));
                return null;
            }
        });
    }

    /** "Restart line": the open stop ends at the time ("HH:MM", default now). Audited ROSTER_STOP. */
    public void restartLine(final CurrentUser user, final long rosterId, final String atText) throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                RosterDay day = editable(conn, user, rosterId);
                ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
                int at = stopTime(sc, day, atText);
                int[] open = null;
                for (int[] s : dao.stops(conn, rosterId)) {
                    if (s[2] < 0) {
                        open = s;
                    }
                }
                if (open == null) {
                    throw new UserException("roster.notStopped");
                }
                if (at <= open[1]) {
                    // Restarted at (or before) the stop time = the stop is undone.
                    dao.deleteStop(conn, open[0]);
                } else {
                    dao.endStop(conn, open[0], Math.min(at, sc.length()));
                }
                auditDao.log(conn, user.getEmployeeId(), null, "ROSTER_STOP", "ROSTER", rosterId,
                        rosterText(conn, day) + ": line restarted at " + sc.text(Math.max(at, open[1]))
                        + " (stopped from " + sc.text(open[1]) + ")");
                return null;
            }
        });
    }

    /**
     * Roster groups (owner, 2026-12-21: MQ4a RAIL ROOF, MVa RAIL ROOF and MVa SUNROOF share one roster
     * and some days only one or two of them run): marks a main line of the group as not running on
     * this roster ({@code runs} false) or running again (true). A line not running is not checked
     * (empty spots, critical, coverage to start, People "required") and takes nobody. Refused while
     * anyone is placed on its sections (move or remove them first: `roster.lineOffHasPeople`) and for
     * the last line still running (that is "Line won’t start now" for the whole roster). TL/SV of the
     * roster or ADMIN; audited ROSTER_LINE_OFF. Returns the line's name.
     */
    public String setLineRunning(final CurrentUser user, final long rosterId, final long lineId, final boolean runs)
            throws SQLException {
        return Tx.run(dataSource, new Tx.Work<String>() {
            @Override
            public String run(Connection conn) throws SQLException {
                RosterDay day = editable(conn, user, rosterId);
                List<Long> mains = bundle(conn, day.getLineId());
                if (mains.size() < 2 || !mains.contains(lineId)) {
                    throw new UserException("roster.lineOffNotGroup");
                }
                String name = structureDao.findLine(conn, lineId).getName();
                Set<Long> off = dao.linesOff(conn, rosterId);
                if (runs) {
                    if (dao.deleteLineOff(conn, rosterId, lineId) > 0) {
                        auditDao.log(conn, user.getEmployeeId(), null, "ROSTER_LINE_OFF", "ROSTER", rosterId,
                                rosterText(conn, day) + ": " + name + " runs again");
                    }
                    return name;
                }
                if (off.contains(lineId)) {
                    return name; // already marked
                }
                int running = 0;
                for (Long m : mains) {
                    running += off.contains(m) ? 0 : 1;
                }
                if (running <= 1) {
                    throw new UserException("roster.lineOffLast", name);
                }
                Set<Long> family = family(conn, lineId);
                Set<String> people = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
                for (RosterEntry e : dao.entries(conn, rosterId)) {
                    SectionRow s = structureDao.findSection(conn, e.getSectionId());
                    if (s != null && family.contains(s.getLineId())) {
                        people.add(e.getLastName() + ", " + e.getFirstName());
                    }
                }
                if (!people.isEmpty()) {
                    throw new UserException("roster.lineOffHasPeople", name, String.join("; ", people));
                }
                dao.insertLineOff(conn, rosterId, lineId, user.getEmployeeId(), auditDao.now());
                auditDao.log(conn, user.getEmployeeId(), null, "ROSTER_LINE_OFF", "ROSTER", rosterId,
                        rosterText(conn, day) + ": " + name + " won't run");
                return name;
            }
        });
    }

    /** The section's line (or the line above it) is marked "won't run today" on this roster. */
    private boolean lineOff(Connection conn, RosterDay day, SectionRow section) throws SQLException {
        Set<Long> off = dao.linesOff(conn, day.getRosterId());
        return !off.isEmpty() && off.contains(rootLineId(conn, section.getLineId()));
    }

    /** The main line at the top of a line's tree (the line itself when it is a main line). */
    private Long rootLineId(Connection conn, long lineId) throws SQLException {
        LineRow line = structureDao.findLine(conn, lineId);
        for (int guard = 0; line != null && line.getParentLineId() != null && guard < 20; guard++) {
            line = structureDao.findLine(conn, line.getParentLineId());
        }
        return line == null ? lineId : line.getLineId();
    }

    /** A stop/restart time: the typed "HH:MM" inside the shift, else now (clamped to the shift). */
    private int stopTime(ShiftClock sc, RosterDay day, String atText) {
        if (atText == null || atText.trim().isEmpty()) {
            return minutesNow(sc, day);
        }
        int m = sc.minutes(atText.trim(), false);
        if (m < 0) {
            throw new UserException("roster.badStopTime", sc.text(0), sc.text(sc.length()));
        }
        return m;
    }

    /** The stopped stretches of a roster, for the screen. */
    List<StopView> stopViews(Connection conn, RosterDay day, ShiftClock sc) throws SQLException {
        List<StopView> out = new ArrayList<StopView>();
        int now = minutesNow(sc, day);
        for (int[] s : dao.stops(conn, day.getRosterId())) {
            out.add(new StopView(sc.text(s[1]), s[2] < 0 ? null : sc.text(s[2]), s[1] > now));
        }
        return out;
    }

    /**
     * The section blocks of a roster: every active section of the main line and its
     * sublines (in tree order), plus any inactive section someone is still on; each
     * with its regular slots and cover slots, the certification of each person on that
     * section (expiry judged on the roster's work date), notes about cover elsewhere,
     * and, for critical sections, the times it is short of qualified people.
     * day == null: sections only.
     */
    private SectionList sections(Connection conn, LineRow mainLine, RosterDay day, ShiftClock sc,
                                 List<ShiftBreak> breaks, Set<Long> running) throws SQLException {
        List<Long> mains = bundle(conn, mainLine.getLineId());
        List<RosterEntry> entries = day == null ? new ArrayList<RosterEntry>() : dao.entries(conn, day.getRosterId());
        Set<Long> used = new LinkedHashSet<Long>();
        for (RosterEntry e : entries) {
            used.add(e.getSectionId());
            times(e, sc);
        }

        SectionList out = new SectionList();
        Set<Long> sectionIds = new LinkedHashSet<Long>();
        // Unit = the main line of the roster each line belongs to (shared crews, Phase 7).
        Map<Long, Long> unitOf = new HashMap<Long, Long>();
        List<LineRow> tree = StructureService.tree(structureDao.allLines(conn), null, null, "name", true);
        // The roster's own line (and sublines) first, then each line sharing its crew.
        for (Long main : mains) {
            Set<Long> family = family(conn, main);
            for (LineRow line : tree) {
                if (!family.contains(line.getLineId())) {
                    continue;
                }
                unitOf.put(line.getLineId(), main);
                for (SectionRow s : structureDao.sectionsOfLine(conn, line.getLineId())) {
                    if (!s.isActive() && !used.contains(s.getSectionId())) {
                        continue;
                    }
                    RosterSection block = new RosterSection(s, line.getName(), line.getLineId() != mainLine.getLineId());
                    block.setUnitLineId(main);
                    out.add(block);
                    sectionIds.add(s.getSectionId());
                }
            }
        }
        // People still on a section of a line that no longer shares this roster's crew
        // (the record keeps them): shown at the end.
        for (Long id : used) {
            if (!sectionIds.contains(id)) {
                SectionRow s = structureDao.findSection(conn, id);
                if (s != null) {
                    RosterSection block = new RosterSection(s, structureDao.findLine(conn, s.getLineId()).getName(), true);
                    block.setUnitLineId(mainLine.getLineId()); // shown on the roster's own tab
                    out.add(block);
                    sectionIds.add(id);
                }
            }
        }
        // Roster groups (owner, 2026-12-21): a line of the group marked "won't run today".
        if (day != null && mains.size() > 1) {
            Set<Long> off = dao.linesOff(conn, day.getRosterId());
            for (RosterSection b : out) {
                b.setLineOff(off.contains(b.getUnitLineId()));
            }
        }
        if (day == null || day.isNotRunning()) {
            return out; // not started, or not running that day: nothing to check
        }
        // Line stopped from a time (owner, 2026-12-04): those stretches are not checked,
        // like a break the line stops for.
        breaks = withStops(conn, day, breaks, sc);

        // Certifications on these sections.
        Map<String, RosterDao.ActiveCert> certs = new HashMap<String, RosterDao.ActiveCert>();
        for (RosterDao.ActiveCert c : dao.activeCerts(conn, sectionIds)) {
            certs.put(c.employeeId + ":" + c.sectionId, c);
        }
        Set<String> pending = dao.pendingAssessments(conn, sectionIds);
        // Critical sections take qualified people only (owner, 2026-12-03): how many of them
        // are still free this date + shift (0 = "No certified people are available").
        Set<Long> criticalIds = new LinkedHashSet<Long>();
        for (RosterSection b : out) {
            // Sections whose stations need trainings too (2026-12-05): same pool rule.
            if (b.getSection().isCritical() || TrainingService.needsTrainings(conn, b.getSection().getSectionId())) {
                criticalIds.add(b.getSection().getSectionId());
            }
        }
        if (!criticalIds.isEmpty()) {
            // Busy = already on THIS roster (owner, 2026-12-04: other lines' rosters do not block).
            Set<Long> busyToday = new HashSet<Long>();
            for (RosterEntry o : entries) {
                if (REGULAR.equals(o.getKind())) {
                    busyToday.add(o.getEmployeeId());
                }
            }
            Map<Long, Set<Long>> pool = dao.qualifiedPool(conn, criticalIds, day.getWorkDate());
            // Shared crews: the crew of this roster (a line's tab places only them).
            Set<Long> crew = new HashSet<Long>();
            for (RosterEntry e : entries) {
                if (REGULAR.equals(e.getKind())) {
                    crew.add(e.getEmployeeId());
                }
            }
            for (RosterSection b : out) {
                Set<Long> p = pool.get(b.getSection().getSectionId());
                if (criticalIds.contains(b.getSection().getSectionId())) {
                    int free = 0;
                    int ofCrew = 0;
                    for (Long id : p == null ? Collections.<Long>emptySet() : p) {
                        free += busyToday.contains(id) ? 0 : 1;
                        ofCrew += crew.contains(id) ? 1 : 0;
                    }
                    b.setCertifiedFree(free);
                    b.setCrewCertified(ofCrew);
                }
            }
        }
        // Clock-in times (Phase 5): shown next to the attendance.
        Map<Long, String> clockIns = new com.ajinusa.aspire.dao.PunchDao()
                .firstPunches(conn, day.getWorkDate(), day.getShiftCode());
        // Planned absences (Phase 11): shown on the person and left out of the checks then.
        Map<Long, List<PlannedAbsence>> away = new com.ajinusa.aspire.dao.AbsenceDao()
                .forShift(conn, day.getWorkDate(), day.getShiftCode());
        for (List<PlannedAbsence> list : away.values()) {
            for (PlannedAbsence a : list) {
                a.setTimes(a.getFromMin() == null ? null : sc.text(a.getFromMin()),
                        a.getToMin() == null ? null : sc.text(a.getToMin()));
            }
        }
        for (RosterEntry e : entries) {
            e.setClockIn(clockIns.get(e.getEmployeeId()));
            List<PlannedAbsence> mine = away.get(e.getEmployeeId());
            if (mine != null) {
                e.getAbsences().addAll(mine);
            }
            RosterDao.ActiveCert c = certs.get(e.getEmployeeId() + ":" + e.getSectionId());
            if (c != null) {
                e.setCert(c.levelCode, c.qualified, c.expiresOn != null && c.expiresOn.isBefore(day.getWorkDate()));
            }
            e.setAssessmentPending(pending.contains(e.getEmployeeId() + ":" + e.getSectionId()));
        }

        // Where the people are elsewhere today: cover rows here show their home line;
        // regular rows here show when they cover another line.
        Map<Long, String> lineNames = lineNames(conn);
        Map<Long, RosterDay> days = new HashMap<Long, RosterDay>();
        for (RosterDay d : dao.forDay(conn, day.getWorkDate(), day.getShiftCode()).values()) {
            days.put(d.getRosterId(), d);
        }
        Map<Long, String> home = new HashMap<Long, String>();
        Map<Long, List<String>> coversElsewhere = new HashMap<Long, List<String>>();
        // Where people "Missing" here work (owner, 2026-12-10): their allocated slots elsewhere.
        Map<Long, List<RosterEntry>> workingElsewhere = new HashMap<Long, List<RosterEntry>>();
        for (RosterEntry o : dao.slotsOfDay(conn, day.getWorkDate(), day.getShiftCode())) {
            if (o.getRosterId() == day.getRosterId()) {
                continue;
            }
            String otherLine = lineNames.get(days.get(o.getRosterId()).getLineId());
            if (REGULAR.equals(o.getKind()) && o.isAllocated()) {
                workingElsewhere.computeIfAbsent(o.getEmployeeId(), k -> new ArrayList<RosterEntry>()).add(o);
            }
            if (REGULAR.equals(o.getKind())) {
                home.putIfAbsent(o.getEmployeeId(), otherLine);
            } else {
                coversElsewhere.computeIfAbsent(o.getEmployeeId(), k -> new ArrayList<String>())
                        .add(otherLine + " " + sc.text(o.getSlotStart()) + "-" + sc.text(o.getSlotEnd()));
            }
        }

        Map<Long, RosterSection> bySection = new HashMap<Long, RosterSection>();
        for (RosterSection s : out) {
            bySection.put(s.getSection().getSectionId(), s);
        }
        entries.sort(Comparator.comparingInt(RosterEntry::getSlotStart)
                .thenComparing(RosterEntry::getLastName, String.CASE_INSENSITIVE_ORDER));
        for (RosterEntry e : entries) {
            RosterSection block = bySection.get(e.getSectionId());
            if (block == null) {
                continue; // section moved to another line since: not shown
            }
            if (COVER.equals(e.getKind())) {
                e.setHomeLineName(home.get(e.getEmployeeId()));
                block.getCovers().add(e);
            } else {
                if (e.isMissing()) {
                    for (RosterEntry o : workingElsewhere.getOrDefault(e.getEmployeeId(),
                            Collections.<RosterEntry>emptyList())) {
                        if (o.getSlotStart() < e.getSlotEnd() && o.getSlotEnd() > e.getSlotStart()) {
                            e.setMissingWhere(lineNames.get(days.get(o.getRosterId()).getLineId()),
                                    sc.text(Math.max(o.getSlotStart(), e.getSlotStart())));
                            break;
                        }
                    }
                }
                List<String> notes = coversElsewhere.get(e.getEmployeeId());
                if (notes != null) {
                    for (String n : notes) {
                        if (!e.getNotes().contains(n)) {
                            e.getNotes().add(n);
                        }
                    }
                }
                block.getEntries().add(e);
            }
        }
        // Roster groups (owner, 2026-12-04; replace the shared crews' idle rule): every line of
        // the group runs with its own people, so every section is checked as usual (no idle
        // lines, no "nobody on any line" check).
        for (RosterSection s : out) {
            // One person per section (owner, 2026-12-03): no add box once it is taken.
            s.setFull(freeStretch(s.getEntries(), sc.length(), s.getSection().getMaxPeople()) == null);
            if (!s.isLineOff()) {
                shortages(s, sc, breaks, running, null); // a line not running today is not checked
            }
        }
        return out;
    }

    /**
     * Fills in when a critical section has fewer qualified people than its minimum.
     * Outside break windows the regular crew counts; during a break the line is not
     * checked if it stops, and only cover people count if it runs.
     */
    private static void shortages(RosterSection s, ShiftClock sc, List<ShiftBreak> breaks, Set<Long> running,
                                  List<RosterEntry> unit) {
        SectionRow sec = s.getSection();
        // Empty spot (owner, 2026-11-30): any active section with nobody on it at some
        // time (people marked absent do not count; anyone else does, whatever their level).
        // An OPTIONAL section (owner, 2026-12-04) may be left empty: no empty spot, never
        // "nobody placed" (confirming is not blocked). People placed there count as usual.
        if (sec.isActive() && !sec.isOptional()) {
            for (int[] r : gaps(s, sc, breaks, running, false, true, 1, unit)) {
                s.getEmptyTimes().add(new RosterSection.Shortage(sc.text(r[0]), sc.text(r[1]), 0, 1));
            }
            // Nobody PLACED at some time (present or not): the roster cannot be confirmed.
            s.setUnplaced(!gaps(s, sc, breaks, running, false, false, 1, unit).isEmpty());
        }
        // Critical: qualified people present at all times, capped at the places the section
        // has (SectionRow.getNeedOnRoster; owner, 2026-12-04).
        if (!sec.isCritical() || sec.getNeedOnRoster() <= 0) {
            return;
        }
        for (int[] r : gaps(s, sc, breaks, running, true, true, sec.getNeedOnRoster(), unit)) {
            s.getShortages().add(new RosterSection.Shortage(sc.text(r[0]), sc.text(r[1]), r[2],
                    sec.getNeedOnRoster()));
        }
    }

    /**
     * The stretches of the shift ({from, to, have}, minutes from the shift start) when
     * fewer than "need" people count on the section: qualified people only, or anyone.
     * Outside break windows the regular crew counts; during a break the line is not
     * checked if it stops, and only cover people count if it runs.
     *
     * @param unit shared crews (Phase 7): the regular slots on every section of the section's
     *             line (with its sublines); at times none of them is placed the line is idle
     *             and not checked. null = an ordinary roster: always checked.
     */
    private static List<int[]> gaps(RosterSection s, ShiftClock sc, List<ShiftBreak> breaks, Set<Long> running,
                                    boolean qualifiedOnly, boolean presentOnly, int need, List<RosterEntry> unit) {
        TreeSet<Integer> cuts = new TreeSet<Integer>();
        cuts.add(0);
        cuts.add(sc.length());
        for (RosterEntry e : s.getEntries()) {
            cuts.add(e.getSlotStart());
            cuts.add(e.getSlotEnd());
        }
        if (unit != null) {
            for (RosterEntry e : unit) {
                cuts.add(e.getSlotStart());
                cuts.add(e.getSlotEnd());
            }
        }
        for (RosterEntry e : s.getCovers()) {
            cuts.add(e.getSlotStart());
            cuts.add(e.getSlotEnd());
        }
        // Planned absences (Phase 11): their start and end are cuts too.
        for (List<RosterEntry> list : Arrays.asList(s.getEntries(), s.getCovers())) {
            for (RosterEntry e : list) {
                for (PlannedAbsence a : e.getAbsences()) {
                    if (a.getFromMin() != null) {
                        cuts.add(Math.max(0, Math.min(sc.length(), a.getFromMin())));
                    }
                    if (a.getToMin() != null) {
                        cuts.add(Math.max(0, Math.min(sc.length(), a.getToMin())));
                    }
                }
            }
        }
        for (ShiftBreak b : breaks) {
            cuts.add(b.getStartMin());
            cuts.add(b.getEndMin());
        }
        Integer prev = null;
        List<int[]> raw = new ArrayList<int[]>();
        for (Integer cut : cuts) {
            if (prev != null && cut > prev && cut <= sc.length()) {
                int at = prev;
                ShiftBreak inBreak = null;
                for (ShiftBreak b : breaks) {
                    if (b.contains(at)) {
                        inBreak = b;
                    }
                }
                boolean idle = false;
                if (unit != null) {
                    idle = true;
                    for (RosterEntry e : unit) {
                        idle &= !e.covers(at);
                    }
                }
                int have = -1; // -1 = not checked (line stopped for the break, or idle)
                if (idle) {
                    have = -1;
                } else if (inBreak == null) {
                    have = count(s.getEntries(), at, qualifiedOnly, presentOnly);
                } else if (running.contains(inBreak.getBreakId())) {
                    have = count(s.getCovers(), at, qualifiedOnly, presentOnly);
                }
                if (have >= 0 && have < need) {
                    raw.add(new int[] {prev, cut, have});
                }
            }
            prev = cut;
        }
        // Join touching stretches with the same count: {from, to, have}.
        List<int[]> joined = new ArrayList<int[]>();
        for (int[] r : raw) {
            int[] last = joined.isEmpty() ? null : joined.get(joined.size() - 1);
            if (last != null && last[1] == r[0] && last[2] == r[2]) {
                last[1] = r[1];
            } else {
                joined.add(new int[] {r[0], r[1], r[2]});
            }
        }
        return joined;
    }

    private static int count(List<RosterEntry> slots, int at, boolean qualifiedOnly, boolean presentOnly) {
        Set<Long> people = new HashSet<Long>();
        for (RosterEntry e : slots) {
            // Planned out at that time (Phase 11) = not counted, like absent.
            if (e.covers(at) && (!presentOnly || (e.isCounted() && !e.isAwayAt(at)))
                    && (!qualifiedOnly || e.isQualified())) {
                people.add(e.getEmployeeId());
            }
        }
        return people.size();
    }
}
