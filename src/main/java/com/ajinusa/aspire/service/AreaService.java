package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AreaDao;
import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.LeaderDao;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.AreaRow;
import com.ajinusa.aspire.model.LineLeaders;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.util.Texts;
import com.ajinusa.aspire.util.UserException;

/**
 * Areas screen (ADMIN; owner, 2026-11-30): groups of lines by physical location, each
 * with a supervisor per shift. A supervisor manages the lines in their areas.
 *
 * Rules:
 *  - Area names are required and unique (ignoring case).
 *  - An area's supervisor for a shift must be an ACTIVE SV working that shift. An earlier
 *    choice who has since left is kept until ADMIN picks someone else (so saving other
 *    changes still works), and is flagged.
 *  - Any line or subline can be put in an area. A subline left without one follows the
 *    line above it; a main line left without one has no supervisor (flagged).
 *  - An area with lines cannot be made inactive; making it inactive clears its supervisors.
 * Every change is audited.
 */
public class AreaService {

    private final DataSource dataSource;
    private final AuditDao auditDao = new AuditDao();
    private final AreaDao areaDao = new AreaDao();
    private final LeaderDao leaderDao = new LeaderDao();
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final StructureDao structureDao = new StructureDao();
    private final ShiftDao shiftDao = new ShiftDao();

    public AreaService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // ================================================================ reading

    /** One area with its supervisor per shift (in shift order; null = nobody). */
    public static final class AreaView {
        private final AreaRow area;
        private final List<LineLeaders.Supervisor> supervisors;

        AreaView(AreaRow area, List<LineLeaders.Supervisor> supervisors) {
            this.area = area;
            this.supervisors = supervisors;
        }

        public AreaRow getArea() { return area; }
        public List<LineLeaders.Supervisor> getSupervisors() { return supervisors; }
    }

    /** One line with its own area, the area it is in, and the supervisor per shift. */
    public static final class LineView {
        private final LineRow line;
        private final AreaRow ownArea;
        private final AreaRow area;
        private final AreaRow parentArea;
        private final List<LineLeaders.Supervisor> supervisors;

        LineView(LineRow line, AreaRow ownArea, AreaRow area, AreaRow parentArea,
                 List<LineLeaders.Supervisor> supervisors) {
            this.line = line;
            this.ownArea = ownArea;
            this.area = area;
            this.parentArea = parentArea;
            this.supervisors = supervisors;
        }

        public LineRow getLine() { return line; }
        /** The area chosen for this line itself (null = follows the line above / none). */
        public AreaRow getOwnArea() { return ownArea; }
        public Long getOwnAreaId() { return ownArea == null ? null : ownArea.getAreaId(); }
        /** The area the line is in, own or followed (null = none). */
        public AreaRow getArea() { return area; }
        /** Sublines: the area of the line above (what "same as the line above" means). */
        public AreaRow getParentArea() { return parentArea; }
        /** Supervisor per shift, in shift order (null = nobody). */
        public List<LineLeaders.Supervisor> getSupervisors() { return supervisors; }
    }

    /** Everything the Areas screen shows. */
    public static final class View {
        private final List<ShiftOption> shifts;
        private final List<AreaView> areas;
        private final List<AreaRow> activeAreas;
        private final List<LineView> lines;
        private final Map<String, List<UserRow>> supervisorsByShift;
        private final int linesWithoutArea;
        private final int missingSupervisors;

        View(List<ShiftOption> shifts, List<AreaView> areas, List<AreaRow> activeAreas, List<LineView> lines,
             Map<String, List<UserRow>> supervisorsByShift, int linesWithoutArea, int missingSupervisors) {
            this.shifts = shifts;
            this.areas = areas;
            this.activeAreas = activeAreas;
            this.lines = lines;
            this.supervisorsByShift = supervisorsByShift;
            this.linesWithoutArea = linesWithoutArea;
            this.missingSupervisors = missingSupervisors;
        }

        public List<ShiftOption> getShifts() { return shifts; }
        public List<AreaView> getAreas() { return areas; }
        /** Areas a line can be put in. */
        public List<AreaRow> getActiveAreas() { return activeAreas; }
        public List<LineView> getLines() { return lines; }
        /** Active SVs per shift code (the choices for an area's supervisor). */
        public Map<String, List<UserRow>> getSupervisorsByShift() { return supervisorsByShift; }
        /** Active lines in no area at all (nobody supervises them). */
        public int getLinesWithoutArea() { return linesWithoutArea; }
        /** Active area + shift pairs with no supervisor, or one who left. */
        public int getMissingSupervisors() { return missingSupervisors; }

        private final Map<String, Boolean> night = new LinkedHashMap<String, Boolean>();
        /** Shift code -> runs past midnight (moon icon in the headings; else sun). */
        public Map<String, Boolean> getNight() { return night; }
    }

    public View view() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            List<ShiftOption> shifts = shiftDao.active(conn);
            LineLeaders leaders = leaderDao.load(conn);
            Map<Long, AreaRow> byId = new LinkedHashMap<Long, AreaRow>();
            List<AreaView> areas = new ArrayList<AreaView>();
            List<AreaRow> active = new ArrayList<AreaRow>();
            int missing = 0;
            for (AreaRow a : areaDao.all(conn)) {
                byId.put(a.getAreaId(), a);
                List<LineLeaders.Supervisor> svs = new ArrayList<LineLeaders.Supervisor>();
                for (ShiftOption s : shifts) {
                    LineLeaders.Supervisor sv = leaders.areaSupervisor(a.getAreaId(), s.getCode());
                    svs.add(sv);
                    if (a.isActive() && (sv == null || !sv.isValid())) {
                        missing++;
                    }
                }
                areas.add(new AreaView(a, svs));
                if (a.isActive()) {
                    active.add(a);
                }
            }
            List<LineView> lines = new ArrayList<LineView>();
            int noArea = 0;
            for (LineRow line : StructureService.tree(structureDao.allLines(conn), null, null, "name", true)) {
                if (!line.isActive()) {
                    continue;
                }
                Long own = leaders.ownArea(line.getLineId());
                Long in = leaders.area(line.getLineId());
                Long above = line.getParentLineId() == null ? null : leaders.area(line.getParentLineId());
                List<LineLeaders.Supervisor> svs = new ArrayList<LineLeaders.Supervisor>();
                for (ShiftOption s : shifts) {
                    svs.add(leaders.supervisor(line.getLineId(), s.getCode()));
                }
                if (in == null) {
                    noArea++;
                }
                lines.add(new LineView(line, own == null ? null : byId.get(own), in == null ? null : byId.get(in),
                        above == null ? null : byId.get(above), svs));
            }
            Map<String, List<UserRow>> svByShift = new LinkedHashMap<String, List<UserRow>>();
            for (ShiftOption s : shifts) {
                svByShift.put(s.getCode(), new ArrayList<UserRow>());
            }
            for (UserRow sv : employeeDao.activeSupervisors(conn)) {
                if (sv.getShiftCode() != null && svByShift.containsKey(sv.getShiftCode())) {
                    svByShift.get(sv.getShiftCode()).add(sv);
                }
            }
            View v = new View(shifts, areas, active, lines, svByShift, noArea, missing);
            for (ShiftOption s : shifts) {
                com.ajinusa.aspire.util.ShiftClock clock = shiftDao.clock(conn, s.getCode());
                v.night.put(s.getCode(), clock != null && com.ajinusa.aspire.dao.PlanDao.isNight(clock));
            }
            return v;
        }
    }

    // ================================================================ changes

    /** Adds an area. Returns its id. */
    public long add(final long actorId, String nameText) throws SQLException {
        final String name = checkName(nameText);
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                if (areaDao.findByName(conn, name, -1) != null) {
                    throw new UserException("areas.nameTaken", name);
                }
                long id = areaDao.insert(conn, name);
                auditDao.log(conn, actorId, null, "AREA_ADD", "AREA", id, "Area added: " + name);
                return id;
            }
        });
    }

    /** What the areas form sends for one area. */
    public static final class AreaEdit {
        final String name;
        final boolean active;
        /** shift code -> chosen SV (null = nobody) */
        final Map<String, Long> supervisors;

        public AreaEdit(String name, boolean active, Map<String, Long> supervisors) {
            this.name = name;
            this.active = active;
            this.supervisors = supervisors;
        }
    }

    /**
     * Saves names, active and supervisors of the areas on the form (area_id -> edit).
     * All or nothing. Returns how many things changed.
     */
    public int saveAreas(final long actorId, final Map<Long, AreaEdit> edits) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                LineLeaders leaders = leaderDao.load(conn);
                int changed = 0;
                for (Map.Entry<Long, AreaEdit> e : edits.entrySet()) {
                    AreaRow a = areaDao.find(conn, e.getKey());
                    if (a == null) {
                        throw new UserException("error.invalidInput");
                    }
                    AreaEdit edit = e.getValue();
                    String name = checkName(edit.name);
                    if (!name.equals(a.getName()) || edit.active != a.isActive()) {
                        if (areaDao.findByName(conn, name, a.getAreaId()) != null) {
                            throw new UserException("areas.nameTaken", name);
                        }
                        if (!edit.active && a.isActive() && a.getLineCount() > 0) {
                            throw new UserException("areas.stillHasLines", a.getName(), a.getLineCount());
                        }
                        areaDao.update(conn, a.getAreaId(), name, edit.active);
                        auditDao.log(conn, actorId, null, "AREA_UPDATE", "AREA", a.getAreaId(), "Area " + a.getName()
                                + (name.equals(a.getName()) ? "" : ": renamed to " + name)
                                + (edit.active == a.isActive() ? "" : edit.active ? ": active again" : ": made inactive"));
                        changed++;
                    }
                    for (ShiftOption s : shiftDao.active(conn)) {
                        LineLeaders.Supervisor current = leaders.areaSupervisor(a.getAreaId(), s.getCode());
                        Long now = current == null ? null : current.getEmployeeId();
                        Long wanted = edit.active ? edit.supervisors.get(s.getCode()) : null;
                        if (now == null ? wanted == null : now.equals(wanted)) {
                            continue;
                        }
                        String newText = "-";
                        if (wanted != null) {
                            UserRow sv = employeeDao.findUser(conn, wanted);
                            if (sv == null || !sv.isSv() || !sv.isActive() || !s.getCode().equals(sv.getShiftCode())) {
                                throw new UserException("areas.badSupervisor", name, s.getCode());
                            }
                            newText = sv.getAssociateId();
                        }
                        areaDao.setSupervisor(conn, a.getAreaId(), s.getCode(), wanted);
                        auditDao.log(conn, actorId, null, "AREA_SUPERVISOR", "AREA", a.getAreaId(), "Area " + name
                                + " shift " + s.getCode() + ": SV " + (current == null ? "-" : current.getAssociateId())
                                + " -> " + newText);
                        changed++;
                    }
                }
                return changed;
            }
        });
    }

    /**
     * Puts lines in areas (line_id -> area_id, null = none / follows the line above).
     * All or nothing. Returns how many lines changed.
     */
    public int saveLines(final long actorId, final Map<Long, Long> choices) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                LineLeaders leaders = leaderDao.load(conn);
                int changed = 0;
                for (Map.Entry<Long, Long> c : choices.entrySet()) {
                    LineRow line = structureDao.findLine(conn, c.getKey());
                    if (line == null) {
                        throw new UserException("error.invalidInput");
                    }
                    Long now = leaders.ownArea(line.getLineId());
                    Long wanted = c.getValue();
                    if (now == null ? wanted == null : now.equals(wanted)) {
                        continue;
                    }
                    String newText = "-";
                    if (wanted != null) {
                        AreaRow a = areaDao.find(conn, wanted);
                        if (a == null || !a.isActive()) {
                            throw new UserException("error.invalidInput");
                        }
                        newText = a.getName();
                    }
                    String oldText = "-";
                    if (now != null) {
                        AreaRow old = areaDao.find(conn, now);
                        oldText = old == null ? "-" : old.getName();
                    }
                    areaDao.setLineArea(conn, line.getLineId(), wanted);
                    auditDao.log(conn, actorId, null, "LINE_AREA", "LINE", line.getLineId(),
                            "Line " + line.getLineCode() + ": area " + oldText + " -> " + newText);
                    changed++;
                }
                return changed;
            }
        });
    }

    private static String checkName(String text) {
        String name = Texts.clean(text);
        if (name == null) {
            throw new UserException("areas.nameRequired");
        }
        if (name.length() > 80) {
            throw new UserException("error.invalidInput");
        }
        return name;
    }
}
