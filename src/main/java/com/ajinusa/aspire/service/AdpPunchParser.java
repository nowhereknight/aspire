package com.ajinusa.aspire.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.ajinusa.aspire.util.AssociateIds;

/**
 * Reads the clock-in (ATD) report (Phase 5, owner 2026-12-01): one row per clock-in
 * with 3 fields: employee ID, date and clock-in time. Any other columns are ignored.
 *
 * Who (owner, 2026-12-21, ADP "Daily Attendance Total"): that report has no Associate ID; it has
 * the ADP Position ID (HK0000072), and a File Number only for some. So a row names its person by
 * the Associate ID column when there is one and the cell is filled, else by the Position ID
 * (stored by the employee import, aspire_employee.position_id). "File Number" is read as the
 * Associate ID only when the file has neither of those columns (the older layout).
 *
 * The report's layout is not final, so each field accepts several header names
 * (ignoring case and extra spaces). Column names live HERE ONLY: add a name to a
 * list if the real report calls a column something else.
 *
 * Values accepted:
 *   date: MM/DD/YYYY (7/4/2026 too) or YYYY-MM-DD. The Date column is OPTIONAL: without
 *         it (or with a blank cell) the clock-in is taken as the latest time of day at
 *         or before the import (a 06:40 report: 06:25 = today, 18:25 = yesterday).
 *   time: 6:25, 06:25:13, 6:25 AM, 6:25PM. The time cell may also hold the date
 *         ("12/01/2026 6:25 AM"); then the Date column is not needed.
 */
public class AdpPunchParser {

    // ---- header names accepted for each field ----
    public static final List<String> ASSOCIATE_NAMES = Arrays.asList(
            "Associate ID", "Employee ID", "Emp ID", "ID", "Badge");
    public static final List<String> POSITION_NAMES = Arrays.asList("Position ID");
    public static final List<String> FILE_NUMBER_NAMES = Arrays.asList("File Number");
    /** Every employee column accepted (shown on the import page). */
    public static final List<String> ID_NAMES = Arrays.asList(
            "Associate ID", "Position ID", "Employee ID", "Emp ID", "ID", "File Number", "Badge");
    public static final List<String> DATE_NAMES = Arrays.asList(
            "Date", "Punch Date", "Work Date", "Clock In Date", "In Date");
    public static final List<String> TIME_NAMES = Arrays.asList(
            "Clock In", "Clocked In", "Clock-In", "Time In", "In Punch", "In", "Punch Time", "Time",
            "Clock In Time", "In Time", "Punch");

    private static final DateTimeFormatter US_DATE =
            DateTimeFormatter.ofPattern("M/d/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern TIME = Pattern.compile("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?\\s*([AP])\\.?M?\\.?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME_24 = Pattern.compile("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?");

    /** One clock-in read from the file. date null = not in the file (taken from the import time). */
    public static final class Row {
        private final int rowNumber;
        private final String associateId;
        private final String positionId;
        private final LocalDate date;
        private final LocalTime time;

        Row(int rowNumber, String associateId, String positionId, LocalDate date, LocalTime time) {
            this.rowNumber = rowNumber;
            this.associateId = associateId;
            this.positionId = positionId;
            this.date = date;
            this.time = time;
        }

        public int getRowNumber() { return rowNumber; }
        /** The Associate ID, or null when the row names the person by Position ID. */
        public String getAssociateId() { return associateId; }
        /** The ADP Position ID, or null when the row has an Associate ID. */
        public String getPositionId() { return positionId; }
        /** "ID 1234" or "Position ID HK0000072", for messages. */
        public String getWho() { return associateId != null ? "ID " + associateId : "Position ID " + positionId; }
        public LocalDate getDate() { return date; }
        public LocalTime getTime() { return time; }
    }

    /** A row that cannot be imported; English message. */
    public static class RowException extends Exception {
        private static final long serialVersionUID = 1L;

        RowException(String message) {
            super(message);
        }
    }

    private final Integer idCol;
    private final Integer positionCol;
    private final Integer dateCol;
    private final Integer timeCol;

    /** @param header the file's first line */
    public AdpPunchParser(List<String> header) {
        Map<String, Integer> index = new HashMap<String, Integer>();
        for (int i = 0; i < header.size(); i++) {
            String name = normalize(header.get(i));
            if (!index.containsKey(name)) {
                index.put(name, i);
            }
        }
        positionCol = find(index, POSITION_NAMES);
        Integer associate = find(index, ASSOCIATE_NAMES);
        // File Number only in the older layout (neither Associate ID nor Position ID).
        idCol = associate != null || positionCol != null ? associate : find(index, FILE_NUMBER_NAMES);
        dateCol = find(index, DATE_NAMES);
        timeCol = find(index, TIME_NAMES);
    }

    /** What the header lacks ("employee ID", "clock-in time"), or null if it is usable. */
    public String missing() {
        boolean noId = idCol == null && positionCol == null;
        if (noId && timeCol == null) {
            return "an employee ID column (" + String.join(" / ", ID_NAMES) + ") and a clock-in time column ("
                    + String.join(" / ", TIME_NAMES) + ")";
        }
        if (noId) {
            return "an employee ID column (" + String.join(" / ", ID_NAMES) + ")";
        }
        if (timeCol == null) {
            return "a clock-in time column (" + String.join(" / ", TIME_NAMES) + ")";
        }
        return null;
    }

    /** True if a header row looks like the clock-in report (drop folder). */
    public static boolean looksLikePunchReport(List<String> header) {
        return new AdpPunchParser(header).missing() == null;
    }

    /** Converts one data row. rowNumber = line number in the file (header = 1). */
    public Row parse(List<String> fields, int rowNumber) throws RowException {
        String prefix = "Row " + rowNumber;
        String id = AssociateIds.normalize(get(fields, idCol));
        String position = null;
        if (id.isEmpty()) {
            id = null;
            position = AdpEmployeeParser.positionId(get(fields, positionCol));
            if (position == null || !AssociateIds.isValid(position)) {
                throw new RowException(prefix + ": employee ID is missing or not valid");
            }
            prefix = prefix + " (Position ID " + position + ")";
        } else if (!AssociateIds.isValid(id)) {
            throw new RowException(prefix + ": employee ID is missing or not valid");
        } else {
            prefix = prefix + " (ID " + id + ")";
        }

        String rawTime = get(fields, timeCol);
        if (rawTime.isEmpty()) {
            throw new RowException(prefix + ": clock-in time is empty");
        }
        // The time cell may start with a date: "12/01/2026 6:25 AM", "2026-12-01 06:25".
        LocalDate date = null;
        String timeText = rawTime;
        String[] parts = rawTime.trim().split("\\s+", 2);
        if (parts.length == 2 && (parts[0].contains("/") || parts[0].matches("\\d{4}-\\d{1,2}-\\d{1,2}"))) {
            date = parseDate(parts[0], prefix);
            timeText = parts[1];
        } else if (rawTime.contains("T") && rawTime.matches("\\d{4}-\\d{2}-\\d{2}T.*")) { // 2026-12-01T06:25
            date = parseDate(rawTime.substring(0, 10), prefix);
            timeText = rawTime.substring(11);
        }
        LocalTime time = parseTime(timeText);
        if (time == null) {
            throw new RowException(prefix + ": clock-in time \"" + rawTime + "\" is not a time (e.g. 6:25 AM or 06:25)");
        }
        if (date == null) {
            String rawDate = get(fields, dateCol);
            if (!rawDate.isEmpty()) {
                date = parseDate(rawDate.split("\\s+")[0], prefix);
            }
        }
        return new Row(rowNumber, id, position, date, time);
    }

    private static LocalDate parseDate(String text, String prefix) throws RowException {
        try {
            return text.contains("/") ? LocalDate.parse(text, US_DATE) : LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new RowException(prefix + ": date \"" + text + "\" is not a date (MM/DD/YYYY or YYYY-MM-DD)");
        }
    }

    /** "6:25", "06:25:13", "6:25 AM", "6:25pm", "6:25 p.m."; null if not a time. */
    static LocalTime parseTime(String text) {
        String t = text == null ? "" : text.trim();
        Matcher m = TIME.matcher(t);
        if (m.matches()) {
            int h = Integer.parseInt(m.group(1));
            int min = Integer.parseInt(m.group(2));
            int sec = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
            if (h < 1 || h > 12 || min > 59 || sec > 59) {
                return null;
            }
            boolean pm = m.group(4).equalsIgnoreCase("P");
            h = h % 12 + (pm ? 12 : 0);
            return LocalTime.of(h, min, sec);
        }
        m = TIME_24.matcher(t);
        if (m.matches()) {
            int h = Integer.parseInt(m.group(1));
            int min = Integer.parseInt(m.group(2));
            int sec = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
            return h > 23 || min > 59 || sec > 59 ? null : LocalTime.of(h, min, sec);
        }
        return null;
    }

    private static Integer find(Map<String, Integer> index, List<String> names) {
        for (String n : names) {
            Integer i = index.get(normalize(n));
            if (i != null) {
                return i;
            }
        }
        return null;
    }

    private static String get(List<String> fields, Integer col) {
        return col == null || col >= fields.size() || fields.get(col) == null ? "" : fields.get(col).trim();
    }

    /** Ignores case, extra spaces and the invisible marker Excel puts at the start of a file. */
    private static String normalize(String header) {
        return (header == null ? "" : header.replace("﻿", "")).trim().replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }
}
