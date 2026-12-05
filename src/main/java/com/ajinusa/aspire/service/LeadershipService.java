package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.LeaderDao;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.LineLeaders;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.util.UserException;

/**
 * Management matrix (ADMIN): which TL manages each line and subline on each shift.
 *
 * A line's own TL for a shift must be an ACTIVE TL working that shift. A subline left
 * empty follows its parent line's TL; a main line left empty has nobody (its SV and
 * ADMIN can still act through other lines only). One TL per line per shift: choosing a
 * new one replaces the old one. A TL can manage many lines. Every change is audited.
 * (The same assignments can also be changed per TL on the Users screen.)
 */
public class LeadershipService {

    private final DataSource dataSource;
    private final AuditDao auditDao = new AuditDao();
    private final LeaderDao leaderDao = new LeaderDao();
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final StructureDao structureDao = new StructureDao();
    private final ShiftDao shiftDao = new ShiftDao();

    public LeadershipService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** One cell: a line on a shift. */
    public static final class Cell {
        private final String shift;
        private final LineLeaders.Leader own;
        private final LineLeaders.Leader effective;
        private final LineLeaders.Leader fromParent;
        private final LineLeaders.Supervisor supervisor;

        Cell(String shift, LineLeaders.Leader own, LineLeaders.Leader effective, LineLeaders.Leader fromParent,
             LineLeaders.Supervisor supervisor) {
            this.shift = shift;
            this.own = own;
            this.effective = effective;
            this.fromParent = fromParent;
            this.supervisor = supervisor;
        }

        /** The supervisor of the line's area on this shift (null = none; see Areas). */
        public LineLeaders.Supervisor getSupervisor() { return supervisor; }

        /** Sublines: who manages the parent line (what an empty cell means). */
        public LineLeaders.Leader getFromParent() { return fromParent; }

        public String getShift() { return shift; }
        /** The line's own TL (null = follows the parent line, or nobody for a main line). */
        public LineLeaders.Leader getOwn() { return own; }
        /** Who manages it in the end (own, else inherited; null = nobody). */
        public LineLeaders.Leader getEffective() { return effective; }
        public Long getOwnId() { return own == null ? null : own.getEmployeeId(); }
    }

    /** One row: a line (main or sub) with a cell per shift. */
    public static final class Row {
        private final LineRow line;
        private final List<Cell> cells;

        Row(LineRow line, List<Cell> cells) {
            this.line = line;
            this.cells = cells;
        }

        public LineRow getLine() { return line; }
        public List<Cell> getCells() { return cells; }
    }

    /** The whole matrix plus the TLs that can be chosen on each shift. */
    public static final class Matrix {
        private final List<ShiftOption> shifts;
        private final List<Row> rows;
        private final Map<String, List<UserRow>> leadersByShift;

        Matrix(List<ShiftOption> shifts, List<Row> rows, Map<String, List<UserRow>> leadersByShift) {
            this.shifts = shifts;
            this.rows = rows;
            this.leadersByShift = leadersByShift;
        }

        public List<ShiftOption> getShifts() { return shifts; }
        public List<Row> getRows() { return rows; }

        private List<String> models = new ArrayList<String>();
        private List<com.ajinusa.aspire.model.AreaRow> areas = new ArrayList<com.ajinusa.aspire.model.AreaRow>();
        /** Every model any line shows (filter choices, owner 2026-12-04). */
        public List<String> getModels() { return models; }
        /** Active areas (filter choices). */
        public List<com.ajinusa.aspire.model.AreaRow> getAreas() { return areas; }
        /** Active TLs per shift code (a TL manages lines on their own shift only). */
        public Map<String, List<UserRow>> getLeadersByShift() { return leadersByShift; }
    }

    public Matrix matrix() throws SQLException {
        return matrix(null, null);
    }

    /**
     * The matrix, only the lines of a model and/or an area (owner, 2026-12-04; same rules as
     * the structure screen: a subline shows its main line's models and follows its area when
     * left blank; the line above a matching subline is kept for context). Saving changes only
     * the cells shown, so hidden lines keep their leaders.
     *
     * @param model  a model, or null for all
     * @param areaId an area, StructureService.NO_AREA for lines in no area, or null for all
     */
    public Matrix matrix(String model, Long areaId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            List<ShiftOption> shifts = shiftDao.active(conn);
            LineLeaders leaders = leaderDao.load(conn);
            List<LineRow> all = structureDao.allLines(conn);
            Map<Long, Long> areaOf = new java.util.HashMap<Long, Long>();
            for (LineRow l : all) {
                Long a = leaders.area(l.getLineId());
                if (a != null) {
                    areaOf.put(l.getLineId(), a);
                }
            }
            java.util.Set<String> models = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
            for (LineRow l : StructureService.tree(all, null, null, null, true)) {
                if (l.isActive()) {
                    models.addAll(l.getShownModels());
                }
            }
            List<Row> rows = new ArrayList<Row>();
            for (LineRow line : StructureService.tree(all, model, null, "name", true, areaId, areaOf)) {
                if (!line.isActive()) {
                    continue;
                }
                List<Cell> cells = new ArrayList<Cell>();
                for (ShiftOption s : shifts) {
                    cells.add(new Cell(s.getCode(), leaders.own(line.getLineId(), s.getCode()),
                            leaders.effective(line.getLineId(), s.getCode()),
                            line.getParentLineId() == null ? null
                                    : leaders.effective(line.getParentLineId(), s.getCode()),
                            leaders.supervisor(line.getLineId(), s.getCode())));
                }
                rows.add(new Row(line, cells));
            }
            Map<String, List<UserRow>> byShift = new LinkedHashMap<String, List<UserRow>>();
            for (ShiftOption s : shifts) {
                byShift.put(s.getCode(), new ArrayList<UserRow>());
            }
            for (UserRow tl : employeeDao.activeTeamLeaders(conn)) {
                if (tl.getShiftCode() != null && byShift.containsKey(tl.getShiftCode())) {
                    byShift.get(tl.getShiftCode()).add(tl);
                }
            }
            Matrix m = new Matrix(shifts, rows, byShift);
            m.models.addAll(models);
            for (com.ajinusa.aspire.model.AreaRow a : new com.ajinusa.aspire.dao.AreaDao().all(conn)) {
                if (a.isActive()) {
                    m.areas.add(a);
                }
            }
            return m;
        }
    }

    /**
     * Saves the cells that changed. Key "lineId:shift" -> chosen TL's employee_id, or
     * null to leave the line without a TL of its own. Returns how many cells changed.
     * All or nothing.
     */
    public int save(final long actorId, final Map<String, Long> choices) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                LineLeaders leaders = leaderDao.load(conn);
                int changed = 0;
                for (Map.Entry<String, Long> c : choices.entrySet()) {
                    String[] key = c.getKey().split(":");
                    long lineId = Long.parseLong(key[0]);
                    String shift = key[1];
                    LineRow line = structureDao.findLine(conn, lineId);
                    if (line == null || !shiftDao.isActive(conn, shift)) {
                        throw new UserException("error.invalidInput");
                    }
                    LineLeaders.Leader current = leaders.own(lineId, shift);
                    Long now = current == null ? null : current.getEmployeeId();
                    Long wanted = c.getValue();
                    if (now == null ? wanted == null : now.equals(wanted)) {
                        continue;
                    }
                    String newText = "-";
                    if (wanted != null) {
                        UserRow tl = employeeDao.findUser(conn, wanted);
                        if (tl == null || !tl.isTl() || !tl.isActive() || !shift.equals(tl.getShiftCode())) {
                            throw new UserException("leaders.badChoice", line.getName(), shift);
                        }
                        newText = tl.getAssociateId();
                    }
                    if (current != null) {
                        leaderDao.remove(conn, current.getEmployeeId(), lineId);
                    }
                    if (wanted != null) {
                        leaderDao.add(conn, wanted, lineId);
                    }
                    auditDao.log(conn, actorId, null, "LEADER_UPDATE", "LINE", lineId, "Line " + line.getLineCode()
                            + " shift " + shift + ": TL " + (current == null ? "-" : current.getAssociateId()) + " -> "
                            + newText);
                    changed++;
                }
                return changed;
            }
        });
    }
}
