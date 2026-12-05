package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AreaDao;
import com.ajinusa.aspire.dao.LeaderDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.dao.VersatilityDao;
import com.ajinusa.aspire.model.AreaRow;
import com.ajinusa.aspire.model.LineLeaders;
import com.ajinusa.aspire.model.LineRow;

/**
 * Worker versatility ranking (Phase 10, owner 2026-12-03): ACTIVE operators ranked by how
 * many sections they are current qualified on (ACTIVE certification, not expired, U or O),
 * with "with supervision" (L) and "in training" (I) shown apart. Shows who is most
 * versatile (cover, overtime, lunch) and who needs training. Everyone signed in may look.
 *
 * Score = U count + O count x VERSATILITY_O_PERCENT / 100 (owner: O counts more; 150 by
 * default) + L x VERSATILITY_L_PERCENT / 100 (50) + I x VERSATILITY_I_PERCENT / 100 (25)
 * (owner, 2026-12-03: L and I count a little too); all ADMIN settings. Ties: more O first, then more L, then by name; people with the
 * same score and O count share a rank.
 *
 * Filters: shift (people with no shift on record are shown with either), a main line (its
 * sublines included), an area (a subline left blank follows its line), and a search by
 * name or ID that only narrows the list (ranks stay as in the whole list). Plant-wide (no
 * line and no area), every operator is listed, also those qualified nowhere; with a line or
 * area, only people with a certification (any level, not expired) there.
 */
public class VersatilityService {

    private final DataSource dataSource;
    private final Clock clock;
    private final VersatilityDao dao = new VersatilityDao();
    private final StructureDao structureDao = new StructureDao();

    public VersatilityService(DataSource dataSource) {
        this(dataSource, com.ajinusa.aspire.util.AppClock.INSTANCE);
    }

    public VersatilityService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
    }

    /** One operator on the ranking. */
    public static final class Row {
        private int rank;
        private final VersatilityDao.Worker worker;
        private int u;
        private int o;
        private int l;
        private int i;
        private int expiringSoon;
        private double score;

        Row(VersatilityDao.Worker worker) {
            this.worker = worker;
        }

        public int getRank() { return rank; }
        public long getEmployeeId() { return worker.employeeId; }
        public String getAssociateId() { return worker.associateId; }
        public String getName() { return worker.name; }
        public String getShiftCode() { return worker.shiftCode; }
        /** Sections qualified on (U + O). */
        public int getQualified() { return u + o; }
        public int getU() { return u; }
        public int getO() { return o; }
        /** With supervision (L). */
        public int getL() { return l; }
        /** In training (I). */
        public int getI() { return i; }
        /** Qualified certifications expiring within EXPIRY_WARNING_DAYS. */
        public int getExpiringSoon() { return expiringSoon; }
        public double getScore() { return score; }
        /** "5" or "5.5". */
        public String getScoreText() {
            return score == Math.rint(score) ? String.valueOf((long) score)
                    : String.format(Locale.ROOT, "%.2f", score).replaceAll("0$", ""); // 2.75, 2.5
        }
        /** Qualified nowhere (in the filter's sections): needs training. */
        public boolean isNone() { return u + o == 0; }
    }

    /** The ranking for a filter. */
    public static final class Result {
        private final List<Row> rows;
        private final int oPercent;
        private final int lPercent;
        private final int iPercent;
        private final int warningDays;
        private final int sectionCount;

        Result(List<Row> rows, int oPercent, int lPercent, int iPercent, int warningDays, int sectionCount) {
            this.rows = rows;
            this.oPercent = oPercent;
            this.lPercent = lPercent;
            this.iPercent = iPercent;
            this.warningDays = warningDays;
            this.sectionCount = sectionCount;
        }

        public List<Row> getRows() { return rows; }
        /** An O counts this percent of a U. */
        public int getOPercent() { return oPercent; }
        /** "1.5": what an O counts. */
        public String getWeightText() { return weight(oPercent); }
        /** "0.5": what an L counts. */
        public String getSupervisedWeightText() { return weight(lPercent); }
        /** "0.25": what an I counts. */
        public String getTrainingWeightText() { return weight(iPercent); }

        /** 150 -> "1.5", 25 -> "0.25", 100 -> "1". */
        private static String weight(int percent) {
            return percent % 100 == 0 ? String.valueOf(percent / 100)
                    : String.format(Locale.ROOT, "%.2f", percent / 100.0).replaceAll("0$", "");
        }
        public int getWarningDays() { return warningDays; }
        /** Active sections the counts are taken over. */
        public int getSectionCount() { return sectionCount; }
    }

    public List<AreaRow> areas() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            List<AreaRow> out = new ArrayList<AreaRow>();
            for (AreaRow a : new AreaDao().all(conn)) {
                if (a.isActive()) {
                    out.add(a);
                }
            }
            return out;
        }
    }

    /**
     * @param shift  shift code, or null/blank for every shift
     * @param lineId a main line (sublines included), or null
     * @param areaId an area, or null
     * @param text   part of a name or ID, or null/blank
     */
    public Result ranking(String shift, Long lineId, Long areaId, String text) throws SQLException {
        LocalDate today = LocalDate.now(clock);
        try (Connection conn = dataSource.getConnection()) {
            int oPercent = Settings.getInt(conn, Settings.VERSATILITY_O_PERCENT);
            int lPercent = Settings.getInt(conn, Settings.VERSATILITY_L_PERCENT);
            int iPercent = Settings.getInt(conn, Settings.VERSATILITY_I_PERCENT);
            int warningDays = Settings.getInt(conn, Settings.EXPIRY_WARNING_DAYS);
            LineLeaders matrix = new LeaderDao().load(conn);

            // The lines in the filter: main line of each line, and its area.
            Map<Long, Long> parentOf = new HashMap<Long, Long>();
            List<LineRow> lines = structureDao.allLines(conn);
            for (LineRow l : lines) {
                parentOf.put(l.getLineId(), l.getParentLineId());
            }
            Map<Long, Boolean> inScope = new HashMap<Long, Boolean>();
            int sectionCount = 0;
            for (LineRow l : lines) {
                boolean in = l.isActive()
                        && (lineId == null || lineId.equals(mainOf(parentOf, l.getLineId())))
                        && (areaId == null || areaId.equals(matrix.area(l.getLineId())));
                inScope.put(l.getLineId(), in);
                if (in) {
                    for (com.ajinusa.aspire.model.SectionRow sec : structureDao.sectionsOfLine(conn, l.getLineId())) {
                        sectionCount += sec.isActive() ? 1 : 0;
                    }
                }
            }
            boolean plantWide = lineId == null && areaId == null;

            Map<Long, Row> byId = new LinkedHashMap<Long, Row>();
            for (VersatilityDao.Worker w : dao.operators(conn)) {
                if (shift == null || shift.isEmpty() || w.shiftCode == null || shift.equals(w.shiftCode)) {
                    byId.put(w.employeeId, new Row(w));
                }
            }
            Map<Long, Boolean> hasCert = new HashMap<Long, Boolean>();
            for (VersatilityDao.Cert c : dao.activeCerts(conn)) {
                Row row = byId.get(c.employeeId);
                if (row == null || !Boolean.TRUE.equals(inScope.get(c.lineId))
                        || (c.expiresOn != null && c.expiresOn.isBefore(today))) {
                    continue; // another shift, outside the filter, or expired
                }
                hasCert.put(c.employeeId, true);
                if ("O".equals(c.levelCode)) {
                    row.o++;
                } else if (c.qualified) {
                    row.u++;
                } else if ("L".equals(c.levelCode)) {
                    row.l++;
                } else {
                    row.i++;
                }
                if (c.qualified && c.expiresOn != null && !c.expiresOn.isAfter(today.plusDays(warningDays))) {
                    row.expiringSoon++;
                }
            }

            List<Row> ranked = new ArrayList<Row>();
            for (Row row : byId.values()) {
                if (plantWide || hasCert.containsKey(row.getEmployeeId())) {
                    row.score = row.u + (row.o * oPercent + row.l * lPercent + row.i * iPercent) / 100.0;
                    ranked.add(row);
                }
            }
            ranked.sort((a, b) -> {
                if (a.score != b.score) {
                    return a.score > b.score ? -1 : 1;
                }
                if (a.o != b.o) {
                    return b.o - a.o;
                }
                if (a.l != b.l) {
                    return b.l - a.l;
                }
                return a.getName().compareToIgnoreCase(b.getName());
            });
            for (int n = 0; n < ranked.size(); n++) {
                Row row = ranked.get(n);
                Row before = n == 0 ? null : ranked.get(n - 1);
                row.rank = before != null && before.score == row.score && before.o == row.o ? before.rank : n + 1;
            }

            // The search narrows the list; ranks stay those of the whole list.
            List<Row> out = ranked;
            if (text != null && !text.trim().isEmpty()) {
                String q = text.trim().toLowerCase(Locale.ROOT);
                out = new ArrayList<Row>();
                for (Row row : ranked) {
                    if (row.worker.associateId.toLowerCase(Locale.ROOT).contains(q)
                            || row.worker.name.toLowerCase(Locale.ROOT).contains(q)
                            || row.worker.nameEn.toLowerCase(Locale.ROOT).contains(q)) {
                        out.add(row);
                    }
                }
            }
            return new Result(out, oPercent, lPercent, iPercent, warningDays, sectionCount);
        }
    }

    private static Long mainOf(Map<Long, Long> parentOf, long lineId) {
        Long id = lineId;
        for (int steps = 0; parentOf.get(id) != null && steps <= parentOf.size(); steps++) {
            id = parentOf.get(id);
        }
        return id;
    }
}
