package com.ajinusa.aspire.service;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.ImportDao;
import com.ajinusa.aspire.dao.WarningDao;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.model.Warning;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.AssociateIds;
import com.ajinusa.aspire.util.CsvReader;

/**
 * HR's attendance CSV (owner, 2026-12-05; "it may change in the future"): ONE ROW = ONE
 * attendance warning for that person, at their next attendance level, waiting for an SV to
 * serve it. Columns (names in the lists below, case and spaces ignored): employee ID and
 * incident date are required; type (Tardy / Absence ...) and description are optional and
 * make up the warning's reason.
 *
 * Re-importing the same row creates nothing (each row's fingerprint is kept in
 * warning.import_key). Unknown and terminated employees are skipped and reported. Rows are
 * added oldest incident first, so two rows for one person become e.g. 1st then 2nd. Uploaded
 * by HR or ADMIN; the file stays in memory. Logged in adp_import (kind WARNINGS) and audit_log.
 */
public class WarningImportService {

    public static final String KIND = "WARNINGS";
    public static final List<String> ID_NAMES = Collections.unmodifiableList(
            Arrays.asList("Associate ID", "Employee ID", "File Number", "ID"));
    public static final List<String> DATE_NAMES = Collections.unmodifiableList(
            Arrays.asList("Incident Date", "Date", "Occurrence Date"));
    public static final List<String> TYPE_NAMES = Collections.unmodifiableList(
            Arrays.asList("Type", "Occurrence Type", "Category"));
    public static final List<String> TEXT_NAMES = Collections.unmodifiableList(
            Arrays.asList("Description", "Details", "Reason", "Comment"));

    private static final int MAX_LISTED = 200;
    private static final Logger LOG = Logger.getLogger(WarningImportService.class.getName());
    private static final DateTimeFormatter[] DATES = {
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("M/d/yyyy", Locale.US),
        DateTimeFormatter.ofPattern("M/d/yy", Locale.US),
        DateTimeFormatter.ofPattern("M-d-yyyy", Locale.US)
    };

    private final DataSource dataSource;
    private final Clock clock;
    private final AuditDao auditDao;
    private final ImportDao importDao = new ImportDao();
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final WarningDao warningDao = new WarningDao();

    public WarningImportService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public WarningImportService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
        this.auditDao = new AuditDao(clock);
    }

    /** What one import did (shown on the import page). */
    public static final class Result {
        private final String status;
        private int rowsRead;
        private int created;
        private int alreadyHad;
        private final List<String> problems = new ArrayList<String>();

        Result(String status) {
            this.status = status;
        }

        public String getStatus() { return status; }
        public int getRowsRead() { return rowsRead; }
        public int getCreated() { return created; }
        public int getAlreadyHad() { return alreadyHad; }
        public int getSkipped() { return problems.size(); }
        public List<String> getProblems() { return problems; }
    }

    /** One row of the file. */
    static final class Row {
        int line;
        String associateId;
        LocalDate date;
        String type;
        String text;
        String key;
    }

    public Result importCsv(Reader csv, String fileName, final long actorId) throws SQLException {
        synchronized (ImportLock.LOCK) {
            final long importId;
            try (Connection conn = dataSource.getConnection()) {
                importId = importDao.start(conn, KIND, "UPLOAD", fileName, actorId, auditDao.now());
            }
            final List<String> problems = new ArrayList<String>();
            final List<Row> rows = new ArrayList<Row>();
            final int[] read = {0};
            try {
                String bad = readRows(csv, rows, problems, read);
                if (bad == null && read[0] == 0) {
                    bad = "The file has no rows";
                }
                if (bad != null) {
                    problems.add(0, bad);
                    return finish(importId, actorId, "FAILED", read[0], 0, 0, problems);
                }
                rows.sort((a, b) -> a.date.compareTo(b.date) != 0 ? a.date.compareTo(b.date) : a.line - b.line);
                return Tx.run(dataSource, new Tx.Work<Result>() {
                    @Override
                    public Result run(Connection conn) throws SQLException {
                        WarningService warnings = new WarningService(dataSource, clock);
                        int created = 0;
                        int had = 0;
                        for (Row r : rows) {
                            String prefix = "Row " + r.line + " (ID " + r.associateId + ")";
                            if (warningDao.importKeyExists(conn, r.key)) {
                                had++;
                                continue;
                            }
                            EmployeeDao.Account a = employeeDao.findAccountByAssociateId(conn, r.associateId);
                            UserRow p = a == null ? null : employeeDao.findUser(conn, a.employeeId);
                            if (p == null) {
                                problem(problems, prefix + ": no employee with this ID in ASPIRE");
                                continue;
                            }
                            if (!p.isActive()) {
                                problem(problems, prefix + ": the employee is not active");
                                continue;
                            }
                            Warning w = new Warning();
                            w.setEmployeeId(p.getEmployeeId());
                            w.setKind(Warning.ATTENDANCE);
                            w.setIncidentDate(r.date);
                            w.setReason(reason(r));
                            w.setSource("HR_IMPORT");
                            long id = warnings.add(conn, w, null, importId, r.key);
                            auditDao.log(conn, actorId, null, "WARNING_ADD", "EMPLOYEE", p.getEmployeeId(),
                                    "Warning #" + id + " " + p.getAssociateId() + ": ATTENDANCE " + w.getLevelCode()
                                    + ", incident " + r.date + " (HR import #" + importId + ")");
                            created++;
                        }
                        int skipped = problems.size();
                        String status = created + had == 0 ? "FAILED" : skipped > 0 ? "PARTIAL" : "OK";
                        String summary = summary(status, read[0], created, had, skipped);
                        importDao.finish(conn, importId, status, read[0], created + had, skipped,
                                report(summary, problems), auditDao.now());
                        auditDao.log(conn, actorId, null, "WARNING_IMPORT", "ADP_IMPORT", importId, summary);
                        Result res = new Result(status);
                        res.rowsRead = read[0];
                        res.created = created;
                        res.alreadyHad = had;
                        res.problems.addAll(problems);
                        return res;
                    }
                });
            } catch (IOException | SQLException | RuntimeException e) {
                LOG.log(Level.SEVERE, "Warning import " + importId + " failed; nothing was saved", e);
                return finish(importId, actorId, "FAILED", read[0], 0, 0,
                        new ArrayList<String>(Collections.singletonList(
                                "Unexpected error; nothing was saved (details in the Tomcat log)")));
            }
        }
    }

    /** Reads the rows; returns a problem with the whole file, or null. */
    static String readRows(Reader csv, List<Row> rows, List<String> problems, int[] read) throws IOException {
        try (CsvReader reader = new CsvReader(csv)) {
            List<String> header = reader.next();
            if (header == null || AdpEmployeeParser.isBlank(header)) {
                return "The file is empty";
            }
            int id = column(header, ID_NAMES);
            int date = column(header, DATE_NAMES);
            int type = column(header, TYPE_NAMES);
            int text = column(header, TEXT_NAMES);
            if (id < 0 || date < 0) {
                return "The file needs the columns " + ID_NAMES.get(0) + " and " + DATE_NAMES.get(0)
                        + ". Is this the attendance report?";
            }
            int line = 1;
            List<String> f;
            while ((f = reader.next()) != null) {
                line++;
                if (AdpEmployeeParser.isBlank(f)) {
                    continue;
                }
                read[0]++;
                Row r = new Row();
                r.line = line;
                r.associateId = AssociateIds.normalize(cell(f, id));
                r.type = cell(f, type);
                r.text = cell(f, text);
                if (r.associateId == null || r.associateId.isEmpty()) {
                    problem(problems, "Row " + line + ": no employee ID");
                    continue;
                }
                r.date = date(cell(f, date));
                if (r.date == null) {
                    problem(problems, "Row " + line + " (ID " + r.associateId + "): the incident date \""
                            + cell(f, date) + "\" is not a date (use 2026-12-01 or 12/1/2026)");
                    continue;
                }
                r.key = fingerprint(r.associateId + "|" + r.date + "|" + r.type.toUpperCase() + "|" + r.text.toUpperCase());
                rows.add(r);
            }
        }
        return null;
    }

    /** "Tardy: 3 tardies in 30 days" (type and description, whichever there are). */
    static String reason(Row r) {
        String s = r.type.isEmpty() ? r.text : r.text.isEmpty() ? r.type : r.type + ": " + r.text;
        if (s.isEmpty()) {
            s = "Attendance (HR report)";
        }
        return s.length() > WarningService.MAX_TEXT ? s.substring(0, WarningService.MAX_TEXT) : s;
    }

    static LocalDate date(String s) {
        String t = s == null ? "" : s.trim();
        if (t.length() > 10 && t.charAt(10) == ' ') {
            t = t.substring(0, 10); // "2026-12-01 00:00"
        }
        for (DateTimeFormatter f : DATES) {
            try {
                return LocalDate.parse(t, f);
            } catch (DateTimeParseException e) {
                // try the next layout
            }
        }
        return null;
    }

    private static int column(List<String> header, List<String> names) {
        for (int i = 0; i < header.size(); i++) {
            String h = norm(header.get(i));
            for (String n : names) {
                if (h.equals(norm(n))) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static String norm(String s) {
        return s == null ? "" : s.replace("﻿", "").replaceAll("[\\s_]+", "").toLowerCase(Locale.ROOT);
    }

    private static String cell(List<String> f, int i) {
        return i < 0 || i >= f.size() || f.get(i) == null ? "" : f.get(i).trim();
    }

    static String fingerprint(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void problem(List<String> problems, String text) {
        if (problems.size() < MAX_LISTED) {
            problems.add(text);
        }
    }

    private Result finish(long importId, long actorId, String status, int read, int ok, int skipped,
                          List<String> problems) throws SQLException {
        String summary = summary(status, read, 0, 0, problems.size());
        try (Connection conn = dataSource.getConnection()) {
            importDao.finish(conn, importId, status, read, ok, Math.max(skipped, read), report(summary, problems),
                    auditDao.now());
            auditDao.log(conn, actorId, null, "WARNING_IMPORT", "ADP_IMPORT", importId, summary);
        }
        Result r = new Result(status);
        r.rowsRead = read;
        r.problems.addAll(problems);
        return r;
    }

    private static String summary(String status, int read, int created, int had, int skipped) {
        return "Attendance warning import " + status + ": " + read + " rows read, " + created + " warnings created, "
                + had + " already imported, " + skipped + " skipped";
    }

    private static String report(String summary, List<String> problems) {
        StringBuilder sb = new StringBuilder(summary);
        for (String p : problems) {
            sb.append('\n').append(p);
        }
        return sb.length() > 3900 ? sb.substring(0, 3900) : sb.toString();
    }

    /**
     * A sample file for testing (owner, 2026-12-05): up to 5 active operators, each with a
     * tardy or absence in the last two weeks. Same layout the import reads.
     */
    public String sampleCsv() throws SQLException {
        StringBuilder sb = new StringBuilder("Associate ID,Payroll Name,Incident Date,Type,Description\r\n");
        LocalDate today = LocalDate.now(clock);
        String[][] cases = {
            {"Tardy", "3 tardies in 30 days"},
            {"Absence", "No call, no show"},
            {"Tardy", "Clocked in 25 minutes late"},
            {"Absence", "2 unexcused absences in 30 days"},
            {"Early leave", "Left 2 hours early without approval"}
        };
        try (Connection conn = dataSource.getConnection()) {
            int i = 0;
            for (UserRow u : employeeDao.searchUsers(conn, null, "ACTIVE", false, null, "OPERATOR",
                    com.ajinusa.aspire.model.PageRequest.parse(null, "10", "id", null,
                            EmployeeDao.USER_SORT_KEYS, "id", true)).getRows()) {
                if (i >= cases.length) {
                    continue;
                }
                sb.append(csv(u.getAssociateId())).append(',')
                        .append(csv(u.getLastName() + ", " + u.getFirstName())).append(',')
                        .append(today.minusDays(2 + 3L * i)).append(',')
                        .append(csv(cases[i][0])).append(',').append(csv(cases[i][1])).append("\r\n");
                i++;
            }
        }
        return sb.toString();
    }

    private static String csv(String s) {
        String v = s == null ? "" : s;
        return v.contains(",") || v.contains("\"") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }
}
