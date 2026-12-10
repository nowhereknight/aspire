package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.ReportDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Read-only reports (Phase 6, CLAUDE.md "Reports"); anyone signed in may look.
 *
 * <ul>
 * <li><b>Line training matrix</b>: for a main line and its sublines, people (rows) x
 *     active sections (columns), the ILUO level per cell (expired, expiring soon and an
 *     assessment waiting for approval are marked); filter by shift; bottom row = qualified
 *     people per section (ACTIVE U/O, not expired) against the section's minimum.
 *     Rows = ACTIVE employees with a current (ACTIVE or PENDING) certification there.</li>
 * <li><b>Expiring</b>: ACTIVE certifications expiring within EXPIRY_WARNING_DAYS, or
 *     already expired and not yet recertified, by line, soonest first.</li>
 * <li><b>Days worked</b> per section for a worker's record (confirmed rosters, present,
 *     the last 12 months).</li>
 * </ul>
 */
public class ReportService {

    /** Months of roster history counted on the worker record. */
    public static final int DAYS_WORKED_MONTHS = 12;

    private final DataSource dataSource;
    private final Clock clock;
    private final ReportDao dao = new ReportDao();
    private final StructureDao structureDao = new StructureDao();
    private final ShiftDao shiftDao = new ShiftDao();

    public ReportService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public ReportService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
    }

    // ================================================================ training matrix

    /** One cell: a person's certification on a section. */
    public static final class Cell {
        private String levelCode;          // ACTIVE certification's level (null = none)
        private boolean qualifiedLevel;
        private boolean expired;
        private boolean expiringSoon;
        private String pendingLevel;       // assessment waiting for approval (null = none)
        private LocalDate expiresOn;
        private List<com.ajinusa.aspire.util.LocalText> missingTrainings = java.util.Collections.emptyList();

        public String getLevelCode() { return levelCode; }
        public boolean isExpired() { return expired; }
        public boolean isExpiringSoon() { return expiringSoon; }
        public String getPendingLevel() { return pendingLevel; }
        public String getExpiresOnText() { return expiresOn == null ? "" : expiresOn.toString(); }
        /** Trainings the section's stations need that the person lacks today (owner, 2026-12-10). */
        public List<com.ajinusa.aspire.util.LocalText> getMissingTrainings() { return missingTrainings; }
        /** U or O, not expired, but missing a required training: shown, not counted. */
        public boolean isUntrained() { return levelCode != null && qualifiedLevel && !expired && !missingTrainings.isEmpty(); }
        /** Counts as qualified now: ACTIVE, U or O, not expired, holding the section's trainings. */
        public boolean isQualified() { return levelCode != null && qualifiedLevel && !expired && missingTrainings.isEmpty(); }
    }

    /** One person (row). */
    public static final class Row {
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final String shiftCode;
        private final Map<Long, Cell> cells = new HashMap<Long, Cell>();

        Row(long employeeId, String associateId, String name, String shiftCode) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.shiftCode = shiftCode;
        }

        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        public String getShiftCode() { return shiftCode; }
        /** section_id -> cell (absent = nothing on that section). */
        public Map<Long, Cell> getCells() { return cells; }
        /** Sections of this line the person is qualified on now (versatility). */
        public int getQualifiedCount() {
            int n = 0;
            for (Cell c : cells.values()) {
                if (c.isQualified()) {
                    n++;
                }
            }
            return n;
        }
    }

    /** One section (column) with its qualified count. */
    public static final class Column {
        private final SectionRow section;
        private final String lineName;
        private int qualifiedCount;

        Column(SectionRow section, String lineName) {
            this.section = section;
            this.lineName = lineName;
        }

        public SectionRow getSection() { return section; }
        public String getLineName() { return lineName; }
        public int getQualifiedCount() { return qualifiedCount; }
        private List<com.ajinusa.aspire.util.LocalText> trainings = java.util.Collections.emptyList();
        /** Trainings the section's stations need (owner, 2026-12-10). */
        public List<com.ajinusa.aspire.util.LocalText> getTrainings() { return trainings; }
        /** Has a minimum to meet: critical, or needing trainings (works like a critical one). */
        public boolean isHasMinimum() { return section.isCritical() || !trainings.isEmpty(); }
        /** A critical (or training) section with fewer qualified people than its minimum. */
        public boolean isBelowMinimum() { return isHasMinimum() && qualifiedCount < section.getMinQualified(); }
    }

    /** A line's columns side by side (header row above the section names). */
    public static final class LineGroup {
        private final String name;
        private int span;

        LineGroup(String name) {
            this.name = name;
        }

        public String getName() { return name; }
        public int getSpan() { return span; }
    }

    /** The whole matrix. */
    public static final class Matrix {
        private final LineRow mainLine;
        private final String shift;
        private final List<Column> columns = new ArrayList<Column>();
        private final List<LineGroup> lineGroups = new ArrayList<LineGroup>();
        private final List<Row> rows = new ArrayList<Row>();

        Matrix(LineRow mainLine, String shift) {
            this.mainLine = mainLine;
            this.shift = shift;
        }

        public LineRow getMainLine() { return mainLine; }
        /** The shift chosen; null = everyone. */
        public String getShift() { return shift; }
        public List<Column> getColumns() { return columns; }
        public List<LineGroup> getLineGroups() { return lineGroups; }
        /** People, by name. */
        public List<Row> getRows() { return rows; }

        // Ratio health bar (owner, 2026-12-07): qualified people / sections, as in the ILUO analysis.
        /** People qualified (U/O, not expired) on at least one section shown. */
        public int getQualifiedPeople() {
            int n = 0;
            for (Row r : rows) {
                n += r.getQualifiedCount() > 0 ? 1 : 0;
            }
            return n;
        }
        private double ratioValue() { return columns.isEmpty() ? 0 : (double) getQualifiedPeople() / columns.size(); }
        public String getRatio() { return String.format(java.util.Locale.ROOT, "%.2f", ratioValue()); }
        /** good = 3 or more (green), warn = 2 to under 3 (yellow), bad = under 2 (red). */
        public String getRatioState() {
            double r = ratioValue();
            return r >= RATIO_GOOD ? "good" : r >= RATIO_WARN ? "warn" : "bad";
        }
        /** Bar fill, percent of a 0-4 scale (full at 4). */
        public String getRatioPercent() {
            return String.format(java.util.Locale.ROOT, "%.2f", Math.min(100.0, 100.0 * ratioValue() / RATIO_SCALE));
        }
    }

    /** Ratio bands (owner, 2026-12-07): 3 and up green, 2 yellow, under 2 red; the bar runs 0 to 4. */
    public static final int RATIO_GOOD = 3;
    public static final int RATIO_WARN = 2;
    public static final int RATIO_SCALE = 4;

    /**
     * The training matrix of a line (its main line is used for a subline) for one shift
     * (null or blank = everyone). People with no shift on record show under every shift.
     */
    public Matrix matrix(long lineId, String shift) throws SQLException {
        String shiftCode = shift == null || shift.trim().isEmpty() ? null : shift.trim();
        try (Connection conn = dataSource.getConnection()) {
            if (shiftCode != null && !shiftDao.isActive(conn, shiftCode)) {
                throw new UserException("error.invalidInput");
            }
            List<LineRow> family = family(conn, lineId);
            Matrix m = new Matrix(family.get(0), shiftCode);
            Map<Long, Column> columnOf = new HashMap<Long, Column>();
            for (LineRow l : family) {
                LineGroup group = new LineGroup(l.getName());
                for (SectionRow s : structureDao.sectionsOfLine(conn, l.getLineId())) {
                    if (s.isActive()) {
                        Column c = new Column(s, l.getName());
                        m.columns.add(c);
                        columnOf.put(s.getSectionId(), c);
                        group.span++;
                    }
                }
                if (group.span > 0) {
                    m.lineGroups.add(group);
                }
            }
            LocalDate today = LocalDate.now(clock);
            LocalDate soon = today.plusDays(Settings.getInt(conn, Settings.EXPIRY_WARNING_DAYS));
            Map<Long, Row> rows = new LinkedHashMap<Long, Row>();
            for (ReportDao.MatrixCert mc : dao.matrixCerts(conn, m.mainLine.getLineId(), shiftCode)) {
                if (!columnOf.containsKey(mc.sectionId)) {
                    continue;
                }
                Row row = rows.get(mc.employeeId);
                if (row == null) {
                    row = new Row(mc.employeeId, mc.associateId, mc.name, mc.shiftCode);
                    rows.put(mc.employeeId, row);
                }
                Cell cell = row.cells.get(mc.sectionId);
                if (cell == null) {
                    cell = new Cell();
                    row.cells.put(mc.sectionId, cell);
                }
                if ("PENDING".equals(mc.status)) {
                    cell.pendingLevel = mc.levelCode;
                } else {
                    cell.levelCode = mc.levelCode;
                    cell.qualifiedLevel = mc.qualifiedLevel;
                    cell.expiresOn = mc.expiresOn;
                    cell.expired = mc.expiresOn != null && mc.expiresOn.isBefore(today);
                    cell.expiringSoon = !cell.expired && mc.expiresOn != null && !mc.expiresOn.isAfter(soon);
                }
            }
            // Trainings the stations need (owner, 2026-12-10): a U/O without them is shown but not counted.
            com.ajinusa.aspire.dao.TrainingDao.Needs needs =
                    new com.ajinusa.aspire.dao.TrainingDao().needs(conn, columnOf.keySet(), today);
            for (Column c : m.columns) {
                c.trainings = needs.needed(c.section.getSectionId());
            }
            for (Row row : rows.values()) {
                for (Map.Entry<Long, Cell> e : row.cells.entrySet()) {
                    e.getValue().missingTrainings = needs.missing(e.getKey(), row.employeeId);
                    if (e.getValue().isQualified()) {
                        columnOf.get(e.getKey()).qualifiedCount++;
                    }
                }
            }
            m.rows.addAll(rows.values());
            return m;
        }
    }

    /** The main line of lineId first, then its active sublines (tree order). */
    private List<LineRow> family(Connection conn, long lineId) throws SQLException {
        List<LineRow> tree = StructureService.tree(structureDao.allLines(conn), null, null, "name", true);
        Map<Long, LineRow> byId = new HashMap<Long, LineRow>();
        for (LineRow l : tree) {
            byId.put(l.getLineId(), l);
        }
        LineRow main = byId.get(lineId);
        if (main == null) {
            throw new UserException("error.notFound.text");
        }
        while (main.getParentLineId() != null && byId.containsKey(main.getParentLineId())) {
            main = byId.get(main.getParentLineId());
        }
        List<LineRow> family = new ArrayList<LineRow>();
        boolean in = false;
        for (LineRow l : tree) {
            if (l.getDepth() == 0) {
                in = l.getLineId() == main.getLineId();
            }
            if (in && (l.isActive() || l == main)) {
                family.add(l);
            }
        }
        return family;
    }

    // ================================================================ expiring

    /** Expiring certifications of one main line. */
    public static final class ExpiringGroup {
        private final String lineName;
        private final List<ExpiringItem> items = new ArrayList<ExpiringItem>();

        ExpiringGroup(String lineName) {
            this.lineName = lineName;
        }

        public String getLineName() { return lineName; }
        public List<ExpiringItem> getItems() { return items; }
    }

    /** One certification that expires soon or has expired. */
    public static final class ExpiringItem {
        private final ReportDao.Expiring e;
        private final long daysLeft;

        ExpiringItem(ReportDao.Expiring e, LocalDate today) {
            this.e = e;
            this.daysLeft = java.time.temporal.ChronoUnit.DAYS.between(today, e.expiresOn);
        }

        public long getCertId() { return e.certificationId; }
        public long getEmployeeId() { return e.employeeId; }
        public String getAssociateId() { return e.associateId; }
        public String getName() { return e.name; }
        public String getShiftCode() { return e.shiftCode; }
        /** The section's own line (a subline's name when it is on one). */
        public String getLineName() { return e.lineName; }
        public boolean isSubline() { return !e.lineName.equals(e.mainLineName); }
        public String getSectionName() { return e.sectionName; }
        public String getLevelCode() { return e.levelCode; }
        public String getExpiresOnText() { return e.expiresOn.toString(); }
        /** Days until it expires (negative = expired that many days ago). */
        public long getDaysLeft() { return daysLeft; }
        public long getDaysAgo() { return -daysLeft; }
        public boolean isExpired() { return daysLeft < 0; }
        /** A new assessment for the same section is waiting for approval. */
        public boolean isRecertWaiting() { return e.recertWaiting; }
    }

    /** The expiring report (by main line, lines by name; soonest first in each). */
    public static final class ExpiringReport {
        private final int warningDays;
        private final List<ExpiringGroup> groups = new ArrayList<ExpiringGroup>();
        private int expiredCount;
        private int soonCount;

        ExpiringReport(int warningDays) {
            this.warningDays = warningDays;
        }

        public int getWarningDays() { return warningDays; }
        public List<ExpiringGroup> getGroups() { return groups; }
        public int getExpiredCount() { return expiredCount; }
        public int getSoonCount() { return soonCount; }
    }

    /** Certifications expiring within EXPIRY_WARNING_DAYS or expired; lineId null = every line. */
    public ExpiringReport expiring(Long lineId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            Long mainLineId = lineId == null ? null : family(conn, lineId).get(0).getLineId();
            LocalDate today = LocalDate.now(clock);
            int warning = Settings.getInt(conn, Settings.EXPIRY_WARNING_DAYS);
            ExpiringReport out = new ExpiringReport(warning);
            Map<String, ExpiringGroup> groups = new java.util.TreeMap<String, ExpiringGroup>(String.CASE_INSENSITIVE_ORDER);
            for (ReportDao.Expiring e : dao.expiring(conn, today.plusDays(warning), mainLineId)) {
                ExpiringGroup g = groups.get(e.mainLineName);
                if (g == null) {
                    g = new ExpiringGroup(e.mainLineName);
                    groups.put(e.mainLineName, g);
                }
                ExpiringItem item = new ExpiringItem(e, today);
                g.items.add(item);
                if (item.isExpired()) {
                    out.expiredCount++;
                } else {
                    out.soonCount++;
                }
            }
            out.groups.addAll(groups.values());
            return out;
        }
    }

    // ================================================================ days worked

    /**
     * Days a worker worked per section in the last DAYS_WORKED_MONTHS months, and days they
     * drove a forklift per line (owner, 2026-12-10); most days first.
     */
    public List<ReportDao.DaysWorked> daysWorked(long employeeId) throws SQLException {
        LocalDate today = LocalDate.now(clock);
        try (Connection conn = dataSource.getConnection()) {
            LocalDate from = today.minusMonths(DAYS_WORKED_MONTHS);
            List<ReportDao.DaysWorked> out = new ArrayList<ReportDao.DaysWorked>(dao.daysWorked(conn, employeeId, from, today));
            out.addAll(dao.daysDriven(conn, employeeId, from, today));
            out.sort((a, b) -> b.days != a.days ? Integer.compare(b.days, a.days)
                    : a.lineName.compareToIgnoreCase(b.lineName));
            return out;
        }
    }
}
