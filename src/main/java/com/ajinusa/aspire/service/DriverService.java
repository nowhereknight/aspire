package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.DriverDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.RosterDao;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.DriverSpot;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.RosterDay;
import com.ajinusa.aspire.model.RosterSection;
import com.ajinusa.aspire.model.ShiftBreak;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.AssociateIds;
import com.ajinusa.aspire.util.ShiftClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Forklift drivers (owner, 2026-12-04).
 *
 * A pool of drivers kept by ADMIN, like the team leaders: each main line can have one
 * driver per shift (a driver of that shift; one driver may serve several lines). Drivers
 * of the pool who drive for no line on a shift are that shift's SPARES. No licence data.
 *
 * On the roster each line with a driver has a "Forklift driver" spot: the assigned driver
 * is placed when the roster starts (attendance pending, like everyone). Checked like a
 * section: nobody placed at some time = the roster cannot be confirmed; nobody PRESENT at
 * some time (absent, pending) = red alarm on the roster, the roster list and the home page.
 * An absent driver is replaced by a spare FROM A TIME (default now): the spare drives from
 * then to the end of the shift, on every line the absent driver serves that the user runs.
 * The TL/SV of the roster (or ADMIN) does all of this. Break windows are not checked.
 */
public class DriverService {

    private static final String NOT_ALLOWED = "roster.notAllowed";

    private final DataSource dataSource;
    private final Clock clock;
    private final DriverDao dao = new DriverDao();
    private final RosterDao rosterDao = new RosterDao();
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final StructureDao structureDao = new StructureDao();
    private final ShiftDao shiftDao = new ShiftDao();
    private final AuditDao auditDao = new AuditDao();

    public DriverService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public DriverService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
    }

    private RosterService rosters() {
        return new RosterService(dataSource, clock);
    }

    // ================================================================ ADMIN screen

    /** One main line with its driver per shift. */
    public static final class LineDrivers {
        private final LineRow line;
        private final Map<String, Long> byShift = new LinkedHashMap<String, Long>();

        LineDrivers(LineRow line) {
            this.line = line;
        }

        public LineRow getLine() { return line; }
        /** shift code -> employee_id of the line's driver (missing = none). */
        public Map<String, Long> getByShift() { return byShift; }
    }

    /** A driver of the pool with the lines they drive for. */
    public static final class PoolRow {
        private final DriverDao.Driver driver;
        private final List<String> lines = new ArrayList<String>();

        PoolRow(DriverDao.Driver driver) {
            this.driver = driver;
        }

        public DriverDao.Driver getDriver() { return driver; }
        /** Lines they drive for on their shift (empty = spare). */
        public List<String> getLines() { return lines; }
        public String getLinesText() { return String.join(", ", lines); }
        public boolean isSpare() { return lines.isEmpty(); }
    }

    /** Everything the Forklift drivers screen shows. */
    public static final class Admin {
        private final List<ShiftOption> shifts;
        private final List<PoolRow> pool;
        private final List<LineDrivers> lines;
        private final Map<String, List<DriverDao.Driver>> choices;

        Admin(List<ShiftOption> shifts, List<PoolRow> pool, List<LineDrivers> lines,
              Map<String, List<DriverDao.Driver>> choices) {
            this.shifts = shifts;
            this.pool = pool;
            this.lines = lines;
            this.choices = choices;
        }

        public List<ShiftOption> getShifts() { return shifts; }
        public List<PoolRow> getPool() { return pool; }
        public List<LineDrivers> getLines() { return lines; }
        /** shift code -> ACTIVE drivers of the pool working that shift (who may be picked). */
        public Map<String, List<DriverDao.Driver>> getChoices() { return choices; }
    }

    public Admin admin() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            List<ShiftOption> shifts = shiftDao.active(conn);
            Map<String, Long> assigned = dao.assignments(conn);
            Map<Long, PoolRow> pool = new LinkedHashMap<Long, PoolRow>();
            Map<String, List<DriverDao.Driver>> choices = new LinkedHashMap<String, List<DriverDao.Driver>>();
            for (ShiftOption s : shifts) {
                choices.put(s.getCode(), new ArrayList<DriverDao.Driver>());
            }
            for (DriverDao.Driver d : dao.pool(conn)) {
                pool.put(d.getEmployeeId(), new PoolRow(d));
                if (d.isActive() && d.getShiftCode() != null && choices.containsKey(d.getShiftCode())) {
                    choices.get(d.getShiftCode()).add(d);
                }
            }
            List<LineDrivers> lines = new ArrayList<LineDrivers>();
            for (LineRow line : StructureService.tree(structureDao.allLines(conn), null, null, "name", true)) {
                if (line.getDepth() != 0 || !line.isActive()) {
                    continue;
                }
                LineDrivers ld = new LineDrivers(line);
                for (ShiftOption s : shifts) {
                    Long id = assigned.get(line.getLineId() + ":" + s.getCode());
                    if (id != null) {
                        ld.byShift.put(s.getCode(), id);
                        PoolRow p = pool.get(id);
                        // Only counts while the driver works that shift.
                        if (p != null && s.getCode().equals(p.driver.getShiftCode())) {
                            p.lines.add(line.getName());
                        }
                    }
                }
                lines.add(ld);
            }
            return new Admin(shifts, new ArrayList<PoolRow>(pool.values()), lines, choices);
        }
    }

    /**
     * Adds an ACTIVE employee to the pool: picked from the list (employee_id), else typed as
     * an exact employee ID. Returns their name.
     */
    public String addToPool(final CurrentUser user, final String typed, final Long pickedId) throws SQLException {
        requireAdmin(user);
        return Tx.run(dataSource, new Tx.Work<String>() {
            @Override
            public String run(Connection conn) throws SQLException {
                UserRow w = null;
                if (pickedId != null) {
                    w = employeeDao.findUser(conn, pickedId);
                } else if (typed != null && !typed.trim().isEmpty()) {
                    String text = typed.trim();
                    int dot = text.indexOf('·');
                    EmployeeDao.Account a = employeeDao.findAccountByAssociateId(conn,
                            AssociateIds.normalize(dot > 0 ? text.substring(0, dot).trim() : text));
                    w = a == null ? null : employeeDao.findUser(conn, a.employeeId);
                }
                if (w == null || !w.isActive()) {
                    throw new UserException("drivers.notFound");
                }
                String name = w.getLastName() + ", " + w.getFirstName();
                if (dao.inPool(conn, w.getEmployeeId())) {
                    throw new UserException("drivers.alreadyInPool", name);
                }
                dao.addToPool(conn, w.getEmployeeId(), user.getEmployeeId(), auditDao.now());
                auditDao.log(conn, user.getEmployeeId(), null, "DRIVER_POOL", "EMPLOYEE", w.getEmployeeId(),
                        "Employee " + w.getAssociateId() + " added to the forklift driver pool");
                return name;
            }
        });
    }

    /** Takes a driver out of the pool and off the lines they drove for. Rosters keep their record. */
    public void removeFromPool(final CurrentUser user, final long employeeId) throws SQLException {
        requireAdmin(user);
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                if (!dao.inPool(conn, employeeId)) {
                    throw new UserException("error.notFound.text");
                }
                UserRow w = employeeDao.findUser(conn, employeeId);
                dao.removeFromPool(conn, employeeId);
                auditDao.log(conn, user.getEmployeeId(), null, "DRIVER_POOL", "EMPLOYEE", employeeId,
                        "Employee " + (w == null ? employeeId : w.getAssociateId())
                        + " taken out of the forklift driver pool (and off their lines)");
                return null;
            }
        });
    }

    /**
     * Saves the line drivers that changed. Key "lineId:shift" -> employee_id or null (no
     * driver). The driver must be an ACTIVE driver of the pool working that shift; main
     * lines only. All or nothing; returns how many changed.
     */
    public int saveAssignments(final CurrentUser user, final Map<String, Long> choices) throws SQLException {
        requireAdmin(user);
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                Map<String, Long> now = dao.assignments(conn);
                int changed = 0;
                for (Map.Entry<String, Long> c : choices.entrySet()) {
                    String[] key = c.getKey().split(":");
                    long lineId = Long.parseLong(key[0]);
                    String shift = key[1];
                    LineRow line = structureDao.findLine(conn, lineId);
                    if (line == null || line.getParentLineId() != null || !shiftDao.isActive(conn, shift)) {
                        throw new UserException("error.invalidInput");
                    }
                    Long was = now.get(c.getKey());
                    Long wanted = c.getValue();
                    if (was == null ? wanted == null : was.equals(wanted)) {
                        continue;
                    }
                    String newText = "-";
                    if (wanted != null) {
                        UserRow d = employeeDao.findUser(conn, wanted);
                        if (d == null || !d.isActive() || !dao.inPool(conn, wanted) || !shift.equals(d.getShiftCode())) {
                            throw new UserException("drivers.badChoice", line.getName(), shift);
                        }
                        newText = d.getAssociateId();
                    }
                    String wasText = "-";
                    if (was != null) {
                        UserRow d = employeeDao.findUser(conn, was);
                        wasText = d == null ? String.valueOf(was) : d.getAssociateId();
                    }
                    dao.setAssignment(conn, lineId, shift, wanted);
                    auditDao.log(conn, user.getEmployeeId(), null, "DRIVER_LINE", "LINE", lineId, "Line "
                            + line.getLineCode() + " shift " + shift + ": forklift driver " + wasText + " -> " + newText);
                    changed++;
                }
                return changed;
            }
        });
    }

    private static void requireAdmin(CurrentUser user) {
        if (!user.isAdmin()) {
            throw new UserException(NOT_ALLOWED);
        }
    }

    // ================================================================ on a roster

    /**
     * The driver spots of a started roster: one per main line of the roster that has a
     * driver assigned on that shift or drivers on it. Empty for a roster not started or not
     * running. Checked over the whole shift outside break windows.
     */
    List<DriverSpot> spots(Connection conn, RosterDay day, List<Long> mainLines, ShiftClock sc,
                           List<ShiftBreak> breaks) throws SQLException {
        List<DriverSpot> out = new ArrayList<DriverSpot>();
        if (day == null || day.isNotRunning()) {
            return out;
        }
        // Line stopped from a time (owner, 2026-12-04): not checked while stopped, like a break.
        breaks = new RosterService(dataSource, clock).withStops(conn, day, breaks, sc);
        // Minutes into the roster's shift now; running = the shift is on right now.
        LocalDateTime shiftStart = day.getWorkDate().atStartOfDay().plusMinutes(sc.startOfDay());
        int now = (int) Math.max(-1, Math.min(sc.length(),
                java.time.Duration.between(shiftStart, LocalDateTime.now(clock)).toMinutes()));
        boolean running = now >= 0 && now < sc.length();
        Map<Long, List<DriverSpot.Row>> byLine = new HashMap<Long, List<DriverSpot.Row>>();
        List<DriverDao.RowAt> all = dao.rows(conn, day.getRosterId());
        List<Long> spotLines = spotLines(conn, day, mainLines, all);
        for (DriverDao.RowAt r : all) {
            r.row.setTimes(sc.text(r.row.getSlotStart()), sc.text(r.row.getSlotEnd()));
            if (spotLines.size() == 1 && mainLines.size() > 1) {
                // Shared crew: every driver row of the roster goes on its ONE card; the same
                // driver placed for two of its lines (rows made before 2026-12-04) shows once.
                List<DriverSpot.Row> rows = byLine.computeIfAbsent(spotLines.get(0), k -> new ArrayList<DriverSpot.Row>());
                boolean same = false;
                for (DriverSpot.Row x : rows) {
                    same |= x.getEmployeeId() == r.row.getEmployeeId() && x.getSlotStart() == r.row.getSlotStart()
                            && x.getSlotEnd() == r.row.getSlotEnd();
                }
                if (!same) {
                    rows.add(r.row);
                }
            } else {
                byLine.computeIfAbsent(r.lineId, k -> new ArrayList<DriverSpot.Row>()).add(r.row);
            }
        }
        for (Long lineId : spotLines) {
            DriverDao.Driver assigned = dao.assigned(conn, lineId, day.getShiftCode());
            List<DriverSpot.Row> rows = byLine.get(lineId);
            if (assigned == null && rows == null) {
                continue;
            }
            LineRow line = structureDao.findLine(conn, lineId);
            DriverSpot spot = new DriverSpot(lineId, line == null ? "" : line.getName(),
                    assigned == null ? null : assigned.getEmployeeId(), assigned == null ? null : assigned.getName());
            if (rows != null) {
                spot.getRows().addAll(rows);
            }
            List<int[]> placed = new ArrayList<int[]>();
            List<int[]> present = new ArrayList<int[]>();
            for (DriverSpot.Row r : spot.getRows()) {
                placed.add(new int[] {r.getSlotStart(), r.getSlotEnd()});
                if (r.isPresent()) {
                    present.add(new int[] {r.getSlotStart(), r.getSlotEnd()});
                }
            }
            spot.setUnplaced(!uncovered(placed, sc.length(), breaks).isEmpty());
            spot.setShiftRunning(running);
            for (int[] g : uncovered(present, sc.length(), breaks)) {
                RosterSection.Shortage gap = new RosterSection.Shortage(sc.text(g[0]), sc.text(g[1]), 0, 1);
                spot.getEmptyTimes().add(gap);
                // Focus on the present (owner, 2026-12-04): the gap of now, else the next one.
                if (running && g[0] <= now && now < g[1]) {
                    spot.setNowGap(gap);
                } else if (running && g[0] > now && spot.getNextGap() == null) {
                    spot.setNextGap(gap);
                }
            }
            out.add(spot);
        }
        return out;
    }

    /**
     * Stretches of [0, length) covered by no slot, outside the break windows, as {from, to}
     * minutes. (Static and simple so it can be tested alone.)
     */
    static List<int[]> uncovered(List<int[]> slots, int length, List<ShiftBreak> breaks) {
        List<int[]> out = new ArrayList<int[]>();
        int from = -1;
        for (int m = 0; m < length; m++) {
            boolean inBreak = false;
            for (ShiftBreak b : breaks) {
                inBreak |= b.contains(m);
            }
            boolean covered = inBreak;
            for (int[] s : slots) {
                covered |= m >= s[0] && m < s[1];
            }
            if (!covered && from < 0) {
                from = m;
            } else if (covered && from >= 0) {
                out.add(new int[] {from, m});
                from = -1;
            }
        }
        if (from >= 0) {
            out.add(new int[] {from, length});
        }
        return out;
    }

    /**
     * Places each line's assigned driver on a roster that has none of its own yet, whole
     * shift, attendance pending. Called when a roster starts (or runs after all). Returns
     * how many were placed.
     */
    int placeAssigned(Connection conn, RosterDay day, List<Long> mainLines, Long actorId) throws SQLException {
        int length = shiftDao.clock(conn, day.getShiftCode()).length();
        List<DriverDao.RowAt> all = dao.rows(conn, day.getRosterId());
        Set<Long> withRows = new LinkedHashSet<Long>();
        for (DriverDao.RowAt r : all) {
            withRows.add(r.lineId);
        }
        // Shared crew: one driver for the whole roster; any driver row at all = it has one.
        if (mainLines.size() > 1 && !all.isEmpty()) {
            return 0;
        }
        int placed = 0;
        for (Long lineId : spotLines(conn, day, mainLines, all)) {
            DriverDao.Driver d = dao.assigned(conn, lineId, day.getShiftCode());
            // Forklift training (owner, 2026-12-05): a driver without a valid one is not placed.
            if (d != null && !withRows.contains(lineId)
                    && TrainingService.missingForDriver(conn, d.getEmployeeId(), day.getWorkDate()).isEmpty()) {
                dao.insertRow(conn, day, lineId, d.getEmployeeId(), 0, length, "ASSIGNED", false, actorId,
                        auditDao.now());
                placed++;
            }
        }
        return placed;
    }

    /**
     * The lines of a roster that get a driver card. Its own roster: the line. A SHARED crew
     * (several main lines, one roster): ONE card for the roster (owner, 2026-12-04: "place only
     * a driver card per shared line, don't replicate"): the first line (lead first) with a
     * driver assigned on this shift, else the first with a driver row; none if neither.
     */
    private List<Long> spotLines(Connection conn, RosterDay day, List<Long> mainLines, List<DriverDao.RowAt> rows)
            throws SQLException {
        if (mainLines.size() < 2) {
            return mainLines;
        }
        for (Long lineId : mainLines) {
            if (dao.assigned(conn, lineId, day.getShiftCode()) != null) {
                return java.util.Collections.singletonList(lineId);
            }
        }
        for (Long lineId : mainLines) {
            for (DriverDao.RowAt r : rows) {
                if (r.lineId == lineId) {
                    return java.util.Collections.singletonList(lineId);
                }
            }
        }
        return java.util.Collections.emptyList();
    }

    /** Names of the lines whose spot has nobody placed at some time (refuses confirming). */
    List<String> unplacedLines(Connection conn, RosterDay day, List<Long> mainLines, ShiftClock sc,
                               List<ShiftBreak> breaks) throws SQLException {
        List<String> out = new ArrayList<String>();
        for (DriverSpot s : spots(conn, day, mainLines, sc, breaks)) {
            if (s.isUnplaced()) {
                out.add(s.getLineName());
            }
        }
        return out;
    }

    /** Spares that can replace a driver on this roster (see DriverDao.spares). */
    public List<DriverDao.Driver> spares(RosterDay day) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.spares(conn, day.getWorkDate(), day.getShiftCode());
        }
    }

    // ---------------------------------------------------------------- actions on a roster

    /** The roster (locked) after checking the user runs it; not for a line not running. */
    private RosterDay editable(Connection conn, CurrentUser user, long rosterId) throws SQLException {
        RosterDay day = rosterDao.find(conn, rosterId);
        if (day == null) {
            throw new UserException("error.notFound.text");
        }
        if (!rosters().canEditRoster(conn, user, day.getLineId(), day.getShiftCode())) {
            throw new UserException(NOT_ALLOWED);
        }
        rosterDao.lock(conn, rosterId);
        day = rosterDao.find(conn, rosterId);
        if (day.isNotRunning()) {
            throw new UserException("roster.isNotRunning");
        }
        return day;
    }

    private DriverDao.RowAt rowOf(Connection conn, long rowId) throws SQLException {
        DriverDao.RowAt r = dao.row(conn, rowId);
        if (r == null) {
            throw new UserException("error.notFound.text");
        }
        return r;
    }

    private void audit(Connection conn, CurrentUser user, RosterDay day, String what) throws SQLException {
        auditDao.log(conn, user.getEmployeeId(), null, "ROSTER_DRIVER", "ROSTER", day.getRosterId(),
                rosters().rosterText(conn, day) + (day.isConfirmed() ? " (confirmed)" : "") + ": " + what);
    }

    /**
     * Forklift drivers must hold the trainings marked "forklift drivers" (owner, 2026-12-05),
     * valid on the roster's work date.
     */
    private static void requireForklift(Connection conn, long employeeId, String name, RosterDay day)
            throws SQLException {
        List<String> missing = TrainingService.missingForDriver(conn, employeeId, day.getWorkDate());
        if (!missing.isEmpty()) {
            throw new UserException("drivers.noTraining", name, String.join(", ", missing));
        }
    }

    /** "Place <assigned driver>" on a spot that does not have them (assigned after the roster started). */
    public boolean placeAssigned(final CurrentUser user, final long rosterId, final long lineId)
            throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                RosterDay day = editable(conn, user, rosterId);
                if (!rosters().bundle(conn, day.getLineId()).contains(lineId)) {
                    throw new UserException("error.invalidInput");
                }
                DriverDao.Driver d = dao.assigned(conn, lineId, day.getShiftCode());
                if (d == null) {
                    throw new UserException("drivers.noneAssigned");
                }
                requireForklift(conn, d.getEmployeeId(), d.getName(), day);
                for (DriverDao.RowAt r : dao.rows(conn, rosterId)) {
                    if (r.lineId == lineId && r.row.getEmployeeId() == d.getEmployeeId()) {
                        return false; // already there: nothing to do
                    }
                }
                int length = shiftDao.clock(conn, day.getShiftCode()).length();
                dao.insertRow(conn, day, lineId, d.getEmployeeId(), 0, length, "ASSIGNED", false,
                        user.getEmployeeId(), auditDao.now());
                audit(conn, user, day, "forklift driver " + d.getAssociateId() + " placed");
                return true;
            }
        });
    }

    /**
     * Marks a driver PRESENT or ABSENT: the person's ONE mark of the day (owner, 2026-12-10;
     * RosterService.markPlant), so the same on every roster and on the attendance list.
     * Audited ATTENDANCE_MARK (and on the roster).
     */
    public boolean setAttendance(final CurrentUser user, final long rowId, final String attendance)
            throws SQLException {
        if (!("PRESENT".equals(attendance) || "ABSENT".equals(attendance))) {
            throw new UserException("error.invalidInput");
        }
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                DriverDao.RowAt r = rowOf(conn, rowId);
                RosterDay day = editable(conn, user, r.rosterId);
                if (attendance.equals(r.row.getAttendance()) && !r.row.isNotMarked()) {
                    return false; // already so: nothing changed
                }
                rosters().markPlant(conn, user.getEmployeeId(), day.getWorkDate(), day.getShiftCode(),
                        r.row.getEmployeeId(), attendance, "MANUAL", null);
                audit(conn, user, day, "forklift driver " + r.row.getAssociateId() + " attendance "
                        + (r.row.isNotMarked() ? "PENDING" : r.row.getAttendance()) + " -> " + attendance
                        + ("PUNCH".equals(r.row.getAttendanceSource()) ? " (overrides punch)" : ""));
                return true;
            }
        });
    }

    /** Takes a driver slot off the roster (a mistake). */
    public void remove(final CurrentUser user, final long rowId) throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                DriverDao.RowAt r = rowOf(conn, rowId);
                RosterDay day = editable(conn, user, r.rosterId);
                ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
                dao.deleteRow(conn, rowId);
                audit(conn, user, day, "forklift driver " + r.row.getAssociateId() + " removed ("
                        + sc.text(r.row.getSlotStart()) + "-" + sc.text(r.row.getSlotEnd()) + ")");
                return null;
            }
        });
    }

    /** What a replacement did. */
    public static final class Replaced {
        private final String spareName;
        private final List<String> lines;

        Replaced(String spareName, List<String> lines) {
            this.spareName = spareName;
            this.lines = lines;
        }

        public String getSpareName() { return spareName; }
        /** The lines the spare now drives for. */
        public String getLinesText() { return String.join(", ", lines); }
    }

    /**
     * A spare replaces a driver from a time ("HH:mm", inside the shift) to the end of the
     * driver's slot: on this spot, and on every other spot that date + shift where the same
     * driver is not present at that time and that this user runs (one driver serves several
     * lines; owner, 2026-12-04). The spare starts PRESENT (the TL called them in). A driver
     * who was present stops at that time; an absent one stays recorded as absent.
     */
    public Replaced replace(final CurrentUser user, final long rowId, final String atText, final Long spareId)
            throws SQLException {
        if (spareId == null) {
            throw new UserException("drivers.pickSpare");
        }
        return Tx.run(dataSource, new Tx.Work<Replaced>() {
            @Override
            public Replaced run(Connection conn) throws SQLException {
                DriverDao.RowAt r = rowOf(conn, rowId);
                RosterDay day = editable(conn, user, r.rosterId);
                ShiftClock sc = shiftDao.clock(conn, day.getShiftCode());
                int at = sc.minutes(atText, false);
                if (at < 0 || at >= sc.length()) {
                    throw new UserException("roster.badTimes", sc.text(0), sc.text(sc.length()));
                }
                if (at < r.row.getSlotStart() || at >= r.row.getSlotEnd()) {
                    throw new UserException("drivers.timeOutsideSlot", sc.text(r.row.getSlotStart()),
                            sc.text(r.row.getSlotEnd()));
                }
                if (spareId == r.row.getEmployeeId()) {
                    throw new UserException("error.invalidInput");
                }
                DriverDao.Driver spare = null;
                for (DriverDao.Driver d : dao.spares(conn, day.getWorkDate(), day.getShiftCode())) {
                    if (d.getEmployeeId() == spareId) {
                        spare = d;
                    }
                }
                if (spare == null) {
                    throw new UserException("drivers.notASpare");
                }
                requireForklift(conn, spare.getEmployeeId(), spare.getName(), day);
                List<String> lines = new ArrayList<String>();
                Map<Long, String> names = rosters().lineNames(conn);
                for (DriverDao.RowAt o : dao.rowsOfDriver(conn, day.getWorkDate(), day.getShiftCode(),
                        r.row.getEmployeeId())) {
                    boolean same = o.row.getRowId() == r.row.getRowId();
                    if (!same) {
                        // Other spots of the same driver: only if not present then, and the user runs them.
                        RosterDay other = rosterDao.find(conn, o.rosterId);
                        if (!o.row.covers(at) || o.row.isPresent() || other == null || other.isNotRunning()
                                || !rosters().canEditRoster(conn, user, other.getLineId(), other.getShiftCode())
                                || hasPresentDriver(conn, o.rosterId, o.lineId, at)) {
                            continue; // not theirs, or someone already drives there then
                        }
                    }
                    RosterDay onDay = same ? day : rosterDao.find(conn, o.rosterId);
                    if (o.row.isPresent() && at > o.row.getSlotStart()) {
                        dao.setSlotEnd(conn, o.row.getRowId(), at, user.getEmployeeId(), auditDao.now());
                    }
                    dao.insertRow(conn, onDay, o.lineId, spare.getEmployeeId(), at, o.row.getSlotEnd(), "SPARE", true,
                            user.getEmployeeId(), auditDao.now());
                    lines.add(names.get(o.lineId));
                    audit(conn, user, onDay, "forklift driver " + r.row.getAssociateId() + " replaced by spare "
                            + spare.getAssociateId() + " from " + sc.text(at) + " (line "
                            + structureDao.findLine(conn, o.lineId).getLineCode() + ")");
                }
                return new Replaced(spare.getName(), lines);
            }
        });
    }

    /** Someone PRESENT drives for this line on this roster at that minute. */
    private boolean hasPresentDriver(Connection conn, long rosterId, long lineId, int at) throws SQLException {
        for (DriverDao.RowAt x : dao.rows(conn, rosterId)) {
            if (x.lineId == lineId && x.row.isPresent() && x.row.covers(at)) {
                return true;
            }
        }
        return false;
    }

    /** "HH:mm" now on this roster's shift (its start before it; its last minute after it). */
    String nowText(RosterDay day, ShiftClock sc) {
        LocalDateTime start = day.getWorkDate().atStartOfDay().plusMinutes(sc.startOfDay());
        long m = java.time.Duration.between(start, LocalDateTime.now(clock)).toMinutes();
        return sc.text((int) Math.max(0, Math.min(sc.length() - 1, m)));
    }
}
