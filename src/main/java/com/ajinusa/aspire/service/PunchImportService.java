package com.ajinusa.aspire.service;

import java.io.IOException;
import java.io.Reader;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.ImportDao;
import com.ajinusa.aspire.dao.PunchDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.CsvReader;
import com.ajinusa.aspire.util.ShiftClock;

/**
 * Imports the clock-in (ATD) report (Phase 5, owner 2026-12-01): employee ID, date
 * and clock-in time (AdpPunchParser). The employee is found by Associate ID or by ADP Position ID
 * (owner, 2026-12-21). The file may be CSV or Excel (util.ReportFile turns Excel into CSV text). Same pattern as the employee import: upload by
 * ADMIN or the drop folder; every run logged in adp_import (kind PUNCHES) and audit_log.
 *
 * Each clock-in is given to the shift whose start it is near: from
 * PUNCH_EARLY_MINUTES before the start to PUNCH_LATE_MINUTES after it (settings;
 * 120 / 240 = day shift 04:30-10:30, night shift 16:30-22:30). A night-shift clock-in
 * belongs to the date the shift STARTED. A clock-in outside every window is skipped
 * and reported (it is not a shift-start clock-in).
 *
 * Then the rosters of each work date + shift in the file are updated
 * (PunchDao.applyToRosters): clocked in = PRESENT, not clocked in = ABSENT
 * ("No clock-in"); marks a TL made by hand are never changed. People placed on a
 * roster later are marked PRESENT at once if they clocked in (RosterDao.insertEntry).
 *
 * Unknown employee IDs are skipped and reported. Re-importing the same file changes
 * nothing. All valid rows are saved in ONE transaction.
 */
public class PunchImportService {

    public static final String KIND = "PUNCHES";
    private static final int MAX_LISTED = 200;
    private static final Logger LOG = Logger.getLogger(PunchImportService.class.getName());

    private final DataSource dataSource;
    private final Clock clock;
    private final AuditDao auditDao = new AuditDao();
    private final ImportDao importDao = new ImportDao();
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final PunchDao punchDao = new PunchDao();
    private final ShiftDao shiftDao = new ShiftDao();

    public PunchImportService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public PunchImportService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
    }

    /** What one import did (shown on the import page). */
    public static final class Result {
        private final long importId;
        private final String status;
        private int rowsRead;
        private int skipped;
        private int saved;
        private int alreadyHad;
        private int markedPresent;
        private int markedAbsent;
        private final List<String> shifts = new ArrayList<String>();
        private final List<String> problems = new ArrayList<String>();

        Result(long importId, String status) {
            this.importId = importId;
            this.status = status;
        }

        public long getImportId() { return importId; }
        public String getStatus() { return status; }
        public int getRowsRead() { return rowsRead; }
        public int getSkipped() { return skipped; }
        /** New clock-ins stored. */
        public int getSaved() { return saved; }
        /** Clock-ins already stored by an earlier import. */
        public int getAlreadyHad() { return alreadyHad; }
        /** Roster rows set PRESENT / ABSENT from the clock-ins. */
        public int getMarkedPresent() { return markedPresent; }
        public int getMarkedAbsent() { return markedAbsent; }
        /** Work date + shift covered, e.g. "2026-12-01 DAY: 180 clocked in". */
        public List<String> getShifts() { return shifts; }
        public List<String> getProblems() { return problems; }
        public boolean isProcessed() { return !"FAILED".equals(status); }
    }

    /** Running counts for one import. */
    private static final class Run {
        int read;
        int skipped;
        int saved;
        int alreadyHad;
        int present;
        int absent;
        int notListed;
        final List<String> problems = new ArrayList<String>();
        final List<String> shifts = new ArrayList<String>();

        void problem(String text) {
            skipped++;
            if (problems.size() < MAX_LISTED) {
                problems.add(text);
            } else {
                notListed++;
            }
        }

        List<String> problemList() {
            List<String> out = new ArrayList<String>(problems);
            if (notListed > 0) {
                out.add("... and " + notListed + " more");
            }
            return out;
        }
    }

    /** A shift's clock-in window on one work date. */
    private static final class Window {
        final String shift;
        final LocalDate workDate;
        final LocalDateTime from;
        final LocalDateTime to;

        Window(String shift, LocalDate workDate, LocalDateTime start, int early, int late) {
            this.shift = shift;
            this.workDate = workDate;
            this.from = start.minusMinutes(early);
            this.to = start.plusMinutes(late);
        }

        boolean contains(LocalDateTime t) {
            return !t.isBefore(from) && !t.isAfter(to);
        }
    }

    /**
     * Runs one import.
     *
     * @param csv      the file's text (already decoded, see TextDecoding)
     * @param fileName for the import history only
     * @param actorId  ADMIN who uploaded it, or null for the drop folder
     * @param source   UPLOAD or FOLDER
     */
    public Result importCsv(Reader csv, String fileName, final Long actorId, String source) throws SQLException {
        synchronized (ImportLock.LOCK) {
            final long importId;
            try (Connection conn = dataSource.getConnection()) {
                importId = importDao.start(conn, KIND, source, fileName, actorId, auditDao.now());
            }
            final Run run = new Run();
            try {
                final List<AdpPunchParser.Row> rows = new ArrayList<AdpPunchParser.Row>();
                String headerProblem = readRows(csv, rows, run);
                if (headerProblem != null) {
                    return failed(importId, actorId, run, headerProblem);
                }
                if (run.read == 0) {
                    return failed(importId, actorId, run, "The file has no clock-in rows");
                }
                return Tx.run(dataSource, new Tx.Work<Result>() {
                    @Override
                    public Result run(Connection conn) throws SQLException {
                        applyAll(conn, rows, importId, run);
                        String status = run.read == run.skipped ? "FAILED" : (run.skipped > 0 ? "PARTIAL" : "OK");
                        String summary = summary(status, run);
                        importDao.finish(conn, importId, status, run.read, run.read - run.skipped, run.skipped,
                                report(summary, run), auditDao.now());
                        auditDao.log(conn, actorId, null, "PUNCH_IMPORT", "ADP_IMPORT", importId, summary);
                        return result(importId, status, run);
                    }
                });
            } catch (IOException | SQLException | RuntimeException e) {
                LOG.log(Level.SEVERE, "Clock-in import " + importId + " failed; nothing was saved", e);
                return failed(importId, actorId, new Run(), "Unexpected error; nothing was saved (details in the Tomcat log)");
            }
        }
    }

    /** Reads and checks every row. Returns a problem with the header, or null. */
    private static String readRows(Reader csv, List<AdpPunchParser.Row> rows, Run run) throws IOException {
        try (CsvReader reader = new CsvReader(csv)) {
            List<String> header = reader.next();
            if (header == null || AdpEmployeeParser.isBlank(header)) {
                return "The file is empty";
            }
            AdpPunchParser parser = new AdpPunchParser(header);
            String missing = parser.missing();
            if (missing != null) {
                return "The file needs " + missing + ". Is this the clock-in report?";
            }
            int lineNumber = 1;
            List<String> fields;
            while ((fields = reader.next()) != null) {
                lineNumber++;
                if (AdpEmployeeParser.isBlank(fields)) {
                    continue;
                }
                run.read++;
                try {
                    rows.add(parser.parse(fields, lineNumber));
                } catch (AdpPunchParser.RowException e) {
                    run.problem(e.getMessage());
                }
            }
        }
        return null;
    }

    private void applyAll(Connection conn, List<AdpPunchParser.Row> rows, long importId, Run run) throws SQLException {
        int early = Settings.getInt(conn, Settings.PUNCH_EARLY_MINUTES);
        int late = Settings.getInt(conn, Settings.PUNCH_LATE_MINUTES);
        List<String[]> shiftTimes = shiftDao.shiftTimes(conn);
        LocalDateTime now = LocalDateTime.now(clock);
        Map<String, Window> touched = new LinkedHashMap<String, Window>(); // work date + shift in this file
        Map<String, Integer> perShift = new LinkedHashMap<String, Integer>();

        for (AdpPunchParser.Row row : rows) {
            String prefix = "Row " + row.getRowNumber() + " (" + row.getWho() + ")";
            // By Associate ID, or by the ADP Position ID (owner, 2026-12-21: "Daily Attendance Total").
            EmployeeDao.ImportView emp = row.getAssociateId() != null
                    ? employeeDao.findForImport(conn, row.getAssociateId())
                    : employeeDao.findByPositionId(conn, row.getPositionId());
            if (emp == null) {
                run.problem(prefix + (row.getAssociateId() != null
                        ? ": no employee with this ID in ASPIRE (import the ADP employee report first)"
                        : ": no employee with this Position ID in ASPIRE (the ADP employee report needs a Position ID column)"));
                continue;
            }
            LocalDateTime at = at(row, now);
            Window w = windowOf(at, shiftTimes, early, late);
            if (w == null) {
                run.problem(prefix + ": clock-in " + at.toLocalDate() + " " + hhmm(at.toLocalTime())
                        + " is not near the start of any shift");
                continue;
            }
            String key = w.workDate + " " + w.shift;
            touched.put(key, w);
            if (punchDao.exists(conn, emp.employeeId, at)) {
                run.alreadyHad++;
            } else {
                punchDao.insert(conn, emp.employeeId, at, w.workDate, w.shift, importId);
                run.saved++;
            }
            Integer n = perShift.get(key);
            perShift.put(key, n == null ? 1 : n + 1);
        }

        RosterService rosters = new RosterService(dataSource, clock);
        for (Map.Entry<String, Window> e : touched.entrySet()) {
            int[] changed = applyToMarks(conn, rosters, e.getValue().workDate, e.getValue().shift);
            run.present += changed[0];
            run.absent += changed[1];
            run.shifts.add(e.getKey() + ": " + punchDao.count(conn, e.getValue().workDate, e.getValue().shift)
                    + " clocked in (" + perShift.get(e.getKey()) + " rows in this file)");
        }
    }

    /**
     * After an import (owner, 2026-12-10: attendance is ONE mark per person per day): everyone
     * who clocked in for this work date + shift is marked PRESENT, and everyone on a roster
     * (sections or forklift) who did not is marked ABSENT ("No clock-in"); source PUNCH. A mark
     * a TL / SV made by hand (MANUAL) is never changed. Returns {present, absent} marks changed.
     */
    private int[] applyToMarks(Connection conn, RosterService rosters, LocalDate workDate, String shift)
            throws SQLException {
        com.ajinusa.aspire.dao.AttendanceDao marks = new com.ajinusa.aspire.dao.AttendanceDao();
        Map<Long, String[]> before = marks.marks(conn, workDate, shift);
        java.util.Set<Long> punched = punchDao.firstPunches(conn, workDate, shift).keySet();
        java.util.Set<Long> people = new java.util.LinkedHashSet<Long>(punched);
        people.addAll(marks.onAnyRoster(conn, workDate, shift));
        int[] out = new int[2];
        for (Long id : people) {
            String[] b = before.get(id);
            if (b != null && "MANUAL".equals(b[1])) {
                continue; // the TL's own mark wins
            }
            String want = punched.contains(id) ? "PRESENT" : "ABSENT";
            if (rosters.markPlant(conn, null, workDate, shift, id, want, "PUNCH", null)) {
                out["PRESENT".equals(want) ? 0 : 1]++;
            }
        }
        return out;
    }

    /** The clock-in moment: the row's date, or the latest such time at or before now. */
    static LocalDateTime at(AdpPunchParser.Row row, LocalDateTime now) {
        if (row.getDate() != null) {
            return row.getDate().atTime(row.getTime());
        }
        LocalDateTime t = now.toLocalDate().atTime(row.getTime());
        return t.isAfter(now) ? t.minusDays(1) : t;
    }

    /** The shift (and work date) whose clock-in window holds this moment, or null. */
    private static Window windowOf(LocalDateTime at, List<String[]> shiftTimes, int early, int late) {
        for (String[] s : shiftTimes) {
            int start = ShiftClock.of(s[1], s[2]).startOfDay();
            // The shift may have started the day before, the same day or the next day.
            for (int d = -1; d <= 1; d++) {
                LocalDate workDate = at.toLocalDate().plusDays(d);
                Window w = new Window(s[0], workDate, workDate.atStartOfDay().plusMinutes(start), early, late);
                if (w.contains(at)) {
                    return w;
                }
            }
        }
        return null;
    }

    private static String hhmm(LocalTime t) {
        return String.format("%02d:%02d", t.getHour(), t.getMinute());
    }

    // ------------------------------------------------------------ finishing

    private Result failed(long importId, Long actorId, Run run, String reason) throws SQLException {
        run.problems.add(0, reason);
        String summary = "Clock-in import FAILED: " + reason;
        try (Connection conn = dataSource.getConnection()) {
            importDao.finish(conn, importId, "FAILED", run.read, 0, run.read, report(summary, run), auditDao.now());
            auditDao.log(conn, actorId, null, "PUNCH_IMPORT", "ADP_IMPORT", importId, summary);
        }
        Result r = new Result(importId, "FAILED");
        r.rowsRead = run.read;
        r.skipped = run.read;
        r.problems.addAll(run.problemList());
        return r;
    }

    private static Result result(long importId, String status, Run run) {
        Result r = new Result(importId, status);
        r.rowsRead = run.read;
        r.skipped = run.skipped;
        r.saved = run.saved;
        r.alreadyHad = run.alreadyHad;
        r.markedPresent = run.present;
        r.markedAbsent = run.absent;
        r.shifts.addAll(run.shifts);
        r.problems.addAll(run.problemList());
        return r;
    }

    private static String summary(String status, Run run) {
        return "Clock-in import " + status + ": " + run.read + " rows read, " + run.skipped + " skipped; "
                + run.saved + " new clock-ins, " + run.alreadyHad + " already imported; rosters: "
                + run.present + " marked present, " + run.absent + " marked no clock-in"
                + (run.shifts.isEmpty() ? "" : " (" + String.join("; ", run.shifts) + ")");
    }

    private static String report(String summary, Run run) {
        StringBuilder sb = new StringBuilder(summary);
        for (String p : run.problemList()) {
            sb.append('\n').append(p);
        }
        return sb.toString();
    }
}
