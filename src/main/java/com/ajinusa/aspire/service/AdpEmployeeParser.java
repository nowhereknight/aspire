package com.ajinusa.aspire.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.ajinusa.aspire.model.AdpEmployeeRow;
import com.ajinusa.aspire.util.AssociateIds;

/**
 * Reads the ADP employee report's header row and turns each data row into an
 * AdpEmployeeRow. (Adapted from the uniform app's AdpRowParser: same report,
 * same column names.)
 *
 * Column names live HERE ONLY. If ADP renames a column, change the constant.
 * Extra columns are ignored; column order does not matter.
 *
 * PRIVACY: the report may also contain "Birth Date" and "Tax ID (SSN)" (the
 * uniform app needs them). ASPIRE never reads those columns: no code here looks
 * them up, so their values are never stored, logged or shown.
 */
public class AdpEmployeeParser {

    // ---- ADP report column names (header row) ----
    public static final String COL_ID = "Associate ID";
    public static final String COL_NAME = "Payroll Name";
    public static final String COL_STATUS = "Position Status";
    public static final String COL_HIRE_DATE = "Hire Date";
    public static final String COL_DEPARTMENT = "Home Department Description";
    /**
     * Optional (owner, 2026-12-21): the ADP Position ID (e.g. HK0000072). The clock-in report
     * ("Daily Attendance Total") has no Associate ID, only the Position ID, so ASPIRE keeps it to
     * find people there. Column absent or blank = the Position ID on file stays.
     */
    public static final String COL_POSITION_ID = "Position ID";

    public static final List<String> REQUIRED_COLUMNS =
            Arrays.asList(COL_ID, COL_NAME, COL_STATUS, COL_HIRE_DATE, COL_DEPARTMENT);

    /**
     * Shift from the department (owner, 2026-11-30): ADP has no shift column; the
     * Home Department Description says it. "AM Assembly" = Day, "PM Assembly" = Night
     * (ignoring upper/lower case and extra spaces). Any other department: the import
     * leaves the shift as it is and ADMIN sets it on the Users screen.
     */
    public static final String DEPT_DAY = "AM Assembly";
    public static final String DEPT_NIGHT = "PM Assembly";
    public static final String SHIFT_DAY = "DAY";
    public static final String SHIFT_NIGHT = "NIGHT";

    /** The shift code a department means (DAY, NIGHT), or null if the department says nothing about it. */
    public static String shiftFromDepartment(String department) {
        String d = normalize(department);
        if (d.equals(normalize(DEPT_DAY))) {
            return SHIFT_DAY;
        }
        if (d.equals(normalize(DEPT_NIGHT))) {
            return SHIFT_NIGHT;
        }
        return null;
    }

    /** ADP writes dates as MM/DD/YYYY; Excel sometimes drops leading zeros (7/4/2026). */
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("M/d/uuuu").withResolverStyle(ResolverStyle.STRICT);

    private static final int MAX_NAME = 80;
    private static final int MAX_DEPARTMENT = 100;

    /** A row that cannot be imported; the message is English and never repeats other columns. */
    public static class RowException extends Exception {
        private static final long serialVersionUID = 1L;

        RowException(String message) {
            super(message);
        }
    }

    private final Map<String, Integer> columnIndex = new HashMap<String, Integer>();
    private final List<String> missing = new ArrayList<String>();

    /** @param header the file's first line */
    public AdpEmployeeParser(List<String> header) {
        for (int i = 0; i < header.size(); i++) {
            String name = normalize(header.get(i));
            if (!columnIndex.containsKey(name)) {
                columnIndex.put(name, i);
            }
        }
        for (String col : REQUIRED_COLUMNS) {
            if (!columnIndex.containsKey(normalize(col))) {
                missing.add(col);
            }
        }
    }

    /** Required columns the file does not have (empty = the header is fine). */
    public List<String> getMissingColumns() {
        return missing;
    }

    /** True if a header row looks like the ADP employee report (used to sort drop-folder files). */
    public static boolean looksLikeEmployeeReport(List<String> header) {
        return new AdpEmployeeParser(header).getMissingColumns().isEmpty();
    }

    /** Converts one data row. rowNumber is the line number in the file (header = 1). */
    public AdpEmployeeRow parse(List<String> fields, int rowNumber) throws RowException {
        String prefix = "Row " + rowNumber;

        String id = AssociateIds.normalize(get(fields, COL_ID));
        if (!AssociateIds.isValid(id)) {
            throw new RowException(prefix + ": Associate ID is missing or not valid (letters and digits, up to "
                    + AssociateIds.MAX_LENGTH + ")");
        }
        prefix = prefix + " (ID " + id + ")";

        // Payroll Name: "Last, First"
        String name = get(fields, COL_NAME);
        int comma = name.indexOf(',');
        String last = comma > 0 ? name.substring(0, comma).trim() : "";
        String first = comma > 0 ? name.substring(comma + 1).trim() : "";
        if (last.isEmpty() || first.isEmpty()) {
            throw new RowException(prefix + ": Payroll Name must be \"Last, First\"");
        }
        if (last.length() > MAX_NAME || first.length() > MAX_NAME) {
            throw new RowException(prefix + ": name is longer than " + MAX_NAME + " characters");
        }

        // Position Status: "Active" = ACTIVE; anything else (Terminated, Retired, Leave...) = TERMINATED.
        String rawStatus = get(fields, COL_STATUS);
        if (rawStatus.isEmpty()) {
            throw new RowException(prefix + ": Position Status is empty");
        }
        String status = rawStatus.equalsIgnoreCase("Active") ? AdpEmployeeRow.ACTIVE : AdpEmployeeRow.TERMINATED;

        // Hire Date: optional value; a value that is not a date skips the row.
        String rawHire = get(fields, COL_HIRE_DATE);
        LocalDate hireDate = null;
        if (!rawHire.isEmpty()) {
            try {
                hireDate = LocalDate.parse(rawHire, DATE);
            } catch (DateTimeParseException e) {
                throw new RowException(prefix + ": Hire Date \"" + rawHire + "\" is not a date (MM/DD/YYYY)");
            }
        }

        // Department: optional, shortened to fit the column.
        String department = get(fields, COL_DEPARTMENT);
        if (department.isEmpty()) {
            department = null;
        } else if (department.length() > MAX_DEPARTMENT) {
            department = department.substring(0, MAX_DEPARTMENT);
        }

        // Shift: from the department (AM Assembly = DAY, PM Assembly = NIGHT); null = no change.
        String shift = shiftFromDepartment(department);

        // Position ID: optional; letters and digits, upper case.
        String position = positionId(get(fields, COL_POSITION_ID));
        if (position != null && !AssociateIds.isValid(position)) {
            throw new RowException(prefix + ": Position ID is not valid (letters and digits, up to "
                    + AssociateIds.MAX_LENGTH + ")");
        }

        return new AdpEmployeeRow(rowNumber, id, first, last, status, hireDate, department, shift, position);
    }

    /** A Position ID in its stored form (trimmed, upper case), or null when blank. */
    public static String positionId(String raw) {
        String p = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        return p.isEmpty() ? null : p;
    }

    /** True if every field in the line is blank (such lines are skipped). */
    public static boolean isBlank(List<String> fields) {
        for (String f : fields) {
            if (f != null && !f.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private String get(List<String> fields, String column) {
        Integer i = columnIndex.get(normalize(column));
        return i == null || i >= fields.size() ? "" : fields.get(i).trim();
    }

    /** Header matching ignores case, extra spaces, and the invisible marker Excel puts at the start of a file. */
    private static String normalize(String header) {
        return (header == null ? "" : header.replace("﻿", "")).trim().replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }
}
