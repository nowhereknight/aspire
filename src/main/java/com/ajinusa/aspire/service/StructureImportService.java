package com.ajinusa.aspire.service;

import java.io.IOException;
import java.io.Reader;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.ImportDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.ImportResult;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.model.StationRow;
import com.ajinusa.aspire.util.CsvReader;
import com.ajinusa.aspire.util.LineLabels;
import com.ajinusa.aspire.util.Texts;

/**
 * Structure CSV import (ADMIN): loads lines, sublines, sections and stations.
 *
 * One row = one line, optionally with one section, optionally with one
 * station. Columns (header row required, any order, upper/lower case ignored):
 *   Line code, Line name, Parent line code, Section code, Section name,
 *   Station code, Station name, Model, Part type
 * Only "Line code" and "Line name" must be present as columns.
 *
 * Model and Part type (optional columns) describe the LINE, so every row of a
 * line must agree; a blank cell on some rows of a line is fine (the line takes
 * the value from its other rows). Model lists several models separated by "/".
 * Both are set on main lines only: sublines always use their main line's (a
 * model or part type on a subline row is ignored and noted, and any the subline
 * had is cleared). If a column is missing from the file, that value is
 * left as it is in the plant; if present, the file's value replaces it.
 *
 * Rules:
 *  - Upsert by codes: a new code is added; an existing one gets its name
 *    (and, for lines, its parent line) updated from the file.
 *  - Line codes are unique plant-wide; section codes within their line;
 *    station codes within their section.
 *  - Line NAMES are unique plant-wide too (ignoring case): the screens show only
 *    the name, so two lines with the same name could not be told apart.
 *  - Rows missing from the file are NOT deactivated; ADMIN does that on screen.
 *    Rows ADMIN deactivated stay deactivated even if the file lists them.
 *  - Bad rows are skipped and reported; good rows are saved.
 *  - All writes happen in one transaction: a database error saves nothing.
 *  - Every run is logged in adp_import (kind STRUCTURE) and audit_log.
 */
public class StructureImportService {

    // Column names live ONLY here (see CLAUDE.md "ADP imports").
    static final String COL_LINE_CODE = "Line code";
    static final String COL_LINE_NAME = "Line name";
    static final String COL_PARENT = "Parent line code";
    static final String COL_SECTION_CODE = "Section code";
    static final String COL_SECTION_NAME = "Section name";
    static final String COL_STATION_CODE = "Station code";
    static final String COL_STATION_NAME = "Station name";
    static final String COL_MODEL = "Model";
    static final String COL_PART_TYPE = "Part type";
    private static final List<String> ALL_COLUMNS = Arrays.asList(COL_LINE_CODE, COL_LINE_NAME, COL_PARENT,
            COL_SECTION_CODE, COL_SECTION_NAME, COL_STATION_CODE, COL_STATION_NAME, COL_MODEL, COL_PART_TYPE);

    public static final String KIND = "STRUCTURE";
    private static final int MAX_CODE = 30;
    private static final int MAX_NAME = 100;
    /** Most problem lines kept in the result (the rest are counted). */
    private static final int MAX_PROBLEMS = 200;

    private static final Logger LOG = Logger.getLogger(StructureImportService.class.getName());

    private final DataSource dataSource;
    private final AuditDao auditDao;
    private final ImportDao importDao = new ImportDao();
    private final StructureDao dao = new StructureDao();

    public StructureImportService(DataSource dataSource) {
        this(dataSource, new AuditDao());
    }

    public StructureImportService(DataSource dataSource, AuditDao auditDao) {
        this.dataSource = dataSource;
        this.auditDao = auditDao;
    }

    /** One usable row of the file. */
    static final class Row {
        int rowNo;
        String lineCode;
        String lineName;
        String parentCode;
        String sectionCode;
        String sectionName;
        String stationCode;
        String stationName;
        /** Null if the file has no Model column; empty list if this cell is blank. */
        List<String> models;
        /** Null if blank or the file has no Part type column (see partTypeColumn). */
        String partType;
        boolean partTypeColumn;
    }

    /** Problems found, by row; a row with any problem is skipped. */
    private static final class Problems {
        final List<String> messages = new ArrayList<String>();
        final Set<Integer> skippedRows = new TreeSet<Integer>();
        int notShown;

        void row(int rowNo, String text) {
            skippedRows.add(rowNo);
            general("Row " + rowNo + ": " + text);
        }

        void general(String text) {
            if (messages.size() < MAX_PROBLEMS) {
                messages.add(text);
            } else {
                notShown++;
            }
        }

        List<String> all() {
            List<String> out = new ArrayList<String>(messages);
            if (notShown > 0) {
                out.add("... and " + notShown + " more problems");
            }
            return out;
        }
    }

    /**
     * Imports a structure CSV.
     *
     * @param csv      the file's text (already decoded, see TextDecoding)
     * @param fileName shown in the import history
     * @param actorId  who uploaded it (null for a drop-folder import)
     * @param source   UPLOAD or FOLDER
     */
    public ImportResult importCsv(Reader csv, String fileName, final Long actorId, String source)
            throws SQLException, IOException {
        List<List<String>> lines = readAll(csv);

        final long importId;
        try (Connection conn = dataSource.getConnection()) {
            importId = importDao.start(conn, KIND, source, fileName, actorId, auditDao.now());
        }

        final Problems problems = new Problems();
        final List<Row> rows = new ArrayList<Row>();
        final int rowsRead = parse(lines, rows, problems);

        if (rowsRead < 0) { // header problem: nothing can be read
            return finishFailed(importId, 0, problems);
        }
        if (rowsRead == 0) {
            problems.general("The file has no data rows");
            return finishFailed(importId, 0, problems);
        }

        try {
            return Tx.run(dataSource, new Tx.Work<ImportResult>() {
                @Override
                public ImportResult run(Connection conn) throws SQLException {
                    int[] added = write(conn, rows, problems);
                    int skipped = problems.skippedRows.size();
                    int ok = rowsRead - skipped;
                    String status = ok == 0 ? "FAILED" : (skipped > 0 ? "PARTIAL" : "OK");
                    String summary = "Structure import " + status + ": " + rowsRead + " rows read, " + ok
                            + " OK, " + skipped + " skipped; added " + added[0] + " lines, " + added[1]
                            + " sections, " + added[2] + " stations";
                    importDao.finish(conn, importId, status, rowsRead, ok, skipped,
                            joinProblems(summary, problems), auditDao.now());
                    auditDao.log(conn, actorId, null, "STRUCTURE_IMPORT", "ADP_IMPORT", importId, summary);
                    return new ImportResult(importId, status, rowsRead, ok, skipped, problems.all(),
                            added[0], added[1], added[2]);
                }
            });
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.SEVERE, "Structure import " + importId + " failed; nothing was saved", e);
            problems.general("Database error; nothing was saved (details in the Tomcat log)");
            return finishFailed(importId, rowsRead, problems);
        }
    }

    // ------------------------------------------------------------ reading the file

    private static List<List<String>> readAll(Reader csv) throws IOException {
        List<List<String>> out = new ArrayList<List<String>>();
        try (CsvReader reader = new CsvReader(csv)) {
            List<String> fields;
            while ((fields = reader.next()) != null) {
                out.add(fields);
            }
        }
        return out;
    }

    /**
     * Checks the header and every row; fills rows with the usable ones.
     * Returns the number of data rows read, or -1 if the header is unusable.
     */
    static int parse(List<List<String>> lines, List<Row> rows, Problems problems) {
        int headerIndex = 0;
        while (headerIndex < lines.size() && isBlank(lines.get(headerIndex))) {
            headerIndex++;
        }
        if (headerIndex >= lines.size()) {
            problems.general("The file is empty");
            return -1;
        }

        Map<String, Integer> columns = new HashMap<String, Integer>();
        List<String> header = lines.get(headerIndex);
        for (int i = 0; i < header.size(); i++) {
            String name = normalize(header.get(i));
            if (!columns.containsKey(name)) {
                columns.put(name, i);
            }
        }
        List<String> missing = new ArrayList<String>();
        for (String required : Arrays.asList(COL_LINE_CODE, COL_LINE_NAME)) {
            if (!columns.containsKey(normalize(required))) {
                missing.add(required);
            }
        }
        if (!missing.isEmpty()) {
            problems.general("Missing column(s): " + String.join(", ", missing)
                    + ". Expected columns: " + String.join(", ", ALL_COLUMNS));
            return -1;
        }

        // First time each code was seen in the file, to catch rows that disagree.
        Map<String, Row> lineSeen = new HashMap<String, Row>();
        Map<String, Row> sectionSeen = new HashMap<String, Row>();
        Map<String, Row> stationSeen = new HashMap<String, Row>();
        // First row of each line with a non-blank Model / Part type.
        Map<String, Row> modelSeen = new HashMap<String, Row>();
        Map<String, Row> partSeen = new HashMap<String, Row>();
        // Line name (ignoring case) -> first row using it: the screens show only the name.
        Map<String, Row> nameSeen = new HashMap<String, Row>();

        int read = 0;
        for (int i = headerIndex + 1; i < lines.size(); i++) {
            List<String> f = lines.get(i);
            if (isBlank(f)) {
                continue;
            }
            read++;
            Row r = new Row();
            r.rowNo = i + 1;
            r.lineCode = cell(f, columns, COL_LINE_CODE);
            r.lineName = cell(f, columns, COL_LINE_NAME);
            r.parentCode = cell(f, columns, COL_PARENT);
            r.sectionCode = cell(f, columns, COL_SECTION_CODE);
            r.sectionName = cell(f, columns, COL_SECTION_NAME);
            r.stationCode = cell(f, columns, COL_STATION_CODE);
            r.stationName = cell(f, columns, COL_STATION_NAME);
            if (columns.containsKey(normalize(COL_MODEL))) {
                r.models = LineLabels.parseModels(cell(f, columns, COL_MODEL));
            }
            r.partTypeColumn = columns.containsKey(normalize(COL_PART_TYPE));
            r.partType = LineLabels.clean(cell(f, columns, COL_PART_TYPE));

            String problem = check(r);
            if (problem == null) {
                Row sameName = nameSeen.get(r.lineName.toLowerCase(Locale.ROOT));
                if (sameName != null && !sameName.lineCode.equals(r.lineCode)) {
                    problem = "line name \"" + r.lineName + "\" is already used by line " + sameName.lineCode
                            + " (row " + sameName.rowNo + "); every line needs its own name";
                } else if (sameName == null) {
                    nameSeen.put(r.lineName.toLowerCase(Locale.ROOT), r);
                }
            }
            if (problem == null) {
                problem = labelConflict(r, modelSeen, partSeen);
            }
            if (problem == null) {
                problem = conflict(r, lineSeen, sectionSeen, stationSeen);
            }
            if (problem != null) {
                problems.row(r.rowNo, problem);
            } else {
                rows.add(r);
            }
        }
        return read;
    }

    /** Problems within one row, or null. */
    private static String check(Row r) {
        if (r.lineCode == null) {
            return "line code is missing";
        }
        if (r.lineName == null) {
            return "line name is missing";
        }
        if ((r.sectionCode == null) != (r.sectionName == null)) {
            return "section code and section name must both be filled in, or both left empty";
        }
        if ((r.stationCode == null) != (r.stationName == null)) {
            return "station code and station name must both be filled in, or both left empty";
        }
        if (r.stationCode != null && r.sectionCode == null) {
            return "a station needs a section";
        }
        for (String code : new String[] {r.lineCode, r.parentCode, r.sectionCode, r.stationCode}) {
            if (code != null && code.length() > MAX_CODE) {
                return "code \"" + code + "\" is longer than " + MAX_CODE + " characters";
            }
        }
        for (String name : new String[] {r.lineName, r.sectionName, r.stationName}) {
            if (name != null && name.length() > MAX_NAME) {
                return "name \"" + Texts.fitChars(name, 40) + "...\" is longer than " + MAX_NAME + " characters";
            }
        }
        if (r.lineCode.equals(r.parentCode)) {
            return "line " + r.lineCode + " cannot be its own parent line";
        }
        if (r.models != null && LineLabels.modelsProblem(r.models) != null) {
            return LineLabels.modelsProblem(r.models);
        }
        if (r.partType != null && r.partType.length() > LineLabels.MAX_LENGTH) {
            return "part type \"" + r.partType + "\" is longer than " + LineLabels.MAX_LENGTH + " characters";
        }
        return null;
    }

    /**
     * A row whose Model or Part type disagrees with an earlier row of the same
     * line, or null. Blank cells never disagree. Models compare as a set,
     * ignoring order and upper/lower case.
     */
    private static String labelConflict(Row r, Map<String, Row> modelSeen, Map<String, Row> partSeen) {
        Row firstModel = modelSeen.get(r.lineCode);
        if (r.models != null && !r.models.isEmpty() && firstModel != null
                && !modelKey(firstModel.models).equals(modelKey(r.models))) {
            return "line " + r.lineCode + " has a different Model than row " + firstModel.rowNo;
        }
        Row firstPart = partSeen.get(r.lineCode);
        if (r.partType != null && firstPart != null && !firstPart.partType.equalsIgnoreCase(r.partType)) {
            return "line " + r.lineCode + " has a different Part type than row " + firstPart.rowNo;
        }
        if (r.models != null && !r.models.isEmpty() && firstModel == null) {
            modelSeen.put(r.lineCode, r);
        }
        if (r.partType != null && firstPart == null) {
            partSeen.put(r.lineCode, r);
        }
        return null;
    }

    private static Set<String> modelKey(List<String> models) {
        Set<String> out = new TreeSet<String>();
        for (String m : models) {
            out.add(m.toLowerCase(Locale.ROOT));
        }
        return out;
    }

    /** A row that disagrees with an earlier row about the same code, or null. */
    private static String conflict(Row r, Map<String, Row> lineSeen, Map<String, Row> sectionSeen,
                                   Map<String, Row> stationSeen) {
        Row firstLine = lineSeen.get(r.lineCode);
        if (firstLine != null && (!firstLine.lineName.equals(r.lineName) || !same(firstLine.parentCode, r.parentCode))) {
            return "line " + r.lineCode + " has a different name or parent line than row " + firstLine.rowNo;
        }
        String sectionKey = r.lineCode + "\u0000" + r.sectionCode;
        Row firstSection = r.sectionCode == null ? null : sectionSeen.get(sectionKey);
        if (firstSection != null && !firstSection.sectionName.equals(r.sectionName)) {
            return "section " + r.sectionCode + " has a different name than row " + firstSection.rowNo;
        }
        String stationKey = sectionKey + "\u0000" + r.stationCode;
        Row firstStation = r.stationCode == null ? null : stationSeen.get(stationKey);
        if (firstStation != null && !firstStation.stationName.equals(r.stationName)) {
            return "station " + r.stationCode + " has a different name than row " + firstStation.rowNo;
        }
        if (firstLine == null) {
            lineSeen.put(r.lineCode, r);
        }
        if (r.sectionCode != null && firstSection == null) {
            sectionSeen.put(sectionKey, r);
        }
        if (r.stationCode != null && firstStation == null) {
            stationSeen.put(stationKey, r);
        }
        return null;
    }

    // ------------------------------------------------------------ writing

    /** Saves the usable rows. Returns {lines added, sections added, stations added}. */
    private int[] write(Connection conn, List<Row> rows, Problems problems) throws SQLException {
        // Each line in the file, with the first row that describes it.
        Map<String, Row> fileLines = new LinkedHashMap<String, Row>();
        for (Row r : rows) {
            if (!fileLines.containsKey(r.lineCode)) {
                fileLines.put(r.lineCode, r);
            }
        }

        Map<String, String> reasons = badLines(conn, fileLines);
        List<Row> good = new ArrayList<Row>();
        for (Row r : rows) {
            String reason = reasons.get(r.lineCode);
            if (reason != null) {
                problems.row(r.rowNo, reason);
            } else {
                good.add(r);
            }
        }

        int linesAdded = 0;
        int sectionsAdded = 0;
        int stationsAdded = 0;

        // 1. Lines: add or rename.
        Map<String, Long> lineIds = new HashMap<String, Long>();
        for (Row r : fileLines.values()) {
            if (reasons.containsKey(r.lineCode)) {
                continue;
            }
            LineRow existing = dao.findLineByCode(conn, r.lineCode);
            if (existing == null) {
                lineIds.put(r.lineCode, dao.insertLine(conn, r.lineCode, r.lineName));
                linesAdded++;
            } else {
                lineIds.put(r.lineCode, existing.getLineId());
                if (!existing.getName().equals(r.lineName)) {
                    dao.updateLineName(conn, existing.getLineId(), r.lineName);
                }
            }
        }

        // 2. Parents (after all lines exist, so a subline may come before its parent in the file).
        for (Row r : fileLines.values()) {
            Long id = lineIds.get(r.lineCode);
            if (id == null) {
                continue;
            }
            Long parentId = null;
            if (r.parentCode != null) {
                parentId = lineIds.get(r.parentCode);
                if (parentId == null) {
                    parentId = dao.findLineByCode(conn, r.parentCode).getLineId(); // checked in badLines
                }
            }
            LineRow current = dao.findLine(conn, id);
            if (!same(current.getParentLineId(), parentId)) {
                dao.updateLineParent(conn, id, parentId);
            }
        }

        // 3. Model and Part type (only for the columns the file has).
        Map<String, List<String>> lineModels = new LinkedHashMap<String, List<String>>();
        Map<String, String> lineParts = new LinkedHashMap<String, String>();
        Set<String> partNoted = new LinkedHashSet<String>();
        for (Row r : good) {
            if (r.models != null && (!lineModels.containsKey(r.lineCode) || lineModels.get(r.lineCode).isEmpty())) {
                lineModels.put(r.lineCode, r.models);
            }
            if (r.partTypeColumn && lineParts.get(r.lineCode) == null) {
                lineParts.put(r.lineCode, r.partType);
            }
        }
        for (Map.Entry<String, List<String>> e : lineModels.entrySet()) {
            List<String> models = e.getValue();
            if (!models.isEmpty() && fileLines.get(e.getKey()).parentCode != null) {
                problems.general("Line " + e.getKey() + " is a subline: its Model \"" + String.join(" / ", models)
                        + "\" was ignored (sublines use their main line's models)");
                models = new ArrayList<String>();
            }
            long id = lineIds.get(e.getKey());
            Set<String> wanted = new TreeSet<String>(models);
            if (!wanted.equals(new TreeSet<String>(dao.modelsOf(conn, id)))) {
                dao.replaceModels(conn, id, models);
            }
        }
        for (Map.Entry<String, String> e : lineParts.entrySet()) {
            String part = e.getValue();
            if (part != null && fileLines.get(e.getKey()).parentCode != null) {
                if (partNoted.add(e.getKey())) {
                    problems.general("Line " + e.getKey() + " is a subline: its Part type \"" + part
                            + "\" was ignored (sublines use their main line's part type)");
                }
                part = null;
            }
            long id = lineIds.get(e.getKey());
            LineRow current = dao.findLine(conn, id);
            if (!same(current.getPartType(), part)) {
                dao.updatePartType(conn, id, part);
            }
        }

        // 4. Sections and 5. stations: add or rename.
        Map<String, Long> sectionIds = new HashMap<String, Long>();
        Set<String> stationsDone = new LinkedHashSet<String>();
        for (Row r : good) {
            if (r.sectionCode == null) {
                continue;
            }
            long lineId = lineIds.get(r.lineCode);
            String sectionKey = r.lineCode + "\u0000" + r.sectionCode;
            Long sectionId = sectionIds.get(sectionKey);
            if (sectionId == null) {
                SectionRow existing = dao.findSectionByCode(conn, lineId, r.sectionCode);
                if (existing == null) {
                    sectionId = dao.insertSection(conn, lineId, r.sectionCode, r.sectionName);
                    sectionsAdded++;
                } else {
                    sectionId = existing.getSectionId();
                    if (!existing.getName().equals(r.sectionName)) {
                        dao.updateSectionName(conn, sectionId, r.sectionName);
                    }
                }
                sectionIds.put(sectionKey, sectionId);
            }
            if (r.stationCode == null || !stationsDone.add(sectionKey + "\u0000" + r.stationCode)) {
                continue;
            }
            StationRow existing = dao.findStationByCode(conn, sectionId, r.stationCode);
            if (existing == null) {
                dao.insertStation(conn, sectionId, r.stationCode, r.stationName);
                stationsAdded++;
            } else if (!existing.getName().equals(r.stationName)) {
                dao.updateStationName(conn, existing.getStationId(), r.stationName);
            }
        }
        return new int[] {linesAdded, sectionsAdded, stationsAdded};
    }

    /**
     * Lines in the file that cannot be saved, with the reason: their parent
     * line does not exist (in the file or the database), or the parent would
     * make a loop (A under B under A). A line under a bad new line is bad too.
     */
    private Map<String, String> badLines(Connection conn, Map<String, Row> fileLines) throws SQLException {
        // Parent of every line as it would be after the import: database first, then the file on top.
        Map<String, String> parentOf = new HashMap<String, String>();
        Set<String> inDatabase = new LinkedHashSet<String>();
        Map<Long, String> codeById = new HashMap<Long, String>();
        List<LineRow> all = dao.allLines(conn);
        for (LineRow l : all) {
            codeById.put(l.getLineId(), l.getLineCode());
            inDatabase.add(l.getLineCode());
        }
        for (LineRow l : all) {
            parentOf.put(l.getLineCode(), l.getParentLineId() == null ? null : codeById.get(l.getParentLineId()));
        }
        for (Row r : fileLines.values()) {
            parentOf.put(r.lineCode, r.parentCode);
        }

        Map<String, String> bad = new LinkedHashMap<String, String>();
        // A name already used by another line in the plant (and not given a new name by this file).
        Map<String, String> fileNameOf = new HashMap<String, String>();
        for (Row r : fileLines.values()) {
            fileNameOf.put(r.lineCode, r.lineName.toLowerCase(Locale.ROOT));
        }
        for (Row r : fileLines.values()) {
            for (LineRow l : all) {
                if (l.getLineCode().equals(r.lineCode)) {
                    continue;
                }
                String otherName = fileNameOf.containsKey(l.getLineCode())
                        ? fileNameOf.get(l.getLineCode()) : l.getName().toLowerCase(Locale.ROOT);
                if (otherName.equals(r.lineName.toLowerCase(Locale.ROOT))) {
                    bad.put(r.lineCode, "line name \"" + r.lineName + "\" is already used by line "
                            + l.getLineCode() + "; every line needs its own name");
                    break;
                }
            }
        }
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Row r : fileLines.values()) {
                if (r.parentCode == null || bad.containsKey(r.lineCode)) {
                    continue;
                }
                String reason = null;
                boolean parentKnown = inDatabase.contains(r.parentCode)
                        || (fileLines.containsKey(r.parentCode) && !bad.containsKey(r.parentCode));
                if (!parentKnown) {
                    reason = "parent line " + r.parentCode + " not found (add it to the file or the plant first)";
                } else if (makesLoop(r.lineCode, parentOf)) {
                    reason = "parent line " + r.parentCode + " would put line " + r.lineCode + " under itself";
                }
                if (reason != null) {
                    bad.put(r.lineCode, reason);
                    changed = true;
                }
            }
        }
        return bad;
    }

    private static boolean makesLoop(String lineCode, Map<String, String> parentOf) {
        String current = parentOf.get(lineCode);
        for (int steps = 0; current != null && steps <= parentOf.size(); steps++) {
            if (current.equals(lineCode)) {
                return true;
            }
            current = parentOf.get(current);
        }
        return false;
    }

    // ------------------------------------------------------------ finishing

    private ImportResult finishFailed(long importId, int rowsRead, Problems problems) throws SQLException {
        String summary = "Structure import FAILED: " + rowsRead + " rows read, nothing saved";
        try (Connection conn = dataSource.getConnection()) {
            importDao.finish(conn, importId, "FAILED", rowsRead, 0, rowsRead, joinProblems(summary, problems),
                    auditDao.now());
        }
        return new ImportResult(importId, "FAILED", rowsRead, 0, rowsRead, problems.all(), 0, 0, 0);
    }

    private static String joinProblems(String summary, Problems problems) {
        StringBuilder sb = new StringBuilder(summary);
        for (String p : problems.all()) {
            sb.append('\n').append(p);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ small helpers

    private static String cell(List<String> fields, Map<String, Integer> columns, String column) {
        Integer i = columns.get(normalize(column));
        return i == null || i >= fields.size() ? null : Texts.clean(fields.get(i));
    }

    /** Header name compared without case, extra spaces, or a leading byte-order mark. */
    private static String normalize(String header) {
        String h = header == null ? "" : header.replace("﻿", "");
        return h.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static boolean isBlank(List<String> fields) {
        for (String f : fields) {
            if (f != null && !f.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static boolean same(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }
}
