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
 * People of the shift on no roster yet are listed too: their mark is kept in attendance_mark
 * and goes with them when they are placed (RosterDao.insertEntry).
 *
 * Marks of people on a roster use the roster's own rule (RosterService.setAttendance: all
 * their regular slots on that roster; present on one line = absent on their other rosters
 * from now; audited after confirmation or over a clock-in).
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
        private long assignmentId;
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
        public boolean isConfirmed() { return confirmed; }
        public List<Person> getPeople() { return people; }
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
        /** Active operators of the shift on no roster yet. */
        public List<AttendanceDao.Unplaced> getUnplaced() { return unplaced; }

        /** People on the rosters of the list. */
        public int getTotal() {
            int n = 0;
            for (LineList l : lines) {
                n += l.getPeople().size();
            }
            return n;
        }

        /** Of them, marked present or absent (not pending). */
        public int getMarked() {
            int n = 0;
            for (LineList l : lines) {
                n += l.getPresentCount() + l.getAbsentCount();
            }
            return n;
        }

        public int getPresent() {
            int n = 0;
            for (LineList l : lines) {
                n += l.getPresentCount();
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
        for (RosterService.OverviewRow row : rosters.overview(user, date, shift)) {
            if (!row.isCanEdit() || row.isBundled()) {
                continue; // not this user's, or on another line's roster (roster group)
            }
            LineList l = new LineList(row.getLine().getLineId(), row.getLine().getName());
            l.crewNames = row.getCrewNames();
            out.lines.add(l);
            if (row.getDay() == null) {
                continue;
            }
            l.rosterId = row.getDay().getRosterId();
            l.notRunning = row.getDay().isNotRunning();
            l.confirmed = row.getDay().isConfirmed();
            if (l.notRunning) {
                continue;
            }
            RosterService.RosterView v = rosters.view(user, l.lineId, date, shift);
            Map<Long, Person> people = new LinkedHashMap<Long, Person>();
            for (RosterSection s : v.getSections()) {
                for (RosterEntry e : s.getEntries()) {
                    if (e.isCover()) {
                        continue;
                    }
                    Person p = people.get(e.getEmployeeId());
                    if (p == null) {
                        p = new Person(e.getEmployeeId(), e.getName());
                        p.assignmentId = e.getAssignmentId();
                        people.put(e.getEmployeeId(), p);
                    }
                    if (!p.sections.contains(s.getLabel())) {
                        p.sections.add(s.getLabel());
                    }
                    p.present |= e.isPresent();
                    p.marked |= !e.isNotMarked();
                    p.byPunch |= "PUNCH".equals(e.getAttendanceSource());
                    if (p.clockIn == null) {
                        p.clockIn = e.getClockIn();
                    }
                    p.editable |= s.isEditable() && v.isCanEdit();
                }
            }
            l.people.addAll(people.values());
        }
        try (Connection conn = dataSource.getConnection()) {
            out.unplaced = dao.unplaced(conn, date, shift);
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
                if (p.isPending() && p.isEditable()) {
                    rosters.setAttendance(user, p.getAssignmentId(), "PRESENT");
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
                if (!dao.isActiveOperator(conn, employeeId)) {
                    throw new UserException("error.invalidInput");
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
