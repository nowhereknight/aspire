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

import com.ajinusa.aspire.dao.AttendanceDao;
import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.RosterEntry;
import com.ajinusa.aspire.model.RosterSection;
import com.ajinusa.aspire.model.ShiftMoment;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Attendance list (owner, 2026-12-05; no ADP API for now): a TL or SV (ADMIN: every line)
 * sees, for the shift running now, the people on the rosters of the lines they run and marks
 * each one present or absent with one tap; then they shuffle manpower on the rosters.
 * People of the shift's assembly department (AM Assembly = day, PM Assembly = night) on no\n * roster yet are listed too (same mark, kept when they are placed).
 *
 * Since 2026-12-10 (owner) attendance is ONE mark per person per day (attendance_mark,
 * RosterService.markPlant): each person is listed once, whatever rosters they are on, and
 * marking them sets that one mark. Where they work is the rosters' business ("Confirm roster ·
 * Start line" puts the people present on it to work there).
 */
public class AttendanceService {

    private final DataSource dataSource;
    private final Clock clock;
    private final AttendanceDao dao = new AttendanceDao();
    private final AuditDao auditDao = new AuditDao();

    public AttendanceService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public AttendanceService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
    }

    /** One person on a roster of the list. */
    public static final class Person {
        private final long employeeId;
        private final String name;
        private final List<String> sections = new ArrayList<String>();
        private final List<String> lines = new ArrayList<String>();
        private final List<String> sectionNames = new ArrayList<String>();
        private final List<String> leaders = new ArrayList<String>();
        private long rosterLineId;
        private long assignmentId;
        private boolean driver;
        private long driverRowId;
        private boolean present;
        private boolean marked;
        private boolean byPunch;
        private String clockIn;
        private boolean editable;

        Person(long employeeId, String name) {
            this.employeeId = employeeId;
            this.name = name;
        }

        public long getEmployeeId() { return employeeId; }
        public String getName() { return name; }
        /** The sections they are placed on ("Line: Section" for sublines), comma-separated. */
        public String getSectionsText() { return String.join(", ", sections); }
        /** The lines (main line or subline) of the sections they are on, comma-separated. */
        public String getLinesText() { return String.join(", ", lines); }
        /** Those lines joined with "|" (for the Line filter on the page). */
        public String getLinesKey() { return String.join("|", lines); }
        /** The section names (without the line), comma-separated. */
        public String getSectionNamesText() { return String.join(", ", sectionNames); }
        /** The team leaders of their sections' lines on this shift, joined with "|" ("" = none). */
        public String getLeadersKey() { return String.join("|", leaders); }
        /** The main line whose roster they are on. */
        public long getRosterLineId() { return rosterLineId; }
        /** A forklift driver (owner, 2026-12-05): marked with driverRowId (all their driver rows of the shift). */
        public boolean isDriver() { return driver; }
        public long getDriverRowId() { return driverRowId; }
        /** One of their regular slots (the buttons mark all of them on that roster). */
        public long getAssignmentId() { return assignmentId; }
        public boolean isPresent() { return present; }
        /** Marked absent (by hand or by the clock-in import); not just "pending". */
        public boolean isAbsent() { return !present && marked; }
        public boolean isPending() { return !present && !marked; }
        public boolean isByPunch() { return byPunch; }
        /** First clock-in "HH:mm", or null. */
        public String getClockIn() { return clockIn; }
        /** This user may change their attendance (manager of one of their sections). */
        public boolean isEditable() { return editable; }
    }

    /** One roster of the list (a main line, or a roster group). */
    public static final class LineList {
        private final long lineId;
        private final String lineName;
        private String crewNames = "";
        private Long rosterId;
        private boolean notRunning;
        private boolean confirmed;
        private final List<Person> people = new ArrayList<Person>();
        private final List<String> lineNames = new ArrayList<String>();
        private final List<String> sectionLabels = new ArrayList<String>();
        private int emptyPlaces;

        LineList(long lineId, String lineName) {
            this.lineId = lineId;
            this.lineName = lineName;
        }

        public long getLineId() { return lineId; }
        public String getLineName() { return lineName; }
        /** Other lines filled on this roster (roster group), "" = none. */
        public String getCrewNames() { return crewNames; }
        /** null = the roster is not started yet. */
        public Long getRosterId() { return rosterId; }
        public boolean isStarted() { return rosterId != null; }
        /** Marked "Line won’t start now". */
        public boolean isNotRunning() { return notRunning; }
        /** Complete (owner, 2026-12-05): every place filled and everyone marked (was "confirmed"). */
        public boolean isConfirmed() { return confirmed; }
        public List<Person> getPeople() { return people; }
        /** Empty (owner, 2026-12-05): not started, won’t start now, or nobody placed. */
        public boolean isEmpty() { return rosterId == null || notRunning || people.isEmpty(); }
        /** The lines on this roster (main line and sublines), joined with "|" (Line filter). */
        public String getLinesKey() { return String.join("|", lineNames); }
        /** Its sections ("Line: Section" for sublines), comma-separated ("" = not known). */
        public String getSectionsText() { return String.join(", ", sectionLabels); }
        /**
         * Owner, 2026-12-07: a roster that is not started or has nobody on its sections (e.g.
         * cleared) still needs one person per section; each section that must be staffed (not
         * optional) counts as one ABSENT person on the home card. 0 = someone is placed, or the
         * line won’t start now.
         */
        public int getEmptyPlaces() { return emptyPlaces; }
        public int getPresentCount() { return count(1); }
        public int getAbsentCount() { return count(2); }
        public int getPendingCount() { return count(3); }
        /** Someone this user may mark is still pending: "Mark all present" is offered. */
        public boolean isCanMarkAll() {
            for (Person p : people) {
                if (p.isPending() && p.isEditable()) {
                    return true;
                }
            }
            return false;
        }

        private int count(int what) {
            int n = 0;
            for (Person p : people) {
                n += (what == 1 && p.isPresent()) || (what == 2 && p.isAbsent()) || (what == 3 && p.isPending()) ? 1 : 0;
            }
            return n;
        }
    }

    /** The whole list for the shift running now. */
    public static final class AttendanceList {
        private final ShiftMoment moment;
        private final List<LineList> lines = new ArrayList<LineList>();
        private List<AttendanceDao.Unplaced> unplaced = new ArrayList<AttendanceDao.Unplaced>();

        AttendanceList(ShiftMoment moment) {
            this.moment = moment;
        }

        public ShiftMoment getMoment() { return moment; }
        /** A shift is running (else nothing to mark). */
        public boolean isShiftRunning() { return moment.getShift() != null; }
        public List<LineList> getLines() { return lines; }

        /**
         * Regular attendance (owner, 2026-12-05): everyone on the started rosters of the list,
         * one row each, sorted by name (the page can sort by other columns).
         */
        public List<Person> getPeople() {
            // Each person ONCE (owner, 2026-12-10: attendance is one mark per person per day;
            // someone on two rosters, or driving and on a section, was listed and marked twice).
            Map<Long, Person> all = new LinkedHashMap<Long, Person>();
            for (LineList l : lines) {
                for (Person p : l.getPeople()) {
                    all.putIfAbsent(p.getEmployeeId(), p);
                }
            }
            List<Person> out = new ArrayList<Person>(all.values());
            out.sort(java.util.Comparator.comparing((Person p) -> p.getName().toLowerCase(java.util.Locale.ROOT)));
            return out;
        }

        /** The rosters with nobody to mark (not started, won’t start now, or nobody placed). */
        public List<LineList> getEmptyRosters() {
            List<LineList> out = new ArrayList<LineList>();
            for (LineList l : lines) {
                if (l.isEmpty()) {
                    out.add(l);
                }
            }
            return out;
        }

        /** Choices of the Line filter: the lines of the people listed, A-Z. */
        public java.util.Set<String> getLineChoices() {
            java.util.Set<String> out = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
            for (LineList l : lines) {
                for (Person p : l.getPeople()) {
                    out.addAll(p.lines);
                }
            }
            return out;
        }

        /** Choices of the Team leaders filter: the TLs of the people listed, A-Z. */
        public java.util.Set<String> getLeaderChoices() {
            java.util.Set<String> out = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
            for (LineList l : lines) {
                for (Person p : l.getPeople()) {
                    out.addAll(p.leaders);
                }
            }
            return out;
        }

        /** Someone listed has no team leader on their line (filter choice "No team leader"). */
        public boolean isSomeoneWithoutLeader() {
            for (LineList l : lines) {
                for (Person p : l.getPeople()) {
                    if (p.leaders.isEmpty()) {
                        return true;
                    }
                }
            }
            return false;
        }
        /** Active operators of the shift on no roster yet. */
        public List<AttendanceDao.Unplaced> getUnplaced() { return unplaced; }

        /** People on the rosters of the list (each once). */
        public int getTotal() {
            return getPeople().size();
        }

        /** Of them, marked present or absent (not pending). */
        public int getMarked() {
            int n = 0;
            for (Person p : getPeople()) {
                n += p.isPending() ? 0 : 1;
            }
            return n;
        }

        /** Marked as a whole percent (0 when nobody to mark). */
        public long getMarkedPercent() { return getTotal() == 0 ? 0 : (long) Math.floor(100.0 * getMarked() / getTotal()); }

        /** Sections of empty rosters, each counted as one absent person (see LineList.getEmptyPlaces). */
        public int getEmptyPlaces() {
            int n = 0;
            for (LineList l : lines) {
                n += l.getEmptyPlaces();
            }
            return n;
        }

        /** Home card (owner, 2026-12-07): people on the rosters plus the empty rosters' places. */
        public int getHomeTotal() { return getTotal() + getEmptyPlaces(); }
        /**
         * Home card: people marked present or absent. The empty rosters' places are absences but
         * never "done" (owner, 2026-12-07: Meadows showed 100 % with empty rosters), so the card
         * stays below 100 % until someone is placed there.
         */
        public int getHomeMarked() { return getMarked(); }

        /** Home card: the rosters to mark plus the empty rosters that still need people. */
        public int getHomeListCount() {
            int n = getToMark().size();
            for (LineList l : lines) {
                n += l.isEmpty() && l.getEmptyPlaces() > 0 ? 1 : 0;
            }
            return n;
        }
        public long getHomeMarkedPercent() {
            return getHomeTotal() == 0 ? 0 : (long) Math.floor(100.0 * getHomeMarked() / getHomeTotal());
        }
        /** Home card: people marked absent plus the empty rosters' places. */
        public int getHomeAbsent() {
            int n = getEmptyPlaces();
            for (Person p : getPeople()) {
                n += p.isAbsent() ? 1 : 0;
            }
            return n;
        }

        /** Rosters with people to mark (started, running, someone placed). */
        public List<LineList> getToMark() {
            List<LineList> out = new ArrayList<LineList>();
            for (LineList l : lines) {
                if (!l.isEmpty()) {
                    out.add(l);
                }
            }
            return out;
        }

        /** Of them, complete (owner, 2026-12-07; home card): everyone marked present or absent. */
        public List<LineList> getComplete() {
            List<LineList> out = new ArrayList<LineList>();
            for (LineList l : getToMark()) {
                if (l.getPendingCount() == 0) {
                    out.add(l);
                }
            }
            return out;
        }

        public int getPresent() {
            int n = 0;
            for (Person p : getPeople()) {
                n += p.isPresent() ? 1 : 0;
            }
            return n;
        }

        /**
         * People on the rosters marked absent (by hand or by the clock-in import), without the
         * empty rosters' places. Owner, 2026-12-21: the home bar shows them red, apart from the
         * empty spots (grey), so a list "complete" only through absences shows as such.
         */
        public int getAbsent() {
            int n = 0;
            for (Person p : getPeople()) {
                n += p.isAbsent() ? 1 : 0;
            }
            return n;
        }

        /** People on no roster marked present (to be placed when shuffling manpower). */
        public int getUnplacedPresent() {
            int n = 0;
            for (AttendanceDao.Unplaced u : unplaced) {
                n += u.isPresent() ? 1 : 0;
            }
            return n;
        }
    }

    /** Uses the list: TL, SV (the lines they run on the shift) and ADMIN (every line). */
    public static boolean mayUse(CurrentUser user) {
        return user.isTl() || user.isSv() || user.isAdmin();
    }

    /** The attendance list of the shift running now for this user (empty when no shift runs). */
    public AttendanceList list(CurrentUser user) throws SQLException {
        if (!mayUse(user)) {
            throw new UserException("roster.notAllowed");
        }
        ShiftMoment now = new ClockService(dataSource, clock).now();
        AttendanceList out = new AttendanceList(now);
        if (now.getShift() == null) {
            return out;
        }
        LocalDate date = now.getWorkDate();
        String shift = now.getShiftCode();
        RosterService rosters = new RosterService(dataSource, clock);
        // Each person ONCE (owner, 2026-12-10): one mark per person per day, whatever rosters
        // they are on (several lines, a forklift and a section). The same row is shared by every
        // roster they are on, so each roster's counts still see them.
        Map<Long, Person> everyone = new LinkedHashMap<Long, Person>();
        for (RosterService.OverviewRow row : rosters.overview(user, date, shift)) {
            if (!row.isCanEdit() || row.isBundled()) {
                continue; // not this user's, or on another line's roster (roster group)
            }
            LineList l = new LineList(row.getLine().getLineId(), row.getLine().getName());
            l.crewNames = row.getCrewNames();
            out.lines.add(l);
            if (row.getDay() != null) {
                l.rosterId = row.getDay().getRosterId();
                l.notRunning = row.getDay().isNotRunning();
                l.confirmed = row.isDone();
            }
            if (l.notRunning) {
                continue; // won’t start now: nobody expected
            }
            RosterService.RosterView v = rosters.view(user, l.lineId, date, shift);
            Map<Long, Person> people = new LinkedHashMap<Long, Person>();
            for (RosterSection s : v.getSections()) {
                l.sectionLabels.add(s.getLabel());
                if (!l.lineNames.contains(s.getLineName())) {
                    l.lineNames.add(s.getLineName());
                }
                for (RosterEntry e : s.getEntries()) {
                    if (e.isCover()) {
                        continue;
                    }
                    Person p = everyone.get(e.getEmployeeId());
                    if (p == null) {
                        p = new Person(e.getEmployeeId(), e.getName());
                        p.assignmentId = e.getAssignmentId();
                        p.rosterLineId = l.lineId;
                        everyone.put(e.getEmployeeId(), p);
                    } else if (p.isDriver() && s.isEditable() && v.isCanEdit()) {
                        // Also on a section: the roster's own button marks them (same one mark).
                        p.driver = false;
                        p.assignmentId = e.getAssignmentId();
                        p.rosterLineId = l.lineId;
                    }
                    people.putIfAbsent(e.getEmployeeId(), p);
                    if (!p.sections.contains(s.getLabel())) {
                        p.sections.add(s.getLabel());
                        p.sectionNames.add(s.getSection().getName());
                    }
                    if (!p.lines.contains(s.getLineName())) {
                        p.lines.add(s.getLineName());
                    }
                    if (s.getManagerName() != null && !p.leaders.contains(s.getManagerName())) {
                        p.leaders.add(s.getManagerName());
                    }
                    // The day's ONE mark (not whether they work on this line now).
                    p.present = e.isPlantPresent();
                    p.marked = e.getPlant() != null;
                    p.byPunch = "PUNCH".equals(e.getPlantSource());
                    if (p.clockIn == null) {
                        p.clockIn = e.getClockIn();
                    }
                    p.editable |= s.isEditable() && v.isCanEdit();
                }
            }
            l.people.addAll(people.values());
            // Not started, or nobody on any section (cleared): each section that must be staffed
            // still needs its person, counted absent on the home card (owner, 2026-12-07).
            if (people.isEmpty()) {
                for (RosterSection s : v.getSections()) {
                    l.emptyPlaces += s.isNeeded() ? 1 : 0;
                }
            }
            if (row.getDay() == null) {
                continue; // not started: no drivers placed yet
            }
            // Forklift drivers placed on this roster (owner, 2026-12-05), "Line | Forklift driver".
            Map<String, String> leaderOfLine = new java.util.HashMap<String, String>();
            for (RosterSection s : v.getSections()) {
                if (s.getManagerName() != null) {
                    leaderOfLine.putIfAbsent(s.getLineName(), s.getManagerName());
                }
            }
            for (com.ajinusa.aspire.model.DriverSpot spot : v.getDrivers()) {
                for (com.ajinusa.aspire.model.DriverSpot.Row r : spot.getRows()) {
                    Person p = everyone.get(r.getEmployeeId());
                    if (p == null) {
                        p = new Person(r.getEmployeeId(), r.getName());
                        p.driver = true;
                        p.driverRowId = r.getRowId();
                        p.rosterLineId = l.lineId;
                        everyone.put(r.getEmployeeId(), p);
                    }
                    if (!l.people.contains(p)) {
                        l.people.add(p);
                    }
                    if (!p.lines.contains(spot.getLineName())) {
                        p.lines.add(spot.getLineName());
                    }
                    String tl = leaderOfLine.get(spot.getLineName());
                    if (tl != null && !p.leaders.contains(tl)) {
                        p.leaders.add(tl);
                    }
                    p.present = r.isPresent();
                    p.marked = !r.isNotMarked();
                    p.byPunch = "PUNCH".equals(r.getAttendanceSource());
                    p.editable |= spot.isEditable() && v.isCanEdit();
                }
            }
        }
        try (Connection conn = dataSource.getConnection()) {
            // Owner, 2026-12-05: only the shift's assembly department (AM Assembly = day,
            // PM Assembly = night, as the ADP import reads it); other departments are not listed.
            for (AttendanceDao.Unplaced u : dao.unplaced(conn, date, shift)) {
                if (shift.equals(AdpEmployeeParser.shiftFromDepartment(u.getDepartment()))) {
                    out.unplaced.add(u);
                }
            }
        }
        return out;
    }

    /**
     * "Mark all present" on one roster: everyone still pending that this user may mark.
     * People marked absent (by hand or by the clock-in import) stay as they are. Returns how
     * many were marked.
     */
    public int markAllPresent(CurrentUser user, long rosterId) throws SQLException {
        RosterService rosters = new RosterService(dataSource, clock);
        com.ajinusa.aspire.model.RosterDay day = rosters.rosterDay(rosterId);
        if (day == null) {
            throw new UserException("error.notFound.text");
        }
        int n = 0;
        for (LineList l : list(user).getLines()) {
            if (l.getRosterId() == null || l.getRosterId() != rosterId) {
                continue;
            }
            for (Person p : l.getPeople()) {
                if (p.isPending() && p.isEditable() && p.rosterLineId == l.lineId) {
                    if (p.isDriver()) {
                        new DriverService(dataSource, clock).setAttendance(user, p.getDriverRowId(), "PRESENT");
                    } else {
                        rosters.setAttendance(user, p.getAssignmentId(), "PRESENT");
                    }
                    n++;
                }
            }
        }
        return n;
    }

    /**
     * Marks someone of the shift who is on NO roster present or absent (shift running now).
     * TL/SV running a line on that shift, or ADMIN. Audited ATTENDANCE_MARK.
     */
    public void markUnplaced(final CurrentUser user, final long employeeId, final String attendance)
            throws SQLException {
        if (!("PRESENT".equals(attendance) || "ABSENT".equals(attendance))) {
            throw new UserException("error.invalidInput");
        }
        final ShiftMoment now = new ClockService(dataSource, clock).now();
        if (now.getShift() == null) {
            throw new UserException("attendance.noShift");
        }
        boolean runsALine = user.isAdmin();
        for (RosterService.OverviewRow row : new RosterService(dataSource, clock)
                .overview(user, now.getWorkDate(), now.getShiftCode())) {
            runsALine |= row.isCanEdit();
        }
        if (!mayUse(user) || !runsALine) {
            throw new UserException("roster.notAllowed");
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                if (!dao.isActiveOperator(conn, employeeId)
                        || !now.getShiftCode().equals(AdpEmployeeParser.shiftFromDepartment(dao.department(conn, employeeId)))) {
                    throw new UserException("error.invalidInput"); // not on the list (see list())
                }
                if (dao.onRoster(conn, employeeId, now.getWorkDate(), now.getShiftCode())) {
                    throw new UserException("attendance.onRosterNow"); // placed meanwhile: mark it there
                }
                String before = dao.mark(conn, employeeId, now.getWorkDate(), now.getShiftCode());
                if (attendance.equals(before)) {
                    return null;
                }
                dao.setMark(conn, employeeId, now.getWorkDate(), now.getShiftCode(), attendance,
                        user.getEmployeeId(), auditDao.now());
                auditDao.log(conn, user.getEmployeeId(), null, "ATTENDANCE_MARK", "EMPLOYEE", employeeId,
                        now.getWorkDate() + " " + now.getShiftCode() + ": on no roster, attendance "
                        + (before == null ? "PENDING" : before) + " -> " + attendance);
                return null;
            }
        });
    }
}
