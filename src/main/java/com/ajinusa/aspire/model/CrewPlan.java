package com.ajinusa.aspire.model;

/**
 * Shared crews (owner, 2026-12-03): one person's place (section) on one line of a shared
 * roster, planned ahead. "Switch crew to <line>" moves everyone to their place on it.
 */
public final class CrewPlan {

    private final long planId;
    private final long lineId;
    private final long employeeId;
    private final String associateId;
    private final String name;
    private final long sectionId;

    public CrewPlan(long planId, long lineId, long employeeId, String associateId, String name, long sectionId) {
        this.planId = planId;
        this.lineId = lineId;
        this.employeeId = employeeId;
        this.associateId = associateId;
        this.name = name;
        this.sectionId = sectionId;
    }

    public long getPlanId() { return planId; }
    /** The main line (tab) this place is on. */
    public long getLineId() { return lineId; }
    public long getEmployeeId() { return employeeId; }
    public String getAssociateId() { return associateId; }
    /** "Last, First" in the screen's language. */
    public String getName() { return name; }
    public long getSectionId() { return sectionId; }
}
