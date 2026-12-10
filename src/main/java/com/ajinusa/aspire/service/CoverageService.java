package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.CoverageDao;
import com.ajinusa.aspire.dao.PunchDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Coverage finder and single points of failure (Phase 5, CLAUDE.md "Coverage finder").
 * Read only; anyone signed in may look.
 *
 * Coverage finder (owner, 2026-12-02: by LINE, always today and the shift running now):
 * for each section of the line and its sublines, the workers who can cover it: qualified
 * (U/O, not expired) first, then L ("with supervision"). Each with: present or not
 * (marked present on a roster, or clocked in), where they are on the rosters, level,
 * expiry, last day worked on the section and days worked there (confirmed rosters, 12
 * months). Sorted: present and free (clocked in, on no roster) first, then present on a
 * non-critical section, present on a critical section, not present; then most recently
 * worked there; then most days there.
 *
 * Single points of failure: critical sections whose qualified headcount per shift (all
 * ACTIVE U/O certifications, whoever is present today) is below the section's minimum.
 */
public class CoverageService {

    private final DataSource dataSource;
    private final Clock clock;
    private final CoverageDao dao = new CoverageDao();
    private final StructureDao structureDao = new StructureDao();
    private final ShiftDao shiftDao = new ShiftDao();

    public CoverageService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public CoverageService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
    }

    /** Every active line (tree order) with its active sections, for the section picker. */
    /** Active MAIN lines, by name, for the line picker (owner, 2026-12-02: pick a line, not a section). */
    public List<LineRow> mainLines() throws SQLException {
        List<LineRow> out = new ArrayList<LineRow>();
        try (Connection conn = dataSource.getConnection()) {
            for (LineRow line : StructureService.tree(structureDao.allLines(conn), null, null, "name", true)) {
                if (line.getDepth() == 0 && line.isActive()) {
                    out.add(line);
                }
            }
        }
        return out;
    }

    /** The line a section belongs to (to open the finder from a section link), or null. */
    public Long lineOfSection(long sectionId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            SectionRow s = structureDao.findSection(conn, sectionId);
            return s == null ? null : s.getLineId();
        }
    }

    /** A main line (or any line: its main line is used) with the coverage of every active section of it and its sublines. */
    public static final class LineCoverage {
        private final LineRow mainLine;
        private final List<Coverage> sections = new ArrayList<Coverage>();

        LineCoverage(LineRow mainLine) {
            this.mainLine = mainLine;
        }

        public LineRow getMainLine() { return mainLine; }
        /** Main line's sections first, then each subline's (tree order). */
        public List<Coverage> getSections() { return sections; }
        /** Critical sections with fewer qualified people at work than their minimum. */
        public int getCriticalShort() {
            int n = 0;
            for (Coverage c : sections) {
                n += c.isUnderCovered() ? 1 : 0;
            }
            return n;
        }
        /** True when the family has sublines (the section list then shows line names). */
        public boolean isSeveralLines() {
            for (Coverage c : sections) {
                if (c.getLine().getLineId() != mainLine.getLineId()) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * Coverage of a whole line (owner, 2026-12-02): every active section of the main line
     * and of its sublines, for one date + shift (the screen always uses today and the
     * shift running now).
     */
    public LineCoverage forLine(long lineId, LocalDate date, String shift) throws SQLException {
        return forLine(lineId, date, shift, false);
    }

    /**
     * Same, and with presentOnly ("Currently present" filter, owner 2026-12-04) the lists of
     * people keep only those at work (marked present on a roster or clocked in). The counts
     * of qualified people at work are the same either way.
     */
    public LineCoverage forLine(long lineId, LocalDate date, String shift, boolean presentOnly) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            if (!shiftDao.isActive(conn, shift)) {
                throw new UserException("error.invalidInput");
            }
            List<LineRow> tree = StructureService.tree(structureDao.allLines(conn), null, null, "name", true);
            Map<Long, LineRow> byId = new java.util.HashMap<Long, LineRow>();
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
            // The main line and the sublines under it (they follow it in tree order).
            List<LineRow> family = new ArrayList<LineRow>();
            boolean in = false;
            for (LineRow l : tree) {
                if (l.getDepth() == 0) {
                    in = l.getLineId() == main.getLineId();
                }
                if (in && l.isActive()) {
                    family.add(l);
                }
            }
            Map<Long, List<CoverageDao.Placement>> placements = dao.placements(conn, date, shift);
            Map<Long, String> punches = new PunchDao().firstPunches(conn, date, shift);
            LocalDate soon = date.plusDays(Settings.getInt(conn, Settings.EXPIRY_WARNING_DAYS));
            LineCoverage out = new LineCoverage(main);
            Map<LineRow, List<SectionRow>> sectionsOf = new java.util.LinkedHashMap<LineRow, List<SectionRow>>();
            List<Long> sectionIds = new ArrayList<Long>();
            for (LineRow l : family) {
                List<SectionRow> list = structureDao.sectionsOfLine(conn, l.getLineId());
                sectionsOf.put(l, list);
                for (SectionRow s : list) {
                    sectionIds.add(s.getSectionId());
                }
            }
            // Trainings the stations need (owner, 2026-12-10): counted here too, as on rosters.
            com.ajinusa.aspire.dao.TrainingDao.Needs needs = new com.ajinusa.aspire.dao.TrainingDao().needs(conn, sectionIds, date);
            for (LineRow l : family) {
                for (SectionRow s : sectionsOf.get(l)) {
                    if (s.isActive()) {
                        Coverage cov = coverage(conn, s, l, date, placements, punches, soon, needs);
                        if (presentOnly) {
                            cov.keepPresentOnly();
                        }
                        out.sections.add(cov);
                    }
                }
            }
            return out;
        }
    }

    public List<ShiftOption> shifts() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return shiftDao.active(conn);
        }
    }

    // ================================================================ coverage finder

    /** One worker who can cover the section. */
    public static final class Candidate {
        private final CoverageDao.Candidate c;
        private final boolean present;
        private final String clockIn;
        private final List<String> placedOn = new ArrayList<String>();
        private boolean onCritical;
        private boolean onThisSection;
        private boolean expiringSoon;
        private LocalDate lastDay;
        private int days;
        private List<com.ajinusa.aspire.util.LocalText> missingTrainings = Collections.emptyList();

        /** Trainings the section needs that this person does not hold valid (owner, 2026-12-10). */
        public List<com.ajinusa.aspire.util.LocalText> getMissingTrainings() { return missingTrainings; }

        Candidate(CoverageDao.Candidate c, boolean present, String clockIn) {
            this.c = c;
            this.present = present;
            this.clockIn = clockIn;
        }

        public long getEmployeeId() { return c.employeeId; }
        public String getAssociateId() { return c.associateId; }
        public String getName() { return c.name; }
        public String getShiftCode() { return c.shiftCode; }
        public String getLevelCode() { return c.levelCode; }
        /** U or O; false = L ("with supervision"). */
        public boolean isQualified() { return c.qualified; }
        public String getExpiresOnText() { return c.expiresOn == null ? "" : c.expiresOn.toString(); }
        public boolean isExpiringSoon() { return expiringSoon; }
        /** Marked present on a roster, or clocked in, for this date + shift. */
        public boolean isPresent() { return present; }
        /** First clock-in ("HH:mm"), or null. */
        public String getClockIn() { return clockIn; }
        /** "Line: Section" of each roster slot that date + shift (empty = on no roster). */
        public List<String> getPlacedOn() { return placedOn; }
        public boolean isFree() { return placedOn.isEmpty(); }
        public boolean isOnCritical() { return onCritical; }
        /** Already on this section that date + shift. */
        public boolean isOnThisSection() { return onThisSection; }
        public String getLastDayText() { return lastDay == null ? "" : lastDay.toString(); }
        /** Days worked on this section in the last 12 months (confirmed rosters). */
        public int getDays() { return days; }

        /** 0 present + free, 1 present on non-critical, 2 present on critical, 3 not present, 4 already here. */
        int group() {
            if (onThisSection) {
                return 4;
            }
            if (!present) {
                return 3;
            }
            return placedOn.isEmpty() ? 0 : (onCritical ? 2 : 1);
        }
    }

    /** What the coverage finder shows for one section + date + shift. */
    public static final class Coverage {
        private final SectionRow section;
        private final LineRow line;
        private final List<Candidate> qualified = new ArrayList<Candidate>();
        private final List<Candidate> supervised = new ArrayList<Candidate>();
        private final List<Candidate> untrained = new ArrayList<Candidate>();
        private List<com.ajinusa.aspire.util.LocalText> trainings = Collections.emptyList();

        Coverage(SectionRow section, LineRow line) {
            this.section = section;
            this.line = line;
        }

        public SectionRow getSection() { return section; }
        public LineRow getLine() { return line; }
        /** U/O holding every training the section needs, best first. */
        public List<Candidate> getQualified() { return qualified; }
        /** L ("with supervision"), best first. */
        public List<Candidate> getSupervised() { return supervised; }
        /**
         * U/O on the section but missing a training its stations need (owner, 2026-12-10): they
         * cannot be placed there, so they are not counted as qualified.
         */
        public List<Candidate> getUntrained() { return untrained; }
        /** Trainings the section's stations need (empty = none). */
        public List<com.ajinusa.aspire.util.LocalText> getTrainings() { return trainings; }
        public boolean isNeedsTraining() { return !trainings.isEmpty(); }
        /**
         * Critical section (or one needing trainings, which works like a critical one) with
         * fewer qualified people at work than its minimum.
         */
        public boolean isUnderCovered() {
            return (section.isCritical() || isNeedsTraining()) && getQualifiedPresent() < section.getMinQualified();
        }

        /** "Currently present" filter: drop the people not at work (the at-work count stays the same). */
        void keepPresentOnly() {
            qualified.removeIf(c -> !c.isPresent());
            supervised.removeIf(c -> !c.isPresent());
            untrained.removeIf(c -> !c.isPresent());
        }

        /** Qualified people present that date + shift and not already on this section. */
        public int getQualifiedPresent() {
            int n = 0;
            for (Candidate c : qualified) {
                n += c.isPresent() && !c.isOnThisSection() ? 1 : 0;
            }
            return n;
        }
    }

    /** Who can cover one section (placements and clock-ins of the date + shift loaded once per line). */
    private Coverage coverage(Connection conn, SectionRow section, LineRow line, LocalDate date,
                              Map<Long, List<CoverageDao.Placement>> placements, Map<Long, String> punches,
                              LocalDate soon, com.ajinusa.aspire.dao.TrainingDao.Needs needs) throws SQLException {
        {
            long sectionId = section.getSectionId();
            Coverage out = new Coverage(section, line);
            out.trainings = needs.needed(sectionId);
            Map<Long, CoverageDao.Experience> exp = dao.experience(conn, sectionId, date.minusMonths(12), date);

            for (CoverageDao.Candidate c : dao.candidates(conn, sectionId, date)) {
                List<CoverageDao.Placement> slots = placements.get(c.employeeId);
                boolean present = punches.containsKey(c.employeeId);
                Candidate row = new Candidate(c, present || anyPresent(slots), punches.get(c.employeeId));
                if (slots != null) {
                    for (CoverageDao.Placement p : slots) {
                        String where = p.lineName + ": " + p.sectionName;
                        if (!row.placedOn.contains(where)) {
                            row.placedOn.add(where);
                        }
                        row.onCritical |= p.critical;
                        row.onThisSection |= p.sectionId == sectionId;
                    }
                }
                row.expiringSoon = c.expiresOn != null && !c.expiresOn.isAfter(soon);
                CoverageDao.Experience e = exp.get(c.employeeId);
                if (e != null) {
                    row.lastDay = e.lastDay;
                    row.days = e.days;
                }
                row.missingTrainings = needs.missing(sectionId, c.employeeId);
                if (c.qualified && !row.missingTrainings.isEmpty()) {
                    out.untrained.add(row);
                } else {
                    (c.qualified ? out.qualified : out.supervised).add(row);
                }
            }
            Collections.sort(out.qualified, ORDER);
            Collections.sort(out.supervised, ORDER);
            Collections.sort(out.untrained, ORDER);
            return out;
        }
    }

    private static boolean anyPresent(List<CoverageDao.Placement> slots) {
        if (slots != null) {
            for (CoverageDao.Placement p : slots) {
                if (p.present) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Free and present first, then most recently worked there, then most days there, then name. */
    static final Comparator<Candidate> ORDER = new Comparator<Candidate>() {
        @Override
        public int compare(Candidate a, Candidate b) {
            int g = Integer.compare(a.group(), b.group());
            if (g != 0) {
                return g;
            }
            if (a.lastDay != null || b.lastDay != null) {
                if (a.lastDay == null) {
                    return 1;
                }
                if (b.lastDay == null) {
                    return -1;
                }
                int d = b.lastDay.compareTo(a.lastDay);
                if (d != 0) {
                    return d;
                }
            }
            int n = Integer.compare(b.days, a.days);
            return n != 0 ? n : a.getName().compareToIgnoreCase(b.getName());
        }
    };

    // ================================================================ single points of failure

    /** One critical section with its qualified headcount per shift. */
    public static final class Risk {
        private final CoverageDao.CriticalSection section;
        private final List<int[]> perShift = new ArrayList<int[]>(); // {count, expiring soon}, in shifts order
        private int noShift;
        private int worstGap;
        private long mainLineId;
        private Long areaId;
        private List<com.ajinusa.aspire.util.LocalText> trainings = Collections.emptyList();

        Risk(CoverageDao.CriticalSection section) {
            this.section = section;
        }

        /** Trainings the section's stations need (owner, 2026-12-10); counts include only holders. */
        public List<com.ajinusa.aspire.util.LocalText> getTrainings() { return trainings; }

        /** The main line (the section's own line, or the line above a subline): for the line filter. */
        public long getMainLineId() { return mainLineId; }
        /** The area (a subline left blank follows its line), or null: for the area filter. */
        public Long getAreaId() { return areaId; }
        /** Qualified people on the shift at this position of the shifts list. */
        public int countOn(int shiftIndex) { return perShift.get(shiftIndex)[0]; }
        public long getSectionId() { return section.sectionId; }
        public String getSectionName() { return section.sectionName; }
        public String getStations() { return section.stations == null ? "" : section.stations; }
        public String getLineName() { return section.lineName; }
        public int getMinQualified() { return section.minQualified; }
        /** Per shift (same order as the shifts list): [0] qualified people, [1] of them expiring soon. */
        public List<int[]> getPerShift() { return perShift; }
        /** Qualified people with no shift on record (they could work either). */
        public int getNoShift() { return noShift; }
        /** How many people short on the worst shift (0 = enough on every shift). */
        public int getWorstGap() { return worstGap; }
        /** (Not "short": a Java keyword cannot be used in the page's EL.) */
        public boolean isBelowMinimum() { return worstGap > 0; }
    }

    /** The dashboard: shifts (columns) and every critical section, short ones first. */
    public static final class Risks {
        private final List<ShiftOption> shifts;
        private final List<Risk> rows;

        Risks(List<ShiftOption> shifts, List<Risk> rows) {
            this.shifts = shifts;
            this.rows = rows;
        }

        public List<ShiftOption> getShifts() { return shifts; }
        public List<Risk> getRows() { return rows; }
        public int getShortCount() {
            int n = 0;
            for (Risk r : rows) {
                n += r.isBelowMinimum() ? 1 : 0;
            }
            return n;
        }
    }

    public Risks risks() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            LocalDate today = LocalDate.now(clock);
            LocalDate soon = today.plusDays(Settings.getInt(conn, Settings.EXPIRY_WARNING_DAYS));
            List<ShiftOption> shifts = shiftDao.active(conn);
            Map<String, int[]> counts = dao.qualifiedCounts(conn, today, soon);
            // Main line and area of each line (filters, owner 2026-12-04).
            Map<Long, Long> parentOf = new java.util.HashMap<Long, Long>();
            for (LineRow l : structureDao.allLines(conn)) {
                parentOf.put(l.getLineId(), l.getParentLineId());
            }
            com.ajinusa.aspire.model.LineLeaders matrix = new com.ajinusa.aspire.dao.LeaderDao().load(conn);
            List<CoverageDao.CriticalSection> sections = dao.criticalSections(conn);
            // Sections needing trainings (owner, 2026-12-10): counted again person by person,
            // keeping only people holding every training valid today.
            List<Long> ids = new ArrayList<Long>();
            for (CoverageDao.CriticalSection s : sections) {
                ids.add(s.sectionId);
            }
            com.ajinusa.aspire.dao.TrainingDao.Needs needs = new com.ajinusa.aspire.dao.TrainingDao().needs(conn, ids, today);
            List<Long> trained = new ArrayList<Long>();
            for (Long id : ids) {
                if (needs.needs(id)) {
                    trained.add(id);
                    counts.keySet().removeIf(k -> k.startsWith(id + ":"));
                }
            }
            for (CoverageDao.QualifiedPerson p : dao.qualifiedPeople(conn, today, trained)) {
                if (needs.holdsAll(p.sectionId, p.employeeId)) {
                    int[] c = counts.computeIfAbsent(p.sectionId + ":" + p.shift, k -> new int[2]);
                    c[0]++;
                    c[1] += p.expiresOn != null && !p.expiresOn.isAfter(soon) ? 1 : 0;
                }
            }
            List<Risk> rows = new ArrayList<Risk>();
            for (CoverageDao.CriticalSection s : sections) {
                Risk r = new Risk(s);
                r.trainings = needs.needed(s.sectionId);
                long main = s.lineId;
                for (int guard = 0; parentOf.get(main) != null && guard < 10; guard++) {
                    main = parentOf.get(main);
                }
                r.mainLineId = main;
                r.areaId = matrix.area(s.lineId);
                for (ShiftOption sh : shifts) {
                    int[] c = counts.get(s.sectionId + ":" + sh.getCode());
                    int[] v = c == null ? new int[] {0, 0} : c;
                    r.perShift.add(v);
                    r.worstGap = Math.max(r.worstGap, s.minQualified - v[0]);
                }
                int[] none = counts.get(s.sectionId + ":");
                r.noShift = none == null ? 0 : none[0];
                rows.add(r);
            }
            Collections.sort(rows, new Comparator<Risk>() {
                @Override
                public int compare(Risk a, Risk b) {
                    int g = Integer.compare(b.worstGap, a.worstGap);
                    return g != 0 ? g : a.getLineName().compareToIgnoreCase(b.getLineName());
                }
            });
            return new Risks(shifts, rows);
        }
    }
}
