package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.TreeSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.model.StationRow;
import com.ajinusa.aspire.util.LineLabels;
import com.ajinusa.aspire.util.UserException;

/**
 * Plant structure screens (ADMIN): read the line tree, and change the few
 * things ADMIN sets on screen: active flags, and each section's critical
 * flag and minimum qualified people per shift. Codes and names come from
 * the structure import. Every change is audited.
 */
public class StructureService {

    /** Largest min_qualified the column holds (NUMBER(3)). */
    public static final int MAX_MIN_QUALIFIED = 999;

    private final DataSource dataSource;
    private final StructureDao dao = new StructureDao();
    private final AuditDao auditDao;

    public StructureService(DataSource dataSource) {
        this(dataSource, new AuditDao());
    }

    public StructureService(DataSource dataSource, AuditDao auditDao) {
        this.dataSource = dataSource;
        this.auditDao = auditDao;
    }

    // ------------------------------------------------------------ reading

    /** Every line by name, each main line followed by its sublines (depth set for indenting). */
    public List<LineRow> lineTree() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return tree(dao.allLines(conn), null, null, "name", true);
        }
    }

    /** Sort keys the structure screen accepts (anything else = by name). Codes are not shown on screen. */
    public static final List<String> LINE_SORT_KEYS = Arrays.asList("name", "model", "part");

    /** What the structure screen shows: the (filtered, sorted) tree and the filter choices. */
    public static final class StructureView {
        private final List<LineRow> lines;
        private final List<String> models;
        private final List<String> partTypes;
        private final int total;

        StructureView(List<LineRow> lines, List<String> models, List<String> partTypes, int total) {
            this.lines = lines;
            this.models = models;
            this.partTypes = partTypes;
            this.total = total;
        }

        private List<com.ajinusa.aspire.model.AreaRow> areas = new ArrayList<com.ajinusa.aspire.model.AreaRow>();
        private Map<Long, String> areaNames = new HashMap<Long, String>();

        /** Active areas, by name (filter choices). */
        public List<com.ajinusa.aspire.model.AreaRow> getAreas() { return areas; }
        /** line_id -> the name of the area the line is in (its own, else the line above's); absent = none. */
        public Map<Long, String> getAreaNames() { return areaNames; }

        public List<LineRow> getLines() { return lines; }
        /** Every model any line shows, alphabetical. */
        public List<String> getModels() { return models; }
        /** Every part type set on a main line, alphabetical. */
        public List<String> getPartTypes() { return partTypes; }
        /** Number of lines in the plant (before filtering). */
        public int getTotal() { return total; }
    }

    /**
     * The structure screen.
     *
     * @param model    show only lines that build for this model (null = all)
     * @param partType show only lines of this part type (null = all)
     * @param sort     one of LINE_SORT_KEYS (sublines are sorted within their line)
     * @param asc      true = A to Z
     */
    public StructureView structureView(String model, String partType, String sort, boolean asc) throws SQLException {
        return structureView(model, partType, null, sort, asc);
    }

    /** Area filter value meaning "lines in no area". */
    public static final long NO_AREA = 0L;

    /**
     * The structure screen, also filtered by area (owner, 2026-12-01).
     *
     * @param areaId show only lines in this area (their own, or the line above's when left
     *               blank); NO_AREA = lines in no area; null = all
     */
    public StructureView structureView(String model, String partType, Long areaId, String sort, boolean asc)
            throws SQLException {
        List<LineRow> all;
        Map<Long, Long> areaOf = new HashMap<Long, Long>();
        Map<Long, String> areaNames = new HashMap<Long, String>();
        List<com.ajinusa.aspire.model.AreaRow> areas = new ArrayList<com.ajinusa.aspire.model.AreaRow>();
        try (Connection conn = dataSource.getConnection()) {
            all = dao.allLines(conn);
            com.ajinusa.aspire.model.LineLeaders leaders = new com.ajinusa.aspire.dao.LeaderDao().load(conn);
            Map<Long, String> names = new HashMap<Long, String>();
            for (com.ajinusa.aspire.model.AreaRow a : new com.ajinusa.aspire.dao.AreaDao().all(conn)) {
                names.put(a.getAreaId(), a.getName());
                if (a.isActive()) {
                    areas.add(a);
                }
            }
            for (LineRow l : all) {
                Long a = leaders.area(l.getLineId());
                if (a != null) {
                    areaOf.put(l.getLineId(), a);
                    areaNames.put(l.getLineId(), names.get(a));
                }
            }
        }
        List<LineRow> everything = tree(all, null, null, null, true);
        Set<String> models = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        Set<String> parts = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (LineRow l : everything) {
            models.addAll(l.getShownModels());
            if (l.getDepth() == 0 && l.getPartType() != null) {
                parts.add(l.getPartType());
            }
        }
        StructureView v = new StructureView(tree(all, model, partType, sort, asc, areaId, areaOf),
                new ArrayList<String>(models), new ArrayList<String>(parts), all.size());
        v.areas = areas;
        v.areaNames = areaNames;
        return v;
    }

    /**
     * Orders lines as a tree and works out the Model / Part type each line shows.
     * A line whose parent is missing is shown as a main line.
     *
     * Filtering keeps the lines that match, plus the lines above a matching
     * subline (marked as context) so the tree still makes sense.
     * Sorting orders main lines, and the sublines within each line.
     */
    static List<LineRow> tree(List<LineRow> all, String model, String partType, String sort, boolean asc) {
        return tree(all, model, partType, sort, asc, null, null);
    }

    /** The same, also keeping only lines of one area (see structureView). */
    static List<LineRow> tree(List<LineRow> all, String model, String partType, String sort, boolean asc,
                              Long areaId, Map<Long, Long> areaOf) {
        Map<Long, LineRow> byId = new LinkedHashMap<Long, LineRow>();
        Map<Long, List<LineRow>> children = new LinkedHashMap<Long, List<LineRow>>();
        for (LineRow l : all) {
            byId.put(l.getLineId(), l);
        }
        List<LineRow> roots = new ArrayList<LineRow>();
        for (LineRow l : all) {
            Long parent = l.getParentLineId();
            if (parent == null || !byId.containsKey(parent)) {
                roots.add(l);
            } else {
                if (!children.containsKey(parent)) {
                    children.put(parent, new ArrayList<LineRow>());
                }
                children.get(parent).add(l);
            }
        }
        Walk walk = new Walk(children, model, partType, sort, asc);
        walk.areaId = areaId;
        walk.areaOf = areaOf;
        List<LineRow> out = new ArrayList<LineRow>();
        for (LineRow root : walk.sorted(roots, 0, null, null)) {
            out.addAll(walk.subtree(root, 0, null, null));
        }
        // Lines caught in a parent loop (should not happen; the import prevents it) still show.
        for (LineRow l : all) {
            if (!walk.seen.contains(l.getLineId())) {
                out.addAll(walk.subtree(l, 0, null, null));
            }
        }
        return out;
    }

    /** One pass over the tree (keeps the settings and what was visited). */
    private static final class Walk {
        final Map<Long, List<LineRow>> children;
        final String model;
        final String partType;
        final String sort;
        final boolean asc;
        final Set<Long> seen = new HashSet<Long>();
        /** Area filter (null = all; NO_AREA = in no area) and each line's area. */
        Long areaId;
        Map<Long, Long> areaOf;

        Walk(Map<Long, List<LineRow>> children, String model, String partType, String sort, boolean asc) {
            this.children = children;
            this.model = model;
            this.partType = partType;
            this.sort = sort;
            this.asc = asc;
        }

        /** The line and the sublines under it that should show, in order. */
        List<LineRow> subtree(LineRow line, int depth, String parentPart, List<String> parentModels) {
            List<LineRow> out = new ArrayList<LineRow>();
            if (!seen.add(line.getLineId())) {
                return out;
            }
            LineRow placed = place(line, depth, parentPart, parentModels);
            List<LineRow> below = new ArrayList<LineRow>();
            List<LineRow> kids = children.get(line.getLineId());
            if (kids != null) {
                for (LineRow kid : sorted(kids, depth + 1, placed.getShownPartType(), placed.getShownModels())) {
                    below.addAll(subtree(kid, depth + 1, placed.getShownPartType(), placed.getShownModels()));
                }
            }
            boolean matches = matches(placed);
            if (matches || !below.isEmpty()) {
                out.add(matches ? placed : placed.asContext());
                out.addAll(below);
            }
            return out;
        }

        /** Main lines show their own values; sublines always show their main line's. */
        private static LineRow place(LineRow line, int depth, String parentPart, List<String> parentModels) {
            if (depth == 0 || parentModels == null) {
                return line.placed(depth, line.getPartType(), line.getModels());
            }
            return line.placed(depth, parentPart, parentModels);
        }

        private boolean matches(LineRow l) {
            if (partType != null && !partType.equalsIgnoreCase(l.getShownPartType())) {
                return false;
            }
            if (areaId != null && areaOf != null) {
                Long a = areaOf.get(l.getLineId());
                if (areaId == NO_AREA ? a != null : !areaId.equals(a)) {
                    return false;
                }
            }
            if (model != null) {
                for (String m : l.getShownModels()) {
                    if (m.equalsIgnoreCase(model)) {
                        return true;
                    }
                }
                return false;
            }
            return true;
        }

        /** Siblings in the chosen order (database order if no sort was chosen). */
        List<LineRow> sorted(List<LineRow> lines, final int depth, final String parentPart,
                             final List<String> parentModels) {
            List<LineRow> copy = new ArrayList<LineRow>(lines);
            if (sort == null) {
                return copy;
            }
            Collections.sort(copy, new Comparator<LineRow>() {
                @Override
                public int compare(LineRow a, LineRow b) {
                    // Compare the values the lines will SHOW (own or inherited).
                    LineRow pa = place(a, depth, parentPart, parentModels);
                    LineRow pb = place(b, depth, parentPart, parentModels);
                    int c = compareText(key(pa), key(pb));
                    if (c == 0) {
                        c = compareText(a.getName(), b.getName());
                    }
                    return asc ? c : -c;
                }
            });
            return copy;
        }

        private String key(LineRow l) {
            if ("model".equals(sort)) {
                return l.getShownModelsText();
            } else if ("part".equals(sort)) {
                return l.getShownPartType();
            }
            return l.getName();
        }

        /** Case-insensitive; empty values go last (A to Z). */
        private static int compareText(String a, String b) {
            boolean ea = a == null || a.isEmpty();
            boolean eb = b == null || b.isEmpty();
            if (ea || eb) {
                return ea == eb ? 0 : (ea ? 1 : -1);
            }
            int c = a.compareToIgnoreCase(b);
            return c != 0 ? c : a.compareTo(b);
        }
    }

    /** One line with the Model / Part type it shows (own or inherited). */
    public LineRow lineWithShownValues(long lineId) throws SQLException {
        for (LineRow l : lineTree()) {
            if (l.getLineId() == lineId) {
                return l;
            }
        }
        throw new UserException("error.notFound.text");
    }

    public LineRow line(long lineId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return required(dao.findLine(conn, lineId));
        }
    }

    public List<SectionRow> sections(long lineId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.sectionsOfLine(conn, lineId);
        }
    }

    /** Direct sublines of a line. */
    public List<LineRow> sublines(long lineId) throws SQLException {
        List<LineRow> out = new ArrayList<LineRow>();
        try (Connection conn = dataSource.getConnection()) {
            for (LineRow l : dao.allLines(conn)) {
                if (l.getParentLineId() != null && l.getParentLineId() == lineId) {
                    out.add(l);
                }
            }
        }
        return out;
    }

    public SectionRow section(long sectionId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return required(dao.findSection(conn, sectionId));
        }
    }

    public List<StationRow> stations(long sectionId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.stationsOfSection(conn, sectionId);
        }
    }

    // ------------------------------------------------------------ changes (ADMIN)

    public void setLineActive(final long actorId, final long lineId, final boolean active) throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                LineRow line = required(dao.findLine(conn, lineId));
                if (line.isActive() != active) {
                    dao.updateLineActive(conn, lineId, active);
                    auditDao.log(conn, actorId, null, "LINE_UPDATE", "LINE", lineId,
                            "Line " + line.getLineCode() + ": active " + yn(line.isActive()) + " -> " + yn(active));
                }
                return null;
            }
        });
    }

    /**
     * Saves a MAIN line's models ("MQ4a / MVa"; blank = none) and part type.
     * Sublines cannot be changed: they always use their main line's values.
     */
    public void updateLineLabels(final long actorId, final long lineId, String modelsText, String partTypeText)
            throws SQLException {
        final List<String> models = LineLabels.parseModels(modelsText);
        if (LineLabels.modelsProblem(models) != null) {
            throw new UserException("structure.modelsInvalid", LineLabels.MAX_LENGTH);
        }
        final String partType = LineLabels.clean(partTypeText);
        if (partType != null && partType.length() > LineLabels.MAX_LENGTH) {
            throw new UserException("structure.partTypeInvalid", LineLabels.MAX_LENGTH);
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                LineRow line = required(dao.findLine(conn, lineId));
                if (line.getParentLineId() != null) {
                    throw new UserException("structure.labelsSubline");
                }
                String newPart = partType;
                List<String> changes = new ArrayList<String>();
                if (!new TreeSet<String>(line.getModels()).equals(new TreeSet<String>(models))) {
                    changes.add("models " + dash(line.getModelsText()) + " -> " + dash(String.join(" / ", models)));
                    dao.replaceModels(conn, lineId, models);
                }
                if (!same(line.getPartType(), newPart)) {
                    changes.add("part type " + dash(line.getPartType()) + " -> " + dash(newPart));
                    dao.updatePartType(conn, lineId, newPart);
                }
                if (!changes.isEmpty()) {
                    auditDao.log(conn, actorId, null, "LINE_UPDATE", "LINE", lineId,
                            "Line " + line.getLineCode() + ": " + String.join("; ", changes));
                }
                return null;
            }
        });
    }

    /**
     * "Edit line" pop-up (owner, 2026-12-01): active / inactive, and for a MAIN line its
     * models and part type, in one save. A subline's model and part type always come from
     * its main line, so for a subline only "active" is used. Returns false if nothing
     * changed (the screen then says so).
     */
    public boolean editLine(final long actorId, final long lineId, String modelsText, String partTypeText,
                            final boolean active) throws SQLException {
        final List<String> models = LineLabels.parseModels(modelsText);
        final String partType = LineLabels.clean(partTypeText);
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                LineRow line = required(dao.findLine(conn, lineId));
                List<String> changes = new ArrayList<String>();
                if (line.isActive() != active) {
                    dao.updateLineActive(conn, lineId, active);
                    changes.add("active " + yn(line.isActive()) + " -> " + yn(active));
                }
                if (line.getParentLineId() == null) {
                    if (LineLabels.modelsProblem(models) != null) {
                        throw new UserException("structure.modelsInvalid", LineLabels.MAX_LENGTH);
                    }
                    if (partType != null && partType.length() > LineLabels.MAX_LENGTH) {
                        throw new UserException("structure.partTypeInvalid", LineLabels.MAX_LENGTH);
                    }
                    if (!new TreeSet<String>(line.getModels()).equals(new TreeSet<String>(models))) {
                        changes.add("models " + dash(line.getModelsText()) + " -> " + dash(String.join(" / ", models)));
                        dao.replaceModels(conn, lineId, models);
                    }
                    if (!same(line.getPartType(), partType)) {
                        changes.add("part type " + dash(line.getPartType()) + " -> " + dash(partType));
                        dao.updatePartType(conn, lineId, partType);
                    }
                }
                if (changes.isEmpty()) {
                    return false;
                }
                auditDao.log(conn, actorId, null, "LINE_UPDATE", "LINE", lineId,
                        "Line " + line.getLineCode() + ": " + String.join("; ", changes));
                return true;
            }
        });
    }

    /**
     * Roster groups (owner, 2026-12-04; ADMIN on the line page, "Roster together with"; the
     * shared crews' column line.crew_with_line_id): separate main lines that stand together
     * (e.g. the ROOF lines) are filled in one go: ONE roster, kept under withLineId, lists the
     * sections of all of them, each line with its own button; every section is checked as
     * usual and one Confirm confirms them all. null = its own roster again (its people on the
     * group roster of the shift running now and later move back, splitFromGroup). No chains:
     * the other line must not be in a group itself, and a line others join cannot join
     * another. Moving a line to another group = leaves the old one first. Returns false if
     * nothing changed.
     *
     * Joining: this line's own rosters with people on them:
     * <ul>
     * <li>shifts that have ended: kept as they are (the record);</li>
     * <li>the shift running now (draft or confirmed): its people move to the shared roster
     *     (RosterService.mergeInto), audited;</li>
     * <li>shifts not started yet (copies nobody has worked): everyone is taken off, audited.</li>
     * </ul>
     */
    public boolean setCrewWith(final long actorId, final long lineId, final Long withLineId) throws SQLException {
        return setCrewWith(actorId, lineId, withLineId, new ClockService(dataSource).now());
    }

    /** As above, at a given moment (tests). */
    boolean setCrewWith(final long actorId, final long lineId, final Long withLineId,
                        final com.ajinusa.aspire.model.ShiftMoment now) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                LineRow line = required(dao.findLine(conn, lineId));
                Map<Long, Long> crewWith = dao.crewWith(conn);
                Long current = crewWith.get(lineId);
                if (current == null ? withLineId == null : current.equals(withLineId)) {
                    return false;
                }
                if (line.getParentLineId() != null) {
                    throw new UserException("structure.crewMainOnly");
                }
                LineRow with = null;
                if (withLineId != null) {
                    with = required(dao.findLine(conn, withLineId));
                    if (withLineId == lineId || with.getParentLineId() != null || !with.isActive()
                            || crewWith.containsKey(withLineId)) {
                        throw new UserException("structure.crewCannotShare");
                    }
                    if (crewWith.containsValue(lineId)) {
                        throw new UserException("structure.crewIsShared");
                    }
                }
                com.ajinusa.aspire.dao.RosterDao rosterDao = new com.ajinusa.aspire.dao.RosterDao();
                com.ajinusa.aspire.dao.ShiftDao shiftDao = new com.ajinusa.aspire.dao.ShiftDao();
                // When the shift running now started (no shift running: now itself).
                java.time.LocalDateTime currentStart = now.getShift() == null
                        ? java.time.LocalDateTime.now(com.ajinusa.aspire.util.AppClock.INSTANCE)
                        : now.getWorkDate().atStartOfDay()
                                .plusMinutes(shiftDao.clock(conn, now.getShiftCode()).startOfDay());
                List<String> parts = new ArrayList<String>();
                if (current != null) {
                    // Leaves its group first: its people go back to its own roster (shift running now and later).
                    List<String> split = splitFromGroup(conn, actorId, lineId, current, currentStart);
                    dao.setCrewWith(conn, lineId, null);
                    parts.add("leaves the roster group of line " + required(dao.findLine(conn, current)).getLineCode()
                            + (split.isEmpty() ? "" : " (people of its sections moved back to its own roster: "
                            + String.join(", ", split) + ")"));
                }
                if (with != null) {
                    List<String> emptied = new ArrayList<String>();
                    List<String> merged = new ArrayList<String>();
                    RosterService rosters = new RosterService(dataSource);
                    for (com.ajinusa.aspire.model.RosterDay d : rosterDao.rostersWithPeople(conn, lineId)) {
                        java.time.LocalDateTime start = d.getWorkDate().atStartOfDay()
                                .plusMinutes(shiftDao.clock(conn, d.getShiftCode()).startOfDay());
                        if (start.isBefore(currentStart)) {
                            continue; // a shift that has ended: its roster is the record
                        }
                        if (start.equals(currentStart) || d.isConfirmed()) {
                            // The shift running now: its people join the group roster.
                            int n = rosters.mergeInto(conn, actorId, d, withLineId);
                            merged.add(d.getWorkDate() + " " + d.getShiftCode() + " (" + n + " slots)");
                        } else {
                            rosterDao.deleteAllEntries(conn, d.getRosterId()); // not started yet
                            emptied.add(d.getWorkDate() + " " + d.getShiftCode());
                        }
                    }
                    parts.add("roster together with line " + with.getLineCode() + " (one roster)"
                            + (merged.isEmpty() ? "" : "; people on its own roster of the shift running now "
                            + "moved to the group roster: " + String.join(", ", merged))
                            + (emptied.isEmpty() ? "" : "; people taken off its own rosters not started yet: "
                            + String.join(", ", emptied)));
                } else {
                    parts.add("has its own roster again");
                }
                String detail = "Line " + line.getLineCode() + ": " + String.join("; ", parts);
                dao.setCrewWith(conn, lineId, withLineId);
                auditDao.log(conn, actorId, null, "LINE_CREW", "LINE", lineId, detail);
                return true;
            }
        });
    }

    /**
     * Shared crews removed (owner, 2026-12-04: "getting hard to manage"): every line gets its
     * own roster again. For each line sharing a crew: shifts that have ended keep their shared
     * roster (the record); the shift running now and later ones are SPLIT: the people on this
     * line's sections (and its driver rows) move to the line's own roster of that date + shift
     * (made as a draft if needed; a "not running" one runs). Then the bundle is undone. Audited
     * LINE_CREW. Returns how many lines were un-bundled.
     */
    public int removeSharedCrews(final Long actorId, final com.ajinusa.aspire.model.ShiftMoment now)
            throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                com.ajinusa.aspire.dao.ShiftDao shiftDao = new com.ajinusa.aspire.dao.ShiftDao();
                java.time.LocalDateTime currentStart = now.getShift() == null
                        ? java.time.LocalDateTime.now(com.ajinusa.aspire.util.AppClock.INSTANCE)
                        : now.getWorkDate().atStartOfDay()
                                .plusMinutes(shiftDao.clock(conn, now.getShiftCode()).startOfDay());
                int undone = 0;
                for (Map.Entry<Long, Long> b : dao.crewWith(conn).entrySet()) {
                    long member = b.getKey();
                    LineRow line = required(dao.findLine(conn, member));
                    List<String> split = splitFromGroup(conn, actorId, member, b.getValue(), currentStart);
                    dao.setCrewWith(conn, member, null);
                    auditDao.log(conn, actorId, null, "LINE_CREW", "LINE", member, "Line " + line.getLineCode()
                            + ": has its own roster again; roster groups removed"
                            + (split.isEmpty() ? "" : "; people of its sections moved back from the group roster: "
                            + String.join(", ", split)));
                    undone++;
                }
                return undone;
            }
        });
    }

    /**
     * A main line leaves its roster group: for the shift running now and later ones, the people
     * on its sections (and its sublines'), and its driver rows, move from the group's roster to
     * the line's own roster of that date + shift (made as a draft if needed; a "not running"
     * one runs). Shifts that have ended keep the group roster (the record). Returns what moved.
     */
    private List<String> splitFromGroup(Connection conn, Long actorId, long member, long lead,
                                        java.time.LocalDateTime currentStart) throws SQLException {
        com.ajinusa.aspire.dao.RosterDao rosterDao = new com.ajinusa.aspire.dao.RosterDao();
        com.ajinusa.aspire.dao.ShiftDao shiftDao = new com.ajinusa.aspire.dao.ShiftDao();
        com.ajinusa.aspire.dao.DriverDao driverDao = new com.ajinusa.aspire.dao.DriverDao();
        List<LineRow> all = dao.allLines(conn);
        // The member's sections: its own and its sublines'.
        Set<Long> family = new HashSet<Long>();
        family.add(member);
        boolean grew = true;
        while (grew) {
            grew = false;
            for (LineRow l : all) {
                if (l.getParentLineId() != null && family.contains(l.getParentLineId())
                        && family.add(l.getLineId())) {
                    grew = true;
                }
            }
        }
        List<Long> sectionIds = new ArrayList<Long>();
        for (Long l : family) {
            for (SectionRow s : dao.sectionsOfLine(conn, l)) {
                sectionIds.add(s.getSectionId());
            }
        }
        List<String> split = new ArrayList<String>();
        for (com.ajinusa.aspire.model.RosterDay d : rosterDao.rostersWithPeople(conn, lead)) {
            java.time.LocalDateTime start = d.getWorkDate().atStartOfDay()
                    .plusMinutes(shiftDao.clock(conn, d.getShiftCode()).startOfDay());
            if (start.isBefore(currentStart)) {
                continue; // a shift that has ended: the group roster is the record
            }
            com.ajinusa.aspire.model.RosterDay own = rosterDao.find(conn, d.getWorkDate(), d.getShiftCode(), member);
            if (own == null) {
                rosterDao.insertDay(conn, d.getWorkDate(), d.getShiftCode(), member, actorId, auditDao.now());
                own = rosterDao.find(conn, d.getWorkDate(), d.getShiftCode(), member);
            } else if (own.isNotRunning()) {
                rosterDao.setStatus(conn, own.getRosterId(), "NOT_RUN", "DRAFT");
            }
            int n = rosterDao.moveEntriesOfSections(conn, d.getRosterId(), own.getRosterId(), sectionIds);
            int drivers = driverDao.moveRows(conn, d.getRosterId(), own.getRosterId(), member);
            rosterDao.deleteAllPlans(conn, d.getRosterId());
            split.add(d.getWorkDate() + " " + d.getShiftCode() + " (" + n + " slots, " + drivers
                    + " driver rows)");
        }
        return split;
    }

    /** main line_id -> the main line it shares its crew with (Phase 7). */    public Map<Long, Long> crewWith() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.crewWith(conn);
        }
    }

    /** Every model in use on any line, for the "Edit line" list (owner, 2026-12-02). */
    public List<String> allModels() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.allModels(conn);
        }
    }

    // ================================================================ adding and renaming (owner, 2026-12-02)

    /** Longest section or station name (column size). */
    public static final int MAX_NAME = 100;

    /** A name typed on screen: trimmed, inner spaces squeezed, required, at most MAX_NAME. */
    static String cleanName(String text) {
        String t = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (t.isEmpty()) {
            throw new UserException("structure.nameRequired");
        }
        if (t.length() > MAX_NAME) {
            throw new UserException("structure.nameTooLong", MAX_NAME);
        }
        return t;
    }

    /**
     * Adds a line (ADMIN, "+ Add line" on the structure screen; owner, 2026-12-05). A main
     * line (parentLineId null) may get an area, models and part type; a subline (any active
     * line above it) takes those from its main line, so they are ignored for it. Its code (the
     * import key, never shown) is made up: "LINE-1", "LINE-2"... the first one free plant-wide.
     * Line names are unique plant-wide (ignoring case). Starts active, with no sections.
     * Audited LINE_ADD. Returns the new line_id.
     */
    public long createLine(final long actorId, String nameText, final Long parentLineId, final Long areaId,
                           String modelsText, String partTypeText) throws SQLException {
        final String name = cleanName(nameText);
        final List<String> models = LineLabels.parseModels(modelsText);
        final String partType = LineLabels.clean(partTypeText);
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                List<LineRow> all = dao.allLines(conn);
                for (LineRow l : all) {
                    if (l.getName().equalsIgnoreCase(name)) {
                        throw new UserException("structure.lineNameTaken", name);
                    }
                }
                LineRow parent = null;
                if (parentLineId != null) {
                    parent = dao.findLine(conn, parentLineId);
                    if (parent == null || !parent.isActive()) {
                        throw new UserException("error.invalidInput");
                    }
                } else {
                    if (LineLabels.modelsProblem(models) != null) {
                        throw new UserException("structure.modelsInvalid", LineLabels.MAX_LENGTH);
                    }
                    if (partType != null && partType.length() > LineLabels.MAX_LENGTH) {
                        throw new UserException("structure.partTypeInvalid", LineLabels.MAX_LENGTH);
                    }
                }
                com.ajinusa.aspire.dao.AreaDao areas = new com.ajinusa.aspire.dao.AreaDao();
                com.ajinusa.aspire.model.AreaRow area = areaId == null ? null : areas.find(conn, areaId);
                if (areaId != null && (area == null || !area.isActive())) {
                    throw new UserException("error.invalidInput");
                }
                String code = null;
                for (int n = 1; code == null; n++) {
                    if (dao.findLineByCode(conn, "LINE-" + n) == null) {
                        code = "LINE-" + n;
                    }
                }
                long id = dao.insertLine(conn, code, name);
                List<String> details = new ArrayList<String>();
                if (parent != null) {
                    dao.updateLineParent(conn, id, parent.getLineId());
                    details.add("subline of " + parent.getLineCode());
                } else {
                    if (!models.isEmpty()) {
                        dao.replaceModels(conn, id, models);
                        details.add("models " + String.join(" / ", models));
                    }
                    if (partType != null) {
                        dao.updatePartType(conn, id, partType);
                        details.add("part type " + partType);
                    }
                }
                if (area != null) {
                    areas.setLineArea(conn, id, area.getAreaId());
                    details.add("area " + area.getName());
                }
                auditDao.log(conn, actorId, null, "LINE_ADD", "LINE", id, "Line " + code + " \"" + name
                        + "\" added on screen" + (details.isEmpty() ? "" : ": " + String.join("; ", details)));
                return id;
            }
        });
    }

    /**
     * Adds a section to a line (ADMIN, on the line page). Its code (the import key, never
     * shown) is made up: "SEC-1", "SEC-2"... the first one free on this line. The name must
     * not be used by another section of the line (ignoring case). Minimum qualified starts
     * at the default (3). Returns the new section_id.
     */
    public long createSection(final long actorId, final long lineId, String nameText) throws SQLException {
        final String name = cleanName(nameText);
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                LineRow line = required(dao.findLine(conn, lineId));
                for (SectionRow s : dao.sectionsOfLine(conn, lineId)) {
                    if (s.getName().equalsIgnoreCase(name)) {
                        throw new UserException("structure.sectionNameTaken", name);
                    }
                }
                String code = null;
                for (int n = 1; code == null; n++) {
                    if (dao.findSectionByCode(conn, lineId, "SEC-" + n) == null) {
                        code = "SEC-" + n;
                    }
                }
                long id = dao.insertSection(conn, lineId, code, name);
                auditDao.log(conn, actorId, null, "SECTION_ADD", "SECTION", id,
                        "Section " + code + " \"" + name + "\" added to line " + line.getLineCode() + " on screen");
                return id;
            }
        });
    }

    /**
     * Adds a station to a section (ADMIN, on the section page). Code made up like sections
     * ("ST-1", "ST-2"...); the name must not be used by another station of the section.
     * Starts active and not critical. Returns the new station_id.
     */
    public long createStation(final long actorId, final long sectionId, String nameText) throws SQLException {
        final String name = cleanName(nameText);
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                SectionRow section = required(dao.findSection(conn, sectionId));
                for (StationRow st : dao.stationsOfSection(conn, sectionId)) {
                    if (st.getName().equalsIgnoreCase(name)) {
                        throw new UserException("structure.stationNameTaken", name);
                    }
                }
                String code = null;
                for (int n = 1; code == null; n++) {
                    if (dao.findStationByCode(conn, sectionId, "ST-" + n) == null) {
                        code = "ST-" + n;
                    }
                }
                long id = dao.insertStation(conn, sectionId, code, name);
                auditDao.log(conn, actorId, null, "STATION_ADD", "STATION", id,
                        "Station " + code + " \"" + name + "\" added to section " + section.getSectionCode() + " on screen");
                return id;
            }
        });
    }

    private static boolean same(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    private static String dash(String s) {
        return s == null || s.isEmpty() ? "-" : s;
    }

    /**
     * Saves a section's minimum qualified per shift (text from the form, must be a
     * whole number 0-999) and active flag. (A section is critical when one of its
     * stations is: see setStationCritical.)
     */
    public boolean updateSection(final long actorId, final long sectionId, String minQualifiedText,
                                 final boolean active) throws SQLException {
        return updateSection(actorId, sectionId, null, minQualifiedText, active);
    }

    /** As above, and the section's name (null = unchanged; owner, 2026-12-02: names editable). */
    public boolean updateSection(final long actorId, final long sectionId, String nameText, String minQualifiedText,
                                 final boolean active) throws SQLException {
        return updateSection(actorId, sectionId, nameText, minQualifiedText, active, null);
    }

    /**
     * As above, and "Optional" (owner, 2026-12-04; null = unchanged): an optional section may be
     * left empty on a roster. A critical section cannot be optional (structure.optionalCritical).
     */
    public boolean updateSection(final long actorId, final long sectionId, String nameText, String minQualifiedText,
                                 final boolean active, final Boolean optional) throws SQLException {
        final int minQualified = parseMinQualified(minQualifiedText);
        final String name = nameText == null ? null : cleanName(nameText);
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                SectionRow s = required(dao.findSection(conn, sectionId));
                List<String> changes = new ArrayList<String>();
                if (name != null && !name.equals(s.getName())) {
                    for (SectionRow other : dao.sectionsOfLine(conn, s.getLineId())) {
                        if (other.getSectionId() != sectionId && other.getName().equalsIgnoreCase(name)) {
                            throw new UserException("structure.sectionNameTaken", name);
                        }
                    }
                    dao.updateSectionName(conn, sectionId, name);
                    changes.add("name \"" + s.getName() + "\" -> \"" + name + "\"");
                }
                if (s.getMinQualified() != minQualified) {
                    changes.add("min qualified " + s.getMinQualified() + " -> " + minQualified);
                }
                if (s.isActive() != active) {
                    changes.add("active " + yn(s.isActive()) + " -> " + yn(active));
                }
                if (optional != null && optional != s.isOptional()) {
                    if (optional && s.isCritical()) {
                        throw new UserException("structure.optionalCritical");
                    }
                    dao.updateSectionOptional(conn, sectionId, optional);
                    changes.add("optional " + yn(s.isOptional()) + " -> " + yn(optional));
                }
                if (!changes.isEmpty()) {
                    dao.updateSectionSettings(conn, sectionId, minQualified, active);
                    auditDao.log(conn, actorId, null, "SECTION_UPDATE", "SECTION", sectionId,
                            "Section " + s.getSectionCode() + ": " + String.join("; ", changes));
                }
                return !changes.isEmpty();
            }
        });
    }

    /**
     * "+ Add second person" / "Remove second person" (owner, 2026-12-03): how many people a
     * roster may place on the section at the same time, 1 or 2. Going forward only: people
     * already on rosters stay.
     *
     * @return false if it already was that (nothing changed)
     */
    public boolean setSectionMaxPeople(final long actorId, final long sectionId, final int maxPeople)
            throws SQLException {
        if (maxPeople != 1 && maxPeople != 2) {
            throw new UserException("error.invalidInput");
        }
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                SectionRow s = required(dao.findSection(conn, sectionId));
                if (s.getMaxPeople() == maxPeople) {
                    return false;
                }
                dao.updateSectionMaxPeople(conn, sectionId, maxPeople);
                auditDao.log(conn, actorId, null, "SECTION_UPDATE", "SECTION", sectionId,
                        "Section " + s.getSectionCode() + ": people at a time " + s.getMaxPeople() + " -> " + maxPeople);
                return true;
            }
        });
    }

    public void setStationActive(final long actorId, final long stationId, final boolean active)
            throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                StationRow st = required(dao.findStation(conn, stationId));
                if (st.isActive() != active) {
                    dao.updateStationActive(conn, stationId, active);
                    auditDao.log(conn, actorId, null, "STATION_UPDATE", "STATION", stationId,
                            "Station " + st.getStationCode() + ": active " + yn(st.isActive()) + " -> " + yn(active));
                }
                return null;
            }
        });
    }

    /**
     * An optional section must not become critical (owner, 2026-12-04): a station save that
     * would make it so is refused (the whole save is undone). Untick "Optional" first.
     */
    private void notOptionalAndCritical(Connection conn, long sectionId) throws SQLException {
        SectionRow after = dao.findSection(conn, sectionId);
        if (after != null && after.isOptional() && after.isCritical()) {
            throw new UserException("structure.optionalNoCritical");
        }
    }

    /** Longest station descriptor. */
    public static final int MAX_DESCRIPTOR = 200;

    /**
     * Saves what ADMIN sets on one station (owner, 2026-12-01): critical, "is buffing
     * station?", "is welding/inspecting station?", "is taping/inspection/grinding
     * station?" and a descriptor. Each, on an active station, tags the whole section.
     *
     * Critical rules (owner, 2026-12-01):
     *  - a buffing, welding/inspecting or taping/inspection/grinding station is ALWAYS
     *    critical (whatever was sent);
     *  - any other station marked critical needs a reason (structure.criticalReasonRequired);
     *  - not critical, or critical because of its kind of work: no reason is kept.
     * Returns false if nothing changed (the screen then says so).
     */
    public boolean saveStation(final long actorId, final long stationId, final boolean criticalTicked,
                               final boolean buffing, final boolean welding, final boolean taping,
                               final String criticalReasonText, final String descriptorText) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                StationRow st = required(dao.findStation(conn, stationId));
                boolean changed = saveOne(conn, actorId, st, new StationEdit(criticalTicked, buffing, welding, taping,
                        st.isCo2(), st.isActive(), criticalReasonText, descriptorText), false);
                notOptionalAndCritical(conn, st.getSectionId());
                return changed;
            }
        });
    }

    /** What the section page sends for one station. */
    public static final class StationEdit {
        final boolean critical;
        final boolean buffing;
        final boolean welding;
        final boolean taping;
        final boolean co2;
        final boolean active;
        final String criticalReason;
        final String descriptor;
        /** New name, or null = unchanged (owner, 2026-12-02: station names editable). */
        final String name;

        public StationEdit(boolean critical, boolean buffing, boolean welding, boolean taping, boolean co2,
                           boolean active, String criticalReason, String descriptor) {
            this(null, critical, buffing, welding, taping, co2, active, criticalReason, descriptor);
        }

        public StationEdit(String name, boolean critical, boolean buffing, boolean welding, boolean taping,
                           boolean co2, boolean active, String criticalReason, String descriptor) {
            this.name = name;
            this.critical = critical;
            this.buffing = buffing;
            this.welding = welding;
            this.taping = taping;
            this.co2 = co2;
            this.active = active;
            this.criticalReason = criticalReason;
            this.descriptor = descriptor;
        }
    }

    /**
     * The section page's ONE Save (owner, 2026-12-01): every station of the section at
     * once (critical + reason, kinds of work, descriptor, active), all or nothing. A
     * problem names the station. Returns how many stations changed (0 = nothing to save).
     */
    public int saveStations(final long actorId, final long sectionId, final Map<Long, StationEdit> edits)
            throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                required(dao.findSection(conn, sectionId));
                int changed = 0;
                for (StationRow st : dao.stationsOfSection(conn, sectionId)) {
                    StationEdit e = edits.get(st.getStationId());
                    if (e != null && saveOne(conn, actorId, st, e, true)) {
                        changed++;
                    }
                }
                notOptionalAndCritical(conn, sectionId);
                return changed;
            }
        });
    }

    /**
     * Applies one station's settings (the critical rules above). namedProblems: problems
     * name the station (several stations on one page).
     */
    private boolean saveOne(Connection conn, long actorId, StationRow st, StationEdit e, boolean namedProblems)
            throws SQLException {
        final boolean buffing = e.buffing;
        final boolean welding = e.welding;
        final boolean taping = e.taping;
        String descriptor;
        String reason;
        try {
            descriptor = shortText(e.descriptor, "structure.descriptorTooLong");
            reason = shortText(e.criticalReason, "structure.criticalReasonTooLong");
        } catch (UserException tooLong) {
            if (namedProblems) {
                throw new UserException("structure.textTooLongAt", st.getName(), MAX_DESCRIPTOR);
            }
            throw tooLong;
        }
        final boolean co2 = e.co2;
        // Any of the four kinds of work makes the station critical (owner, 2026-12-01).
        final boolean critical = e.critical || buffing || welding || taping || co2;
        final boolean reasonNeeded = critical && !buffing && !welding && !taping && !co2;
        if (reasonNeeded && reason == null) {
            throw namedProblems ? new UserException("structure.criticalReasonRequiredAt", st.getName())
                    : new UserException("structure.criticalReasonRequired");
        }
        final String criticalReason = reasonNeeded ? reason : null;
        final long stationId = st.getStationId();
        List<String> changes = new ArrayList<String>();
        boolean renamed = false;
        if (e.name != null) {
            String name;
            try {
                name = cleanName(e.name);
            } catch (UserException bad) {
                if (namedProblems) {
                    throw new UserException("structure.stationNameBadAt", st.getName(), MAX_NAME);
                }
                throw bad;
            }
            if (!name.equals(st.getName())) {
                for (StationRow other : dao.stationsOfSection(conn, st.getSectionId())) {
                    if (other.getStationId() != stationId && other.getName().equalsIgnoreCase(name)) {
                        throw new UserException("structure.stationNameTaken", name);
                    }
                }
                dao.updateStationName(conn, stationId, name);
                changes.add("name \"" + st.getName() + "\" -> \"" + name + "\"");
                renamed = true;
            }
        }
        if (st.isActive() != e.active) {
            changes.add("active " + yn(st.isActive()) + " -> " + yn(e.active));
            dao.updateStationActive(conn, stationId, e.active);
        }
        if (st.isCritical() != critical) {
            changes.add("critical " + yn(st.isCritical()) + " -> " + yn(critical));
        }
        if (!java.util.Objects.equals(st.getCriticalReason(), criticalReason)) {
            changes.add("critical reason \"" + dash(st.getCriticalReason()) + "\" -> \"" + dash(criticalReason) + "\"");
        }
        if (st.isBuffing() != buffing) {
            changes.add("buffing " + yn(st.isBuffing()) + " -> " + yn(buffing));
        }
        if (st.isWelding() != welding) {
            changes.add("welding/inspecting " + yn(st.isWelding()) + " -> " + yn(welding));
        }
        if (st.isTaping() != taping) {
            changes.add("taping/inspection/grinding " + yn(st.isTaping()) + " -> " + yn(taping));
        }
        if (st.isCo2() != co2) {
            changes.add("CO2 weld inspection " + yn(st.isCo2()) + " -> " + yn(co2));
        }
        if (!java.util.Objects.equals(st.getDescriptor(), descriptor)) {
            changes.add("descriptor \"" + dash(st.getDescriptor()) + "\" -> \"" + dash(descriptor) + "\"");
        }
        if (changes.isEmpty()) {
            return false;
        }
        if (!renamed || changes.size() > 1) {
            dao.updateStationDetails(conn, stationId, critical, criticalReason, buffing, welding, taping, co2, descriptor);
        }
        auditDao.log(conn, actorId, null, "STATION_UPDATE", "STATION", stationId,
                "Station " + st.getStationCode() + ": " + String.join("; ", changes));
        return true;
    }

    /** Trimmed text (inner spaces squeezed) of at most MAX_DESCRIPTOR characters; null if blank. */
    private static String shortText(String text, String tooLongKey) {
        String t = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (t.length() > MAX_DESCRIPTOR) {
            throw new UserException(tooLongKey, MAX_DESCRIPTOR);
        }
        return t.isEmpty() ? null : t;
    }

    static int parseMinQualified(String text) {
        try {
            int n = Integer.parseInt(text == null ? "" : text.trim());
            if (n >= 0 && n <= MAX_MIN_QUALIFIED) {
                return n;
            }
        } catch (NumberFormatException e) {
            // fall through to the message below
        }
        throw new UserException("structure.minQualifiedInvalid", MAX_MIN_QUALIFIED);
    }

    private static <T> T required(T row) {
        if (row == null) {
            throw new UserException("error.notFound.text");
        }
        return row;
    }

    private static String yn(boolean b) {
        return b ? "Y" : "N";
    }
}
