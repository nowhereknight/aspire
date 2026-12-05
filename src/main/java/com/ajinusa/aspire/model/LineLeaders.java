package com.ajinusa.aspire.model;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who manages each line on each shift.
 *
 * Team leaders (the management matrix): a line's OWN team leader for a shift = a TL
 * on that shift who has the line in leader_line. A line without its own TL for a
 * shift is managed by its parent line's TL (and so on up), so a subline can have a
 * different TL from its main line, or simply follow it.
 *
 * Supervisors (areas, owner 2026-11-30): a line is in its own area, else in the area
 * of the line above it (and so on up). The area's supervisor for a shift manages the
 * line on that shift. The TL's "reports to" no longer gives an SV any lines.
 */
public final class LineLeaders {

    /** The supervisor of one area on one shift (from area_supervisor). */
    public static final class Supervisor {
        private final long areaId;
        private final String shiftCode;
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final boolean valid;

        /** @param valid false if they left or are no longer an SV (ADMIN should pick another) */
        public Supervisor(long areaId, String shiftCode, long employeeId, String associateId, String name,
                          boolean valid) {
            this.areaId = areaId;
            this.shiftCode = shiftCode;
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.valid = valid;
        }

        public long getAreaId() { return areaId; }
        public String getShiftCode() { return shiftCode; }
        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        public boolean isValid() { return valid; }
    }

    /** One TL holding one line (from leader_line). */
    public static final class Leader {
        private final long lineId;
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final String shiftCode;
        private final boolean active;
        private final Long supervisorId;
        private final String supervisorName;

        public Leader(long lineId, long employeeId, String associateId, String name, String shiftCode, boolean active,
                      Long supervisorId, String supervisorName) {
            this.lineId = lineId;
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.shiftCode = shiftCode;
            this.active = active;
            this.supervisorId = supervisorId;
            this.supervisorName = supervisorName;
        }

        public long getLineId() { return lineId; }
        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        public String getShiftCode() { return shiftCode; }
        public boolean isActive() { return active; }
        public Long getSupervisorId() { return supervisorId; }
        public String getSupervisorName() { return supervisorName; }
    }

    private final Map<Long, Long> parentOf;
    private final Map<String, Leader> own = new HashMap<String, Leader>();
    private final Set<String> shifts = new LinkedHashSet<String>();
    private final Map<Long, Long> areaOf;
    private final Map<String, Supervisor> areaSupervisors = new HashMap<String, Supervisor>();

    /**
     * @param parentOf    line_id -> parent line_id (null for main lines)
     * @param leaders     every leader_line row of a TL with a shift; an ACTIVE TL wins over
     *                    a terminated one on the same line + shift
     * @param areaOf      line_id -> the line's own area_id (null = follows the line above)
     * @param supervisors every area_supervisor row
     */
    public LineLeaders(Map<Long, Long> parentOf, List<Leader> leaders, Map<Long, Long> areaOf,
                       List<Supervisor> supervisors) {
        this.parentOf = parentOf;
        this.areaOf = areaOf;
        for (Leader l : leaders) {
            String key = l.getLineId() + ":" + l.getShiftCode();
            Leader seen = own.get(key);
            if (seen == null || (!seen.isActive() && l.isActive())) {
                own.put(key, l);
            }
            shifts.add(l.getShiftCode());
        }
        for (Supervisor s : supervisors) {
            areaSupervisors.put(s.getAreaId() + ":" + s.getShiftCode(), s);
            shifts.add(s.getShiftCode());
        }
    }

    /** The area a line is in: its own, else the nearest line above with one (null = none). */
    public Long area(long lineId) {
        Long id = lineId;
        for (int steps = 0; id != null && steps <= parentOf.size(); steps++) {
            Long a = areaOf.get(id);
            if (a != null) {
                return a;
            }
            id = parentOf.get(id);
        }
        return null;
    }

    /** The line's own area (null = follows the line above, or none for a main line). */
    public Long ownArea(long lineId) {
        return areaOf.get(lineId);
    }

    /** The supervisor of an area on a shift (null = nobody picked). */
    public Supervisor areaSupervisor(long areaId, String shift) {
        return areaSupervisors.get(areaId + ":" + shift);
    }

    /** The supervisor managing a line on a shift: its area's supervisor (null = nobody). */
    public Supervisor supervisor(long lineId, String shift) {
        Long a = area(lineId);
        return a == null ? null : areaSupervisor(a, shift);
    }

    /** The line's own TL for the shift (null = follows its parent line). */
    public Leader own(long lineId, String shift) {
        return own.get(lineId + ":" + shift);
    }

    /** Who manages the line on the shift: its own TL, else the nearest line above with one (null = nobody). */
    public Leader effective(long lineId, String shift) {
        Long id = lineId;
        for (int steps = 0; id != null && steps <= parentOf.size(); steps++) {
            Leader l = own(id, shift);
            if (l != null) {
                return l;
            }
            id = parentOf.get(id);
        }
        return null;
    }

    /**
     * Line scope of one TL or SV: line_id -> shifts they manage it on.
     * TL = lines whose team leader is them; SV = lines in the areas they supervise.
     */
    public Map<Long, Set<String>> scopeOf(long employeeId, boolean supervisor) {
        Map<Long, Set<String>> out = new java.util.LinkedHashMap<Long, Set<String>>();
        for (Long lineId : parentOf.keySet()) {
            for (String shift : shifts) {
                boolean mine;
                if (supervisor) {
                    Supervisor s = supervisor(lineId, shift);
                    // Only while they are still a valid SV of that shift (see LeaderDao).
                    mine = s != null && s.isValid() && s.getEmployeeId() == employeeId;
                } else {
                    Leader l = effective(lineId, shift);
                    mine = l != null && l.getEmployeeId() == employeeId;
                }
                if (mine) {
                    out.computeIfAbsent(lineId, k -> new LinkedHashSet<String>()).add(shift);
                }
            }
        }
        return out;
    }
}
