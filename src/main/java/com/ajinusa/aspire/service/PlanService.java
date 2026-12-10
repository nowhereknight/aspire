package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.PlanDao;
import com.ajinusa.aspire.dao.RosterDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.RosterDay;
import com.ajinusa.aspire.model.RosterEntry;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Phase 11 (owner, 2026-12-05): weekend and holiday schedule.
 * <ul>
 * <li>Plant calendar (ADMIN): holiday and shutdown dates. Saturdays and Sundays are always days off.</li>
 * <li>Day-off plan (the SV of the line's area for their shift, or ADMIN): which main lines run on a
 *     day off + shift. At the shift start the others start as "Line won’t start now" (no alarms);
 *     a line that runs anyway is started by its TL with "Line started · Set roster" (no flag).</li>
 * </ul>
 */
public class PlanService {

    /** Longest holiday / shutdown range added at once. */
    static final int MAX_RANGE_DAYS = 60;

    private final DataSource dataSource;
    private final Clock clock;
    private final PlanDao dao = new PlanDao();
    private final StructureDao structureDao = new StructureDao();
    private final RosterDao rosterDao = new RosterDao();
    private final AuditDao auditDao = new AuditDao();

    public PlanService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public PlanService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ plant calendar

    /** Holidays / shutdowns from 30 days ago to a year ahead (the calendar screen). */
    public List<PlanDao.DayOff> holidays() throws SQLException {
        LocalDate today = LocalDate.now(clock);
        try (Connection conn = dataSource.getConnection()) {
            return dao.holidays(conn, today.minusDays(30), today.plusYears(1));
        }
    }

    /** What adding days off did. */
    public static final class OffResult {
        private int added;
        private final List<String> leftRunning = new ArrayList<String>();

        /** Date + shift entries that were new. */
        public int getAdded() { return added; }
        /** Lines whose roster already runs with people marked present (or complete): left as they are. */
        public List<String> getLeftRunning() { return leftRunning; }
    }

    /**
     * ADMIN marks from..to (one date when to is null) as days off for the shifts given (owner,
     * 2026-12-07: a holiday, a shutdown, or production cancelled, e.g. severe weather). reasonCode =
     * one of PlanDao.REASONS; OTHER needs a note. Not before the work date running now. Lines run on
     * those shifts only when planned on the weekend plan; rosters already made for them (the shift
     * running now) become "won’t start now" unless someone is marked present or they are complete
     * (then they are left alone and named). Audited PLANT_DAY_OFF.
     */
    public OffResult addHolidays(final CurrentUser user, final LocalDate from, final LocalDate to,
                                 final List<String> shiftCodes, final String reasonCode, final String noteText)
            throws SQLException {
        requireAdmin(user);
        final LocalDate end = to == null ? from : to;
        if (from == null || end.isBefore(from)) {
            throw new UserException("plan.badDates");
        }
        if (end.toEpochDay() - from.toEpochDay() + 1 > MAX_RANGE_DAYS) {
            throw new UserException("plan.rangeTooLong", MAX_RANGE_DAYS);
        }
        if (from.isBefore(firstPlannable())) {
            throw new UserException("plan.past");
        }
        if (reasonCode == null || !PlanDao.REASONS.contains(reasonCode)) {
            throw new UserException("plan.pickReason");
        }
        final String note = noteText == null || noteText.trim().isEmpty() ? null
                : noteText.trim().length() > 100 ? noteText.trim().substring(0, 100) : noteText.trim();
        if ("OTHER".equals(reasonCode) && note == null) {
            throw new UserException("plan.otherNeedsNote");
        }
        final OffResult out = new OffResult();
        final List<Object[]> toStop = new ArrayList<Object[]>(); // {lineId, date, shift}
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                List<String> shifts = new ArrayList<String>();
                for (com.ajinusa.aspire.model.ShiftOption s : new com.ajinusa.aspire.dao.ShiftDao().active(conn)) {
                    if (shiftCodes != null && shiftCodes.contains(s.getCode())) {
                        shifts.add(s.getCode());
                    }
                }
                if (shifts.isEmpty()) {
                    throw new UserException("plan.pickShift");
                }
                for (LocalDate d = from; !d.isAfter(end); d = d.plusDays(1)) {
                    for (String shift : shifts) {
                        if (dao.holiday(conn, d, shift) != null) {
                            continue;
                        }
                        dao.addHoliday(conn, d, shift, reasonCode, note, user.getEmployeeId(), auditDao.now());
                        out.added++;
                        // Rosters already made (the shift running now): stop the lines not planned to run.
                        Set<Long> runs = dao.plannedRuns(conn, d, shift);
                        for (Map.Entry<Long, RosterDay> r : rosterDao.forDay(conn, d, shift).entrySet()) {
                            RosterDay day = r.getValue();
                            if (day.isNotRunning() || runs.contains(r.getKey())) {
                                continue;
                            }
                            boolean anyonePresent = false;
                            for (RosterEntry e : rosterDao.entries(conn, day.getRosterId())) {
                                anyonePresent |= e.isPlantPresent(); // marked present today (2026-12-10)
                            }
                            if (anyonePresent || day.isConfirmed()) {
                                LineRow line = structureDao.findLine(conn, r.getKey());
                                out.leftRunning.add(line == null ? String.valueOf(r.getKey()) : line.getName());
                            } else {
                                toStop.add(new Object[] {r.getKey(), d, shift});
                            }
                        }
                    }
                }
                if (out.added > 0) {
                    auditDao.log(conn, user.getEmployeeId(), null, "PLANT_DAY_OFF", "CALENDAR", null,
                            "Days off added " + from + (end.equals(from) ? "" : " to " + end) + ", shifts "
                            + String.join(", ", shifts) + " (" + out.added + " new): " + reasonCode
                            + (note == null ? "" : ", " + note));
                }
                return null;
            }
        });
        RosterService rosters = new RosterService(dataSource, clock);
        for (Object[] s : toStop) {
            rosters.markNotRunning(user, (Long) s[0], (LocalDate) s[1], (String) s[2]);
        }
        return out;
    }

    /**
     * ADMIN takes a date + shift off the calendar (back to normal production, or a weekend day).
     * Rosters already marked "won’t start now" stay so: their TL taps "Line started" (said on screen).
     */
    public void removeHoliday(final CurrentUser user, final LocalDate date, final String shift) throws SQLException {
        requireAdmin(user);
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                if (dao.removeHoliday(conn, date, shift) > 0) {
                    auditDao.log(conn, user.getEmployeeId(), null, "PLANT_DAY_OFF", "CALENDAR", null,
                            "Day off removed: " + date + " " + shift);
                }
                return null;
            }
        });
    }

    // ------------------------------------------------------------------ day-off plan

    /** One main line on the plan screen. */
    public static final class PlanLine {
        private final long lineId;
        private final String name;
        private boolean runs;
        private String rosterStatus; // null = no roster yet; DRAFT / CONFIRMED / NOT_RUN

        PlanLine(long lineId, String name) {
            this.lineId = lineId;
            this.name = name;
        }

        public long getLineId() { return lineId; }
        public String getName() { return name; }
        /** Planned to run. */
        public boolean isRuns() { return runs; }
        /** Its roster for that date + shift: null = not made yet. */
        public String getRosterStatus() { return rosterStatus; }
        /** The roster is running (started and not "won’t start now"). */
        public boolean isRunning() { return rosterStatus != null && !"NOT_RUN".equals(rosterStatus); }
    }

    /** The plan screen for a date + shift. */
    public static final class Plan {
        private final LocalDate date;
        private final String shift;
        private boolean dayOff;
        private boolean weekend;
        private boolean night;
        private PlanDao.DayOff off;
        private boolean past;
        private final List<PlanLine> lines = new ArrayList<PlanLine>();

        Plan(LocalDate date, String shift) {
            this.date = date;
            this.shift = shift;
        }

        public LocalDate getDate() { return date; }
        public String getDateText() { return date.toString(); }
        public String getShift() { return shift; }
        /** A weekend day or a holiday / shutdown / cancelled production: lines run only when planned. */
        public boolean isDayOff() { return dayOff; }
        public boolean isWeekend() { return weekend; }
        /** A night shift (moon icon). */
        public boolean isNight() { return night; }
        /** The plant calendar entry of this date + shift (holiday, shutdown, cancelled), or null. */
        public PlanDao.DayOff getOff() { return off; }
        /** Before the work date running now: read only. */
        public boolean isPast() { return past; }
        public List<PlanLine> getLines() { return lines; }
        public int getRunningCount() {
            int n = 0;
            for (PlanLine l : lines) {
                n += l.runs ? 1 : 0;
            }
            return n;
        }
    }

    /** Plans the day-off schedule: an SV (the lines of their areas, their shift) or ADMIN. */
    public static boolean mayPlan(CurrentUser user) {
        return user.isAdmin() || user.isSv();
    }

    /** The lines this user may plan for the date + shift, with what is planned. */
    public Plan plan(CurrentUser user, LocalDate date, String shift) throws SQLException {
        if (!mayPlan(user)) {
            throw new UserException("roster.notAllowed");
        }
        Plan out = new Plan(date, shift);
        try (Connection conn = dataSource.getConnection()) {
            out.off = dao.holiday(conn, date, shift);
            out.night = dao.isNight(conn, shift);
            out.weekend = PlanDao.isWeekend(date, out.night);
            out.dayOff = out.weekend || out.off != null;
            out.past = date.isBefore(firstPlannable());
            Set<Long> runs = dao.plannedRuns(conn, date, shift);
            Map<Long, RosterDay> rosters = rosterDao.forDay(conn, date, shift);
            for (LineRow line : linesOf(conn, user, shift)) {
                PlanLine p = new PlanLine(line.getLineId(), line.getName());
                p.runs = runs.contains(line.getLineId());
                RosterDay d = rosters.get(line.getLineId());
                p.rosterStatus = d == null ? null : d.getStatus();
                out.lines.add(p);
            }
        }
        return out;
    }

    /** What saving the plan did. */
    public static final class SaveResult {
        private int changed;
        private int started;
        private final List<String> leftRunning = new ArrayList<String>();

        public int getChanged() { return changed; }
        /** Rosters already made as "won’t start now" that now run (crew filled in). */
        public int getStarted() { return started; }
        /** Lines un-planned whose roster already runs with people marked present: left as they are. */
        public List<String> getLeftRunning() { return leftRunning; }
    }

    /**
     * Saves which of the user's lines run on this day off + shift (runIds = the ticked ones;
     * lines the user may not plan are never touched). A roster already made as "won’t start now"
     * for a line now planned to run starts (crew filled in, as "Line started"); a running roster
     * of a line now NOT planned becomes "won’t start now" unless someone on it is marked present
     * (then it is left alone and named in the result). Audited LINE_RUN_PLAN.
     */
    public SaveResult savePlan(final CurrentUser user, final LocalDate date, final String shift, final Set<Long> runIds)
            throws SQLException {
        if (!mayPlan(user)) {
            throw new UserException("roster.notAllowed");
        }
        final SaveResult out = new SaveResult();
        final List<Long> toStart = new ArrayList<Long>();
        final List<Long> toStop = new ArrayList<Long>();
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                if (!dao.isDayOff(conn, date, shift)) {
                    throw new UserException("plan.notDayOff");
                }
                if (date.isBefore(firstPlannable())) {
                    throw new UserException("plan.past");
                }
                Set<Long> runs = dao.plannedRuns(conn, date, shift);
                Map<Long, RosterDay> rosters = rosterDao.forDay(conn, date, shift);
                List<String> on = new ArrayList<String>();
                List<String> off = new ArrayList<String>();
                for (LineRow line : linesOf(conn, user, shift)) {
                    long id = line.getLineId();
                    boolean want = runIds.contains(id);
                    if (want == runs.contains(id)) {
                        continue;
                    }
                    if (want) {
                        dao.addRun(conn, id, date, shift, user.getEmployeeId(), auditDao.now());
                        on.add(line.getLineCode());
                    } else {
                        dao.removeRun(conn, id, date, shift);
                        off.add(line.getLineCode());
                    }
                    out.changed++;
                    RosterDay d = rosters.get(id);
                    if (d == null) {
                        continue; // made at the shift start, following the plan
                    }
                    if (want && d.isNotRunning()) {
                        toStart.add(d.getRosterId());
                    } else if (!want && !d.isNotRunning()) {
                        boolean anyonePresent = false;
                        for (RosterEntry e : rosterDao.entries(conn, d.getRosterId())) {
                            anyonePresent |= e.isPlantPresent(); // marked present today (2026-12-10)
                        }
                        if (anyonePresent || d.isConfirmed()) {
                            out.leftRunning.add(line.getName());
                        } else {
                            toStop.add(id);
                        }
                    }
                }
                if (out.changed > 0) {
                    auditDao.log(conn, user.getEmployeeId(), null, "LINE_RUN_PLAN", "CALENDAR", null,
                            "Day-off plan " + date + " " + shift + ":" + (on.isEmpty() ? "" : " runs " + String.join(", ", on))
                            + (off.isEmpty() ? "" : (on.isEmpty() ? "" : ";") + " not running " + String.join(", ", off)));
                }
                return null;
            }
        });
        // Rosters already made for that shift follow the new plan (their own rules and audits).
        RosterService rosters = new RosterService(dataSource, clock);
        for (Long rosterId : toStart) {
            rosters.runsAfterAll(user, rosterId);
            out.started++;
        }
        for (Long lineId : toStop) {
            rosters.markNotRunning(user, lineId, date, shift);
        }
        return out;
    }

    /** The next days off of a shift from today (its weekend and holidays): up to n. */
    public List<LocalDate> nextDaysOff(int n, String shift) throws SQLException {
        List<LocalDate> out = new ArrayList<LocalDate>();
        try (Connection conn = dataSource.getConnection()) {
            LocalDate d = firstPlannable();
            for (int i = 0; i < 400 && out.size() < n; i++, d = d.plusDays(1)) {
                if (dao.isDayOff(conn, d, shift)) {
                    out.add(d);
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ calendar (month / week / day)

    /**
     * Order of the running lines in a summary (owner, 2026-12-05): LQ2 > NX4a > MQ4a Dash > CVa >
     * MVa, then the rest A-Z. Each entry = words that must all be in the line's name (any case).
     */
    static final List<String[]> PRIORITY = java.util.Arrays.asList(
            new String[] {"lq2"}, new String[] {"nx4a"}, new String[] {"mq4a", "dash"},
            new String[] {"cva"}, new String[] {"mva"});

    /** A line's place in PRIORITY (PRIORITY.size() = none of them). */
    static int priority(String lineName) {
        String n = lineName == null ? "" : lineName.toLowerCase(java.util.Locale.ROOT);
        for (int i = 0; i < PRIORITY.size(); i++) {
            boolean all = true;
            for (String w : PRIORITY.get(i)) {
                all &= n.contains(w);
            }
            if (all) {
                return i;
            }
        }
        return PRIORITY.size();
    }

    /** Line names sorted by PRIORITY, then A-Z. */
    static void sortByPriority(List<String> names) {
        names.sort((a, b) -> {
            int c = Integer.compare(priority(a), priority(b));
            return c != 0 ? c : a.compareToIgnoreCase(b);
        });
    }

    /**
     * One shift on a calendar day (owner, 2026-12-05): "Normal Production Day" (blue) when most
     * of the user's lines run (more than half), else the lines that run (orange, PRIORITY order).
     * No lines running = no entry. A line runs when its roster runs; with no roster yet: on a
     * working day every line, on a day off the planned ones.
     */
    public static final class CalEntry {
        private final com.ajinusa.aspire.model.ShiftOption shift;
        private final boolean night;
        private final boolean dayOff;
        private final int total;
        private final List<String> lines;

        CalEntry(com.ajinusa.aspire.model.ShiftOption shift, boolean night, boolean dayOff, int total, List<String> lines) {
            this.shift = shift;
            this.night = night;
            this.dayOff = dayOff;
            this.total = total;
            this.lines = lines;
        }

        public com.ajinusa.aspire.model.ShiftOption getShift() { return shift; }
        /** A night shift (runs past midnight): moon icon; else sun. */
        public boolean isNight() { return night; }
        public String getShiftCode() { return shift.getCode(); }
        /** A day off for this shift (its weekend or a holiday): lines run only when planned. */
        public boolean isDayOff() { return dayOff; }
        /** Lines running, PRIORITY order. */
        public List<String> getLines() { return lines; }
        public int getRunningCount() { return lines.size(); }
        public int getTotal() { return total; }
        /** Most lines run: "Normal Production Day". */
        public boolean isNormal() { return lines.size() * 2 > total; }
        /** The running lines in one text ("LQ2 CTR FLR, NX4a ..."), for the month cell and tooltips. */
        public String getSummary() { return String.join(", ", lines); }
    }

    /** One day of the calendar. */
    public static final class CalDay {
        private final LocalDate date;
        private final boolean inMonth;
        private final boolean today;
        private final List<PlanDao.DayOff> offs = new ArrayList<PlanDao.DayOff>();
        private final List<CalEntry> entries = new ArrayList<CalEntry>();

        CalDay(LocalDate date, boolean inMonth, boolean today) {
            this.date = date;
            this.inMonth = inMonth;
            this.today = today;
        }

        public String getDateText() { return date.toString(); }
        public int getDay() { return date.getDayOfMonth(); }
        /** In the month shown (month view; other views: always). */
        public boolean isInMonth() { return inMonth; }
        public boolean isToday() { return today; }
        /** Before the running work date: read only (chips grey, tag "Past day"; owner, 2026-12-07). */
        public boolean isPast() { return past; }
        /** The running work date ("Current day"); after it = "Future day". */
        public boolean isCurrent() { return current; }
        private boolean past;
        private boolean current;
        /** Plant calendar entries of the shifts shown (holiday, shutdown, cancelled production). */
        public List<PlanDao.DayOff> getOffs() { return offs; }
        /** Every shift shown is off with the same reason (one tag without a shift icon). */
        public boolean isAllOffAlike() {
            if (offs.isEmpty() || offs.size() < shownShifts) {
                return false;
            }
            for (PlanDao.DayOff o : offs) {
                if (!o.getReasonCode().equals(offs.get(0).getReasonCode())
                        || !java.util.Objects.equals(o.getReason(), offs.get(0).getReason())) {
                    return false;
                }
            }
            return true;
        }
        private int shownShifts;
        /** Shifts with lines running (none = nothing shown). */
        public List<CalEntry> getEntries() { return entries; }
    }

    /** The calendar screen: month (weeks of 7 days), week (7 days) or day (1 day). */
    public static final class Calendar {
        private final String view;
        private final LocalDate anchor;
        private LocalDate prev;
        private LocalDate next;
        private final List<List<CalDay>> weeks = new ArrayList<List<CalDay>>();
        private final Map<String, Boolean> night = new java.util.HashMap<String, Boolean>();

        Calendar(String view, LocalDate anchor) {
            this.view = view;
            this.anchor = anchor;
        }

        public String getView() { return view; }
        public String getAnchorText() { return anchor.toString(); }
        /** The first day of the anchor's month (for the month title). */
        public String getMonthText() { return anchor.withDayOfMonth(1).toString(); }
        public String getPrevText() { return prev.toString(); }
        public String getNextText() { return next.toString(); }
        /** Month: the weeks (Sunday first); week / day: one row. */
        public List<List<CalDay>> getWeeks() { return weeks; }
        /** Shift code -> true for a night shift (moon icon), for the shifts shown. */
        public Map<String, Boolean> getNight() { return night; }
        /** All days in order (week / day views). */
        public List<CalDay> getDays() {
            List<CalDay> out = new ArrayList<CalDay>();
            for (List<CalDay> w : weeks) {
                out.addAll(w);
            }
            return out;
        }
        /** Week view: first and last day (for the title). */
        public String getFirstText() { return weeks.get(0).get(0).getDateText(); }
        public String getLastText() {
            List<CalDay> w = weeks.get(weeks.size() - 1);
            return w.get(w.size() - 1).getDateText();
        }
    }

    /**
     * The calendar for a view ("month", "week", "day") around the anchor date, for the shifts
     * given (empty = every active shift), with the lines this user plans (SV: their areas).
     */
    public Calendar calendar(CurrentUser user, String view, LocalDate anchor, List<String> shiftCodes) throws SQLException {
        if (!mayPlan(user)) {
            throw new UserException("roster.notAllowed");
        }
        String v = "week".equals(view) || "day".equals(view) ? view : "month";
        Calendar cal = new Calendar(v, anchor);
        LocalDate from;
        LocalDate to;
        if ("month".equals(v)) {
            LocalDate first = anchor.withDayOfMonth(1);
            from = first.minusDays(first.getDayOfWeek().getValue() % 7); // back to Sunday
            LocalDate last = anchor.withDayOfMonth(anchor.lengthOfMonth());
            to = last.plusDays(6 - last.getDayOfWeek().getValue() % 7); // on to Saturday
            cal.prev = first.minusMonths(1);
            cal.next = first.plusMonths(1);
        } else if ("week".equals(v)) {
            from = anchor.minusDays(anchor.getDayOfWeek().getValue() % 7);
            to = from.plusDays(6);
            cal.prev = anchor.minusDays(7);
            cal.next = anchor.plusDays(7);
        } else {
            from = anchor;
            to = anchor;
            cal.prev = anchor.minusDays(1);
            cal.next = anchor.plusDays(1);
        }
        LocalDate today = LocalDate.now(clock);
        LocalDate workDate = firstPlannable();
        try (Connection conn = dataSource.getConnection()) {
            List<com.ajinusa.aspire.model.ShiftOption> shifts = new ArrayList<com.ajinusa.aspire.model.ShiftOption>();
            for (com.ajinusa.aspire.model.ShiftOption s : new com.ajinusa.aspire.dao.ShiftDao().active(conn)) {
                if (shiftCodes == null || shiftCodes.isEmpty() || shiftCodes.contains(s.getCode())) {
                    shifts.add(s);
                }
            }
            Map<String, List<LineRow>> lines = new java.util.HashMap<String, List<LineRow>>();
            Map<String, Boolean> night = new java.util.HashMap<String, Boolean>();
            for (com.ajinusa.aspire.model.ShiftOption s : shifts) {
                lines.put(s.getCode(), linesOf(conn, user, s.getCode()));
                night.put(s.getCode(), dao.isNight(conn, s.getCode()));
            }
            cal.night.putAll(night);
            Map<String, Set<Long>> planned = dao.plannedRuns(conn, from, to);
            Map<String, Map<Long, String>> statuses = dao.rosterStatuses(conn, from, to);
            Map<String, PlanDao.DayOff> holidays = new java.util.HashMap<String, PlanDao.DayOff>();
            for (PlanDao.DayOff h : dao.holidays(conn, from, to)) {
                holidays.put(h.getDate() + "|" + h.getShiftCode(), h);
            }
            List<CalDay> week = new ArrayList<CalDay>();
            for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
                CalDay day = new CalDay(d, !"month".equals(v) || d.getMonth() == anchor.getMonth(), d.equals(today));
                day.shownShifts = shifts.size();
                day.past = d.isBefore(workDate);
                day.current = d.equals(workDate);
                for (com.ajinusa.aspire.model.ShiftOption s : shifts) {
                    PlanDao.DayOff h = holidays.get(d + "|" + s.getCode());
                    if (h != null) {
                        day.offs.add(h);
                    }
                }
                for (com.ajinusa.aspire.model.ShiftOption s : shifts) {
                    List<LineRow> mine = lines.get(s.getCode());
                    if (mine.isEmpty()) {
                        continue;
                    }
                    String key = d + "|" + s.getCode();
                    boolean off = PlanDao.isWeekend(d, night.get(s.getCode())) || holidays.containsKey(key);
                    Set<Long> plan = planned.containsKey(key) ? planned.get(key) : java.util.Collections.<Long>emptySet();
                    Map<Long, String> st = statuses.containsKey(key) ? statuses.get(key) : java.util.Collections.<Long, String>emptyMap();
                    List<String> running = new ArrayList<String>();
                    for (LineRow line : mine) {
                        String status = st.get(line.getLineId());
                        boolean runs = status != null ? !"NOT_RUN".equals(status) : !off || plan.contains(line.getLineId());
                        if (runs) {
                            running.add(line.getName());
                        }
                    }
                    if (!running.isEmpty()) {
                        sortByPriority(running);
                        day.entries.add(new CalEntry(s, night.get(s.getCode()), off, mine.size(), running));
                    }
                }
                week.add(day);
                if (week.size() == 7 || d.equals(to)) {
                    cal.weeks.add(week);
                    week = new ArrayList<CalDay>();
                }
            }
        }
        return cal;
    }

    /** The active shifts (for the shift choice). */
    public List<com.ajinusa.aspire.model.ShiftOption> shifts() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return new com.ajinusa.aspire.dao.ShiftDao().active(conn);
        }
    }

    /** The user's own shift on record, or null. */
    public String shiftOf(CurrentUser user) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            com.ajinusa.aspire.model.UserRow me = new com.ajinusa.aspire.dao.EmployeeDao().findUser(conn, user.getEmployeeId());
            return me == null ? null : me.getShiftCode();
        }
    }

    /** True when the date is a day off for that shift (its weekend, or a holiday / shutdown). */
    public boolean isDayOff(LocalDate date, String shift) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.isDayOff(conn, date, shift);
        }
    }

    /** The first work date that can still be planned: the one running now (a night after midnight = yesterday). */
    LocalDate firstPlannable() throws SQLException {
        com.ajinusa.aspire.model.ShiftMoment now = new ClockService(dataSource, clock).now();
        LocalDate today = LocalDate.now(clock);
        return now.getWorkDate() != null && now.getWorkDate().isBefore(today) ? now.getWorkDate() : today;
    }

    /** Active main lines this user plans on that shift: ADMIN every one; an SV the lines of their areas. */
    private List<LineRow> linesOf(Connection conn, CurrentUser user, String shift) throws SQLException {
        Map<Long, Long> crewWith = structureDao.crewWith(conn);
        List<LineRow> out = new ArrayList<LineRow>();
        for (LineRow line : StructureService.tree(structureDao.allLines(conn), null, null, "name", true)) {
            if (line.getDepth() != 0 || !line.isActive() || crewWith.containsKey(line.getLineId())) {
                continue;
            }
            if (user.isAdmin() || (user.isSv() && user.leads(line.getLineId(), shift))) {
                out.add(line);
            }
        }
        return out;
    }

    private static void requireAdmin(CurrentUser user) {
        if (!user.isAdmin()) {
            throw new UserException("roster.notAllowed");
        }
    }
}
