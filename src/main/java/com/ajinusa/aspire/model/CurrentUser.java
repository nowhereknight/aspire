package com.ajinusa.aspire.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * The signed-in person, re-read from the database on every request by
 * AuthFilter (the session only keeps the employee_id). Never built from
 * anything the browser sends.
 *
 * Line scope (TL and SV only; empty for everyone else):
 *  - a TL leads their lines on their own shift;
 *  - an SV leads every line + shift of the TLs who report to them.
 * Each entry is "line X on shift Y". The same line can appear with two
 * shifts for an SV whose TLs cover both shifts of that line.
 */
public final class CurrentUser {

    private final long employeeId;
    private final String associateId;
    private final String firstName;
    private final String lastName;
    private final String role;
    /** line_id -> shift codes led on that line. */
    private final Map<Long, Set<String>> scope;

    public CurrentUser(long employeeId, String associateId, String firstName, String lastName,
                       String role, Map<Long, Set<String>> scope) {
        this.employeeId = employeeId;
        this.associateId = associateId;
        this.firstName = firstName;
        this.lastName = lastName;
        this.role = role;
        Map<Long, Set<String>> copy = new LinkedHashMap<Long, Set<String>>();
        for (Map.Entry<Long, Set<String>> e : scope.entrySet()) {
            copy.put(e.getKey(), Collections.unmodifiableSet(new LinkedHashSet<String>(e.getValue())));
        }
        this.scope = Collections.unmodifiableMap(copy);
    }

    public long getEmployeeId() { return employeeId; }
    public String getAssociateId() { return associateId; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getRole() { return role; }

    /** Lines this TL/SV leads on at least one shift (empty for other roles). */
    public Set<Long> getLineIds() { return scope.keySet(); }

    /** True if this TL/SV leads the line on that shift (rosters use this). */
    public boolean leads(long lineId, String shiftCode) {
        Set<String> shifts = scope.get(lineId);
        return shifts != null && shiftCode != null && shifts.contains(shiftCode);
    }

    /** True if both lead at least one same line on the same shift (due-diligence report, Phase 9). */
    public boolean sharesScope(CurrentUser other) {
        for (Map.Entry<Long, Set<String>> e : scope.entrySet()) {
            for (String shift : e.getValue()) {
                if (other.leads(e.getKey(), shift)) {
                    return true;
                }
            }
        }
        return false;
    }
    /** True if this TL/SV leads the line on any shift. */
    public boolean leadsLine(long lineId) {
        return scope.containsKey(lineId);
    }

    /**
     * Certifications: may this TL/SV act for a worker on a section of this line?
     * Only the TL/SV of the worker's own shift on that line (owner's decision
     * 2026-11-24). A worker with no shift on record: either shift's TL/SV.
     */
    public boolean coversWorker(long lineId, String workerShiftCode) {
        return workerShiftCode == null ? leadsLine(lineId) : leads(lineId, workerShiftCode);
    }

    public String getDisplayName() {
        return firstName + " " + lastName;
    }

    public boolean isAdmin() { return Role.ADMIN.equals(role); }
    public boolean isQuality() { return Role.QUALITY.equals(role); }
    public boolean isSv() { return Role.SV.equals(role); }
    public boolean isTl() { return Role.TL.equals(role); }
    public boolean isHr() { return Role.HR.equals(role); }
    public boolean isTraining() { return Role.TRAINING.equals(role); }
}
