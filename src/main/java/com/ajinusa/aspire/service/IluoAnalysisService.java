package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.LeaderDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.dao.VersatilityDao;
import com.ajinusa.aspire.model.LineLeaders;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.model.ShiftOption;

/**
 * ILUO analysis (owner, 2026-12-07; /reports/iluo, read only, everyone signed in): how the current
 * certifications are spread over the levels I, L, U and O, plant-wide and per team leader, then per
 * line they lead. Filters: area (a subline left blank follows its line; 0 = lines in no area) and
 * shift.
 * <p>
 * Counted (same rules as the versatility ranking): ACTIVE certifications of ACTIVE operators on
 * active sections of active lines, not expired today. A line on a shift belongs to its effective
 * team leader of that shift (the management matrix: a subline left empty follows the line above);
 * nobody = "No team leader". It counts the people of that shift and the people with no shift on
 * record (as the training matrix does), so with every shift shown a no-shift person is counted under
 * each shift's team leader; the plant summary counts every certification once.
 * Critical sections short = critical sections with fewer qualified people (U/O) of that shift than
 * their minimum.
 */
public class IluoAnalysisService {

    /** The levels in the order shown. */
    public static final List<String> LEVELS = Arrays.asList("I", "L", "U", "O");

    private final DataSource dataSource;
    private final Clock clock;
    private final VersatilityDao dao = new VersatilityDao();
    private final StructureDao structureDao = new StructureDao();

    public IluoAnalysisService(DataSource dataSource) {
        this(dataSource, com.ajinusa.aspire.util.AppClock.INSTANCE);
    }

    public IluoAnalysisService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
    }

    /** One part of a level bar. */
    public static final class Segment {
        private final String level;
        private final int count;
        private final double percent;

        Segment(String level, int count, int total) {
            this.level = level;
            this.count = count;
            this.percent = total == 0 ? 0 : 100.0 * count / total;
        }

        public String getLevel() { return level; }
        public int getCount() { return count; }
        /** For the bar width (js/chart-sizes.js). */
        public String getPercent() { return String.format(Locale.ROOT, "%.2f", percent); }
        public long getRounded() { return Math.round(percent); }
        /** Wide enough to print its number inside. */
        public boolean isRoomy() { return percent >= 8; }
    }

    /** Counts by level, people, expiring and critical sections: for the plant, a team leader or a line. */
    public static class Counts {
        final int[] levels = new int[LEVELS.size()];
        final Set<Long> people = new HashSet<Long>();
        /** People with at least one U or O counted here. */
        final Set<Long> qualifiedPeople = new HashSet<Long>();
        /** For the ratio: qualified people and sections summed over lines (a team leader = sum of their lines). */
        int ratioPeople;
        int ratioSections;
        int expiring;
        int criticalSections;
        int criticalShort;

        void add(VersatilityDao.Cert c, boolean expiringSoon) {
            int i = LEVELS.indexOf(c.levelCode);
            if (i >= 0) {
                levels[i]++;
            }
            people.add(c.employeeId);
            if (c.qualified) {
                qualifiedPeople.add(c.employeeId);
            }
            expiring += expiringSoon ? 1 : 0;
        }

        void addAll(Counts other) {
            for (int i = 0; i < levels.length; i++) {
                levels[i] += other.levels[i];
            }
            people.addAll(other.people);
            qualifiedPeople.addAll(other.qualifiedPeople);
            ratioPeople += other.ratioPeople;
            ratioSections += other.ratioSections;
            expiring += other.expiring;
            criticalSections += other.criticalSections;
            criticalShort += other.criticalShort;
        }

        public int getI() { return levels[0]; }
        public int getL() { return levels[1]; }
        public int getU() { return levels[2]; }
        public int getO() { return levels[3]; }
        /** Certifications counted. */
        public int getTotal() {
            int n = 0;
            for (int c : levels) {
                n += c;
            }
            return n;
        }
        /** People with at least one certification counted. */
        public int getPeople() { return people.size(); }
        /** Qualified (U + O). */
        public int getQualified() { return levels[2] + levels[3]; }
        /** People qualified (U or O) on at least one section here. */
        public int getQualifiedPeople() { return qualifiedPeople.size(); }
        /**
         * Ratio (owner, 2026-12-07) = qualified people / sections ("1.00" = one qualified person per
         * section), so lines and team leaders of any size compare; a team leader = their lines summed.
         * "-" = no sections.
         */
        public String getRatio() {
            return ratioSections == 0 ? "-" : String.format(Locale.ROOT, "%.2f", (double) ratioPeople / ratioSections);
        }
        /** The ratio's two numbers (qualified people summed over lines, sections summed over lines). */
        public int getRatioPeople() { return ratioPeople; }
        public int getRatioSections() { return ratioSections; }
        /** Under one qualified person per section. */
        public boolean isRatioLow() { return ratioSections > 0 && ratioPeople < ratioSections; }
        /** Qualified as a whole percent of the certifications. */
        public long getQualifiedPercent() { return getTotal() == 0 ? 0 : Math.round(100.0 * getQualified() / getTotal()); }
        /** Qualified certifications expiring within EXPIRY_WARNING_DAYS. */
        public int getExpiring() { return expiring; }
        public int getCriticalSections() { return criticalSections; }
        public int getCriticalShort() { return criticalShort; }
        /** The level bar: I, L, U, O (empty ones left out). */
        public List<Segment> getSegments() {
            List<Segment> out = new ArrayList<Segment>();
            for (int i = 0; i < levels.length; i++) {
                if (levels[i] > 0) {
                    out.add(new Segment(LEVELS.get(i), levels[i], getTotal()));
                }
            }
            return out;
        }
    }

    /** One line (main line or subline) under a team leader, for one shift. */
    public static final class LineStat extends Counts {
        private final long lineId;
        private final long mainLineId;
        private final String name;
        private final boolean subline;
        private final int sections;
        private final String sortKey;

        LineStat(long lineId, long mainLineId, String name, boolean subline, int sections, String sortKey) {
            this.lineId = lineId;
            this.mainLineId = mainLineId;
            this.name = name;
            this.subline = subline;
            this.sections = sections;
            this.sortKey = sortKey;
        }

        public long getLineId() { return lineId; }
        /** For the training matrix link (it opens a main line with its sublines). */
        public long getMainLineId() { return mainLineId; }
        public String getName() { return name; }
        public boolean isSubline() { return subline; }
        /** Active sections of the line. */
        public int getSections() { return sections; }
    }

    /** A team leader on a shift with the lines they lead (or "No team leader"). */
    public static final class Group extends Counts {
        private final Long leaderId;
        private final String leaderName;
        private final String shiftCode;
        private final Set<String> supervisors = new LinkedHashSet<String>();
        private final List<LineStat> lines = new ArrayList<LineStat>();

        Group(Long leaderId, String leaderName, String shiftCode) {
            this.leaderId = leaderId;
            this.leaderName = leaderName;
            this.shiftCode = shiftCode;
        }

        public Long getLeaderId() { return leaderId; }
        /** Null = no team leader picked for these lines on that shift. */
        public String getLeaderName() { return leaderName; }
        public String getShiftCode() { return shiftCode; }
        /** The area supervisors of these lines on that shift, joined. */
        public String getSupervisors() { return String.join(", ", supervisors); }
        public List<LineStat> getLines() { return lines; }
        /** An id for the page (#tl-...). */
        public String getAnchor() { return (leaderId == null ? "none" : String.valueOf(leaderId)) + "-" + shiftCode; }

        /** Ratio as a number (0 = no sections). */
        double ratioValue() { return ratioSections == 0 ? 0 : (double) ratioPeople / ratioSections; }
        /** At or above the healthy ratio (HEALTHY_RATIO). */
        public boolean isRatioHealthy() { return ratioSections > 0 && ratioValue() >= HEALTHY_RATIO; }

        private String chartHeight = "0";
        /** Column height in the ratio chart, percent of the chart's top (set by Result). */
        public String getChartHeight() { return chartHeight; }
    }

    /**
     * Healthy ratio (owner, 2026-12-07): 3 qualified people per section. Drawn as a line on the ratio
     * chart; columns at or above it are green.
     */
    public static final int HEALTHY_RATIO = 3;

    /** A grid line of the ratio chart: its value and its height in percent. */
    public static final class Tick {
        private final int value;
        private final String percent;
        Tick(int value, String percent) { this.value = value; this.percent = percent; }
        public int getValue() { return value; }
        public String getPercent() { return percent; }
    }

    /** The whole analysis. */
    public static final class Result {
        private final Counts plant;
        private final List<Group> groups;
        private final int warningDays;
        private final int operators;
        private final int certified;

        Result(Counts plant, List<Group> groups, int warningDays, int operators, int certified) {
            this.plant = plant;
            this.groups = groups;
            this.warningDays = warningDays;
            this.operators = operators;
            this.certified = certified;
            // Ratio chart: the top is the next whole number above the highest ratio, never below the
            // healthy line + 1, so the line always shows with room above it.
            double top = HEALTHY_RATIO + 1;
            for (Group g : groups) {
                top = Math.max(top, Math.ceil(g.ratioValue()));
            }
            this.chartMax = (int) top;
            for (Group g : groups) {
                g.chartHeight = pct(g.ratioValue());
            }
        }

        private final int chartMax;

        private String pct(double value) {
            return String.format(Locale.ROOT, "%.2f", 100.0 * value / chartMax);
        }

        /** The ratio chart's top value. */
        public int getChartMax() { return chartMax; }
        public int getHealthyRatio() { return HEALTHY_RATIO; }
        /** Height of the healthy line, percent of the chart. */
        public String getHealthyPercent() { return pct(HEALTHY_RATIO); }
        /** Grid lines 0, 1, 2 ... chartMax (every 2 above 8, so labels do not crowd). */
        public List<Tick> getTicks() {
            int step = chartMax > 8 ? 2 : 1;
            List<Tick> out = new ArrayList<Tick>();
            for (int v = 0; v <= chartMax; v += step) {
                out.add(new Tick(v, pct(v)));
            }
            return out;
        }

        /** ACTIVE operators of the shift chosen (and those with no shift on record); every one when no shift. */
        public int getOperators() { return operators; }
        /** Of them, qualified (U or O, not expired) on at least one section of the lines selected. */
        public int getCertified() { return certified; }
        /** The rest: qualified on no section of the lines selected. */
        public int getUncertified() { return operators - certified; }
        public long getCertifiedPercent() { return operators == 0 ? 0 : Math.round(100.0 * certified / operators); }
        /** Header pills (owner's picture, 2026-12-07): one decimal, "3.4" and "96.6". */
        public String getCertifiedPercent1() { return String.format(Locale.ROOT, "%.1f", operators == 0 ? 0 : 100.0 * certified / operators); }
        public String getUncertifiedPercent1() { return String.format(Locale.ROOT, "%.1f", operators == 0 ? 0 : 100.0 * (operators - certified) / operators); }
        /** Bar parts: certified, uncertified (for js/chart-sizes.js). */
        public String getCertifiedWidth() { return String.format(Locale.ROOT, "%.2f", operators == 0 ? 0 : 100.0 * certified / operators); }
        public String getUncertifiedWidth() { return String.format(Locale.ROOT, "%.2f", operators == 0 ? 0 : 100.0 * (operators - certified) / operators); }

        public Counts getPlant() { return plant; }
        public List<Group> getGroups() { return groups; }
        public int getWarningDays() { return warningDays; }
    }

    /**
     * @param areaId an area; 0 = lines in no area; null = every area
     * @param shift  a shift code, or null/blank for every shift
     */
    public Result analyse(Long areaId, String shift) throws SQLException {
        LocalDate today = LocalDate.now(clock);
        boolean oneShift = shift != null && !shift.trim().isEmpty();
        try (Connection conn = dataSource.getConnection()) {
            int warningDays = Settings.getInt(conn, Settings.EXPIRY_WARNING_DAYS);
            LineLeaders matrix = new LeaderDao().load(conn);
            List<String> shifts = new ArrayList<String>();
            for (ShiftOption s : new ShiftDao().active(conn)) {
                if (!oneShift || s.getCode().equals(shift)) {
                    shifts.add(s.getCode());
                }
            }

            // Lines in the filter, with their sections.
            List<LineRow> all = structureDao.allLines(conn);
            Map<Long, LineRow> byId = new HashMap<Long, LineRow>();
            for (LineRow l : all) {
                byId.put(l.getLineId(), l);
            }
            List<LineRow> lines = new ArrayList<LineRow>();
            Map<Long, List<SectionRow>> sectionsOf = new HashMap<Long, List<SectionRow>>();
            for (LineRow l : all) {
                Long area = matrix.area(l.getLineId());
                boolean inArea = areaId == null || (areaId == 0 ? area == null : areaId.equals(area));
                if (!l.isActive() || !inArea) {
                    continue;
                }
                lines.add(l);
                List<SectionRow> secs = new ArrayList<SectionRow>();
                for (SectionRow s : structureDao.sectionsOfLine(conn, l.getLineId())) {
                    if (s.isActive()) {
                        secs.add(s);
                    }
                }
                sectionsOf.put(l.getLineId(), secs);
            }

            // People's shifts, and the certifications that count (by line).
            Map<Long, String> shiftOf = new HashMap<Long, String>();
            int operators = 0;
            for (VersatilityDao.Worker w : dao.operators(conn)) {
                shiftOf.put(w.employeeId, w.shiftCode);
                if (!oneShift || w.shiftCode == null || w.shiftCode.equals(shift)) {
                    operators++;
                }
            }
            Map<Long, List<VersatilityDao.Cert>> certsOf = new HashMap<Long, List<VersatilityDao.Cert>>();
            Counts plant = new Counts();
            for (VersatilityDao.Cert c : dao.activeCerts(conn)) {
                if (!sectionsOf.containsKey(c.lineId) || (c.expiresOn != null && c.expiresOn.isBefore(today))) {
                    continue; // outside the filter or expired
                }
                String s = shiftOf.get(c.employeeId);
                if (oneShift && s != null && !s.equals(shift)) {
                    continue;
                }
                certsOf.computeIfAbsent(c.lineId, k -> new ArrayList<VersatilityDao.Cert>()).add(c);
                plant.add(c, expiringSoon(c, today, warningDays));
            }

            // Trainings the stations need (owner, 2026-12-10): such a section has a minimum like a
            // critical one, and only people holding the trainings count toward it.
            List<Long> allSections = new ArrayList<Long>();
            for (List<SectionRow> secs : sectionsOf.values()) {
                for (SectionRow s : secs) {
                    allSections.add(s.getSectionId());
                }
            }
            com.ajinusa.aspire.dao.TrainingDao.Needs needs = new com.ajinusa.aspire.dao.TrainingDao().needs(conn, allSections, today);

            // Per shift: each line to its team leader.
            Map<String, Group> groups = new LinkedHashMap<String, Group>();
            for (String s : shifts) {
                for (LineRow l : lines) {
                    LineLeaders.Leader tl = matrix.effective(l.getLineId(), s);
                    String key = (tl == null ? "~none" : String.valueOf(tl.getEmployeeId())) + "|" + s;
                    Group g = groups.get(key);
                    if (g == null) {
                        g = new Group(tl == null ? null : tl.getEmployeeId(), tl == null ? null : tl.getName(), s);
                        groups.put(key, g);
                    }
                    LineLeaders.Supervisor sv = matrix.supervisor(l.getLineId(), s);
                    if (sv != null) {
                        g.supervisors.add(sv.getName());
                    }
                    long main = mainOf(byId, l.getLineId());
                    String mainName = byId.get(main).getName();
                    LineStat stat = new LineStat(l.getLineId(), main, l.getName(), main != l.getLineId(),
                            sectionsOf.get(l.getLineId()).size(),
                            mainName.toLowerCase(Locale.ROOT) + (main == l.getLineId() ? "" : "\u0001" + l.getName().toLowerCase(Locale.ROOT)));
                    Map<Long, Set<Long>> qualifiedOn = new HashMap<Long, Set<Long>>();
                    for (VersatilityDao.Cert c : certsOf.getOrDefault(l.getLineId(), new ArrayList<VersatilityDao.Cert>())) {
                        String ws = shiftOf.get(c.employeeId);
                        if (ws != null && !ws.equals(s)) {
                            continue; // another shift's person
                        }
                        stat.add(c, expiringSoon(c, today, warningDays));
                        if (c.qualified && needs.holdsAll(c.sectionId, c.employeeId)) {
                            qualifiedOn.computeIfAbsent(c.sectionId, k -> new HashSet<Long>()).add(c.employeeId);
                        }
                    }
                    stat.ratioPeople = stat.getQualifiedPeople();
                    stat.ratioSections = stat.sections;
                    for (SectionRow sec : sectionsOf.get(l.getLineId())) {
                        if (sec.isCritical() || needs.needs(sec.getSectionId())) {
                            stat.criticalSections++;
                            Set<Long> q = qualifiedOn.get(sec.getSectionId());
                            if ((q == null ? 0 : q.size()) < sec.getMinQualified()) {
                                stat.criticalShort++;
                            }
                        }
                    }
                    g.lines.add(stat);
                    g.addAll(stat);
                }
            }

            // Order: shift (as listed), team leaders by name, "No team leader" last; lines by main line.
            List<Group> out = new ArrayList<Group>(groups.values());
            out.sort((a, b) -> {
                int c = Integer.compare(shifts.indexOf(a.shiftCode), shifts.indexOf(b.shiftCode));
                if (c != 0) {
                    return c;
                }
                if ((a.leaderName == null) != (b.leaderName == null)) {
                    return a.leaderName == null ? 1 : -1;
                }
                return a.leaderName == null ? 0 : a.leaderName.compareToIgnoreCase(b.leaderName);
            });
            for (Group g : out) {
                g.lines.sort((a, b) -> a.sortKey.compareTo(b.sortKey));
            }
            return new Result(plant, out, warningDays, operators, plant.getQualifiedPeople());
        }
    }

    private static boolean expiringSoon(VersatilityDao.Cert c, LocalDate today, int warningDays) {
        return c.qualified && c.expiresOn != null && !c.expiresOn.isAfter(today.plusDays(warningDays));
    }

    private static long mainOf(Map<Long, LineRow> byId, long lineId) {
        long id = lineId;
        for (int steps = 0; byId.get(id) != null && byId.get(id).getParentLineId() != null && steps <= byId.size(); steps++) {
            id = byId.get(id).getParentLineId();
        }
        return id;
    }
}
