package com.ajinusa.aspire.service;

import java.io.IOException;
import java.io.Reader;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AreaDao;
import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.EmployeeDao.ImportView;
import com.ajinusa.aspire.dao.ImportDao;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.model.AdpEmployeeRow;
import com.ajinusa.aspire.model.EmployeeImportResult;
import com.ajinusa.aspire.model.PersonName;
import com.ajinusa.aspire.model.Role;
import com.ajinusa.aspire.util.CsvReader;
import com.ajinusa.aspire.util.KoreanNames;

/**
 * Imports the daily ADP employee report (CSV). (Same pattern as the uniform app.)
 *
 * For each valid row, by Associate ID (upsert):
 *  - new employee              -> added as OPERATOR (ADMIN gives roles on screen)
 *  - existing, something new   -> name, department, hire date, status, Position ID updated
 *  - becomes not "Active"      -> TERMINATED: can no longer sign in, never shown in
 *                                 rosters or coverage; all history stays
 *  - "Active" again            -> re-hired (ACTIVE)
 * Role, password and led lines are never changed by the import.
 *
 * Shift (owner, 2026-11-30): from the department. "AM Assembly" = DAY, "PM Assembly"
 * = NIGHT (AdpEmployeeParser). Any other department leaves the shift as it is; ADMIN
 * sets it on screen. When the shift of a team leader with lines or of a supervisor
 * with areas changes, the run gets a note: their lines / areas need a look.
 *
 * Employees missing from the file are NOT changed (the file may be partial).
 * Invalid rows are skipped and reported (status PARTIAL). All valid rows are
 * saved in ONE transaction. Every run is logged in adp_import and audit_log.
 */
public class AdpEmployeeImportService {

    public static final String KIND = "EMPLOYEES";
    private static final int MAX_LISTED = 200;
    private static final Logger LOG = Logger.getLogger(AdpEmployeeImportService.class.getName());

    private final DataSource dataSource;
    private final AuditDao auditDao;
    private final ImportDao importDao = new ImportDao();
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final ShiftDao shiftDao = new ShiftDao();
    private final AreaDao areaDao = new AreaDao();

    public AdpEmployeeImportService(DataSource dataSource) {
        this(dataSource, new AuditDao());
    }

    public AdpEmployeeImportService(DataSource dataSource, AuditDao auditDao) {
        this.dataSource = dataSource;
        this.auditDao = auditDao;
    }

    /** Running counts and messages for one import. */
    private static final class Run {
        int read;
        int added;
        int updated;
        int terminated;
        int rehired;
        int unchanged;
        int shiftsChanged;
        final List<String> problems = new ArrayList<String>();
        final List<String> notes = new ArrayList<String>();
        int problemsNotListed;
        int notesNotListed;
        int skipped;

        void problem(String text) {
            skipped++;
            if (problems.size() < MAX_LISTED) {
                problems.add(text);
            } else {
                problemsNotListed++;
            }
        }

        void note(String text) {
            if (notes.size() < MAX_LISTED) {
                notes.add(text);
            } else {
                notesNotListed++;
            }
        }

        List<String> problemList() {
            return withMore(problems, problemsNotListed);
        }

        List<String> noteList() {
            return withMore(notes, notesNotListed);
        }

        private static List<String> withMore(List<String> list, int more) {
            List<String> out = new ArrayList<String>(list);
            if (more > 0) {
                out.add("... and " + more + " more");
            }
            return out;
        }
    }

    /**
     * Runs one import.
     *
     * @param csv      the file's text (already decoded, see TextDecoding)
     * @param fileName for the import history only
     * @param actorId  ADMIN who uploaded it, or null for the drop-folder job
     * @param source   UPLOAD or FOLDER
     */
    public EmployeeImportResult importCsv(Reader csv, String fileName, final Long actorId, String source)
            throws SQLException {
        synchronized (ImportLock.LOCK) {
            final long importId;
            try (Connection conn = dataSource.getConnection()) {
                importId = importDao.start(conn, KIND, source, fileName, actorId, auditDao.now());
            }
            final Run run = new Run();
            try {
                final List<AdpEmployeeRow> rows = new ArrayList<AdpEmployeeRow>();
                String headerProblem = readRows(csv, rows, run);
                if (headerProblem != null) {
                    return failed(importId, actorId, run, headerProblem);
                }
                if (run.read == 0) {
                    return failed(importId, actorId, run, "The file has no employee rows");
                }
                return Tx.run(dataSource, new Tx.Work<EmployeeImportResult>() {
                    @Override
                    public EmployeeImportResult run(Connection conn) throws SQLException {
                        applyAll(conn, rows, actorId, run);
                        String status = run.read == run.skipped ? "FAILED" : (run.skipped > 0 ? "PARTIAL" : "OK");
                        String summary = summary(status, run);
                        importDao.finish(conn, importId, status, run.read, run.read - run.skipped, run.skipped,
                                report(summary, run), auditDao.now());
                        auditDao.log(conn, actorId, null, "ADP_EMPLOYEE_IMPORT", "ADP_IMPORT", importId, summary);
                        return result(importId, status, run);
                    }
                });
            } catch (IOException | SQLException | RuntimeException e) {
                LOG.log(Level.SEVERE, "ADP employee import " + importId + " failed; nothing was saved", e);
                return failed(importId, actorId, new Run(), "Unexpected error; nothing was saved (details in the Tomcat log)");
            }
        }
    }

    /** Reads and checks every row. Returns a problem with the header, or null. */
    private static String readRows(Reader csv, List<AdpEmployeeRow> rows, Run run) throws IOException {
        try (CsvReader reader = new CsvReader(csv)) {
            List<String> header = reader.next();
            if (header == null || AdpEmployeeParser.isBlank(header)) {
                return "The file is empty";
            }
            AdpEmployeeParser parser = new AdpEmployeeParser(header);
            if (!parser.getMissingColumns().isEmpty()) {
                return "Missing column(s): " + String.join(", ", parser.getMissingColumns())
                        + ". Is this the ADP employee report?";
            }

            Set<String> seen = new HashSet<String>();
            Set<String> positions = new HashSet<String>();
            int lineNumber = 1;
            List<String> fields;
            while ((fields = reader.next()) != null) {
                lineNumber++;
                if (AdpEmployeeParser.isBlank(fields)) {
                    continue;
                }
                run.read++;
                try {
                    AdpEmployeeRow row = parser.parse(fields, lineNumber);
                    if (!seen.add(row.getAssociateId())) {
                        run.problem("Row " + lineNumber + " (ID " + row.getAssociateId()
                                + "): the same Associate ID appears earlier in the file");
                        continue;
                    }
                    if (row.getPositionId() != null && !positions.add(row.getPositionId())) {
                        run.problem("Row " + lineNumber + " (ID " + row.getAssociateId()
                                + "): the same Position ID appears earlier in the file");
                        continue;
                    }
                    rows.add(row);
                } catch (AdpEmployeeParser.RowException e) {
                    run.problem(e.getMessage());
                }
            }
        }
        return null;
    }

    private void applyAll(Connection conn, List<AdpEmployeeRow> rows, Long actorId, Run run) throws SQLException {
        Map<String, String> shifts = shiftDao.lookupByCodeOrName(conn);

        for (AdpEmployeeRow row : rows) {
            // One list of employees with AJIN Connect (owner, 2026-12-19): someone only AJIN Connect's
            // import added is in the list already, but new to this import (added, OPERATOR).
            ImportView listed = employeeDao.findForImport(conn, row.getAssociateId());
            ImportView existing = listed != null && employeeDao.knownToImport(conn, row.getAssociateId())
                    ? listed : null;

            // Shift from the department (AM / PM Assembly); any other department keeps what is on file.
            String shift = existing == null ? null : existing.shiftCode;
            if (row.getShiftCode() != null) {
                if (shifts.containsKey(row.getShiftCode())) {
                    shift = row.getShiftCode();
                } else {
                    run.note("Row " + row.getRowNumber() + " (ID " + row.getAssociateId() + "): shift "
                            + row.getShiftCode() + " is not in use in ASPIRE; shift not changed");
                }
            }
            if (existing != null && !Objects.equals(existing.shiftCode, shift)) {
                run.shiftsChanged++;
                noteLeadership(conn, row, existing, shift, run);
            }

            // The stored spelling counts even for someone new to this import (a typed English name stays).
            PersonName name = nameFrom(row, listed == null ? null : listed.name);

            if (existing == null) {
                long id = employeeDao.insertFromImport(conn, row.getAssociateId(), name,
                        row.getDepartment(), row.getHireDate(), row.getStatus(), shift);
                run.added++;
                auditDao.log(conn, actorId, null, "EMPLOYEE_ADDED", "EMPLOYEE", id,
                        "Employee " + row.getAssociateId() + " added from ADP (" + row.getStatus() + ")");
                storePosition(conn, row, id, run);
                continue;
            }

            List<String> changed = new ArrayList<String>();
            if (!existing.name.sameAs(name) || existing.name.isTyped() != name.isTyped()) {
                changed.add("name");
            }
            if (!Objects.equals(existing.department, row.getDepartment())) {
                changed.add("department");
            }
            if (!Objects.equals(existing.hireDate, row.getHireDate())) {
                changed.add("hire date");
            }
            if (!Objects.equals(existing.shiftCode, shift)) {
                changed.add("shift " + dash(existing.shiftCode) + " -> " + dash(shift));
            }
            // Position ID (owner, 2026-12-21): stored apart; blank in the file = the one on file stays.
            if (row.getPositionId() != null && !row.getPositionId().equals(existing.positionId)) {
                storePosition(conn, row, existing.employeeId, run);
                changed.add("Position ID");
            }
            boolean statusChanged = !Objects.equals(existing.status, row.getStatus());
            if (!statusChanged && changed.isEmpty()) {
                run.unchanged++;
                continue;
            }

            employeeDao.updateFromImport(conn, existing.employeeId, name,
                    row.getDepartment(), row.getHireDate(), row.getStatus(), shift);
            String what = changed.isEmpty() ? "" : " (" + String.join(", ", changed) + ")";
            if (statusChanged && AdpEmployeeRow.TERMINATED.equals(row.getStatus())) {
                run.terminated++;
                auditDao.log(conn, actorId, null, "EMPLOYEE_TERMINATED", "EMPLOYEE", existing.employeeId,
                        "Employee " + row.getAssociateId() + ": status from ADP is not Active" + what);
            } else if (statusChanged) {
                run.rehired++;
                auditDao.log(conn, actorId, null, "EMPLOYEE_REHIRED", "EMPLOYEE", existing.employeeId,
                        "Employee " + row.getAssociateId() + ": Active again in ADP" + what);
            } else {
                run.updated++;
                auditDao.log(conn, actorId, null, "EMPLOYEE_UPDATED", "EMPLOYEE", existing.employeeId,
                        "Employee " + row.getAssociateId() + " updated from ADP" + what);
            }
        }
    }

    /**
     * Stores the row's Position ID (if any) on the person. Someone else who had it loses it, with a
     * note (ADP gave the position to another person).
     */
    private void storePosition(Connection conn, AdpEmployeeRow row, long employeeId, Run run) throws SQLException {
        if (row.getPositionId() == null) {
            return;
        }
        if (employeeDao.setPositionId(conn, employeeId, row.getPositionId()) > 0) {
            run.note("Row " + row.getRowNumber() + " (ID " + row.getAssociateId() + "): Position ID "
                    + row.getPositionId() + " was on another employee; it is now this employee's");
        }
    }

    /**
     * The name to store for an ADP row (owner, 2026-11-30):
     *  - ADP name in English letters: stored as it is (no Korean spelling).
     *  - ADP name in Korean letters: kept as the Korean spelling; the English spelling
     *    is the one ADMIN typed if the Korean name has not changed, else ASPIRE's
     *    automatic spelling (util.KoreanNames).
     */
    static PersonName nameFrom(AdpEmployeeRow row, PersonName before) {
        String last = row.getLastName();
        String first = row.getFirstName();
        if (!KoreanNames.hasKorean(last) && !KoreanNames.hasKorean(first)) {
            return new PersonName(last, first, null, null, false);
        }
        if (before != null && before.isTyped() && Objects.equals(before.getLastKo(), last)
                && Objects.equals(before.getFirstKo(), first)) {
            return new PersonName(before.getLast(), before.getFirst(), last, first, true);
        }
        return new PersonName(KoreanNames.surname(last), KoreanNames.given(first), last, first, false);
    }

    /**
     * A team leader's lines and a supervisor's areas were set up for their old shift.
     * The import still follows ADP, but tells ADMIN where to look:
     *  - TL: their lines now count on the new shift (Line leaders screen);
     *  - SV: they no longer manage their areas on the old shift (Areas screen).
     */
    private void noteLeadership(Connection conn, AdpEmployeeRow row, ImportView existing, String shift, Run run)
            throws SQLException {
        String who = "Row " + row.getRowNumber() + " (ID " + row.getAssociateId() + "): shift "
                + dash(existing.shiftCode) + " -> " + dash(shift) + " from the department; ";
        if (Role.TL.equals(existing.role)) {
            int lines = employeeDao.lineIds(conn, existing.employeeId).size();
            if (lines > 0) {
                run.note(who + "this team leader leads " + lines + " line(s): check the Line leaders screen");
            }
        } else if (Role.SV.equals(existing.role)) {
            int areas = areaDao.areasOf(conn, existing.employeeId);
            if (areas > 0) {
                run.note(who + "this supervisor is in charge of " + areas
                        + " area shift(s) on the old shift: pick a new supervisor on the Areas screen");
            }
        }
    }

    // ------------------------------------------------------------ finishing

    private EmployeeImportResult failed(long importId, Long actorId, Run run, String reason) throws SQLException {
        run.problems.add(0, reason);
        String summary = "ADP employee import FAILED: " + reason;
        try (Connection conn = dataSource.getConnection()) {
            importDao.finish(conn, importId, "FAILED", run.read, 0, run.read, report(summary, run), auditDao.now());
            auditDao.log(conn, actorId, null, "ADP_EMPLOYEE_IMPORT", "ADP_IMPORT", importId, summary);
        }
        return new EmployeeImportResult(importId, "FAILED", run.read, run.read, 0, 0, 0, 0, 0, 0,
                run.problemList(), run.noteList());
    }

    private static EmployeeImportResult result(long importId, String status, Run run) {
        return new EmployeeImportResult(importId, status, run.read, run.skipped, run.added, run.updated,
                run.terminated, run.rehired, run.unchanged, run.shiftsChanged, run.problemList(), run.noteList());
    }

    private static String summary(String status, Run run) {
        return "ADP employee import " + status + ": " + run.read + " rows read, " + run.skipped + " skipped; "
                + run.added + " added, " + run.updated + " updated, " + run.terminated + " terminated, "
                + run.rehired + " re-hired, " + run.unchanged + " unchanged; "
                + run.shiftsChanged + " shift(s) changed from the department";
    }

    private static String report(String summary, Run run) {
        StringBuilder sb = new StringBuilder(summary);
        for (String p : run.problemList()) {
            sb.append('\n').append(p);
        }
        for (String n : run.noteList()) {
            sb.append("\nNote: ").append(n);
        }
        return sb.toString();
    }

    private static String dash(String s) {
        return s == null ? "-" : s;
    }
}
