package com.ajinusa.aspire.model;

/** One section for the plant structure screens. */
public final class SectionRow {

    private final long sectionId;
    private final long lineId;
    private final String sectionCode;
    private final String name;
    private final boolean critical;
    private final int minQualified;
    private final boolean active;
    private final int stationCount;
    private final String stationNames;

    public SectionRow(long sectionId, long lineId, String sectionCode, String name, boolean critical,
                      int minQualified, boolean active, int stationCount, String stationNames) {
        this.stationNames = stationNames == null ? "" : stationNames;
        this.sectionId = sectionId;
        this.lineId = lineId;
        this.sectionCode = sectionCode;
        this.name = name;
        this.critical = critical;
        this.minQualified = minQualified;
        this.active = active;
        this.stationCount = stationCount;
    }

    public long getSectionId() { return sectionId; }
    public long getLineId() { return lineId; }
    public String getSectionCode() { return sectionCode; }
    public String getName() { return name; }
    public boolean isCritical() { return critical; }
    public int getMinQualified() { return minQualified; }
    public boolean isActive() { return active; }
    public int getStationCount() { return stationCount; }

    /** Names of the section's ACTIVE stations, comma-separated, by name ("" if none). */
    public String getStationNames() { return stationNames; }

    // Tags from its active stations (owner, 2026-12-01), like critical: one station of a
    // kind tags the whole section.
    private boolean buffing;
    private boolean welding;
    private boolean taping;

    public void setKinds(boolean buffing, boolean welding, boolean taping) {
        this.buffing = buffing;
        this.welding = welding;
        this.taping = taping;
    }

    public boolean isBuffing() { return buffing; }
    public boolean isWelding() { return welding; }
    public boolean isTaping() { return taping; }

    private boolean co2;

    /** One active station with CO2 weld inspection tags the section (owner, 2026-12-01). */
    public boolean isCo2() { return co2; }
    public void setCo2(boolean co2) { this.co2 = co2; }

    private int maxPeople = 1;

    /**
     * People on the section at the same time on a roster (owner, 2026-12-03): 1, or 2 where
     * ADMIN added a second person.
     */
    public int getMaxPeople() { return maxPeople; }
    public void setMaxPeople(int maxPeople) { this.maxPeople = maxPeople; }
    public boolean isSecondPerson() { return maxPeople > 1; }
    /**
     * Qualified people a roster needs on this critical section at all times: the minimum,
     * but never more than the people the section takes at a time (1 or 2). The minimum
     * itself (e.g. 3) is the certified headcount per shift, used by the coverage finder,
     * single points of failure and the training matrix (owner, 2026-12-04: a one-person
     * section with minimum 3 was always red).
     */
    public int getNeedOnRoster() { return Math.min(minQualified, Math.max(1, maxPeople)); }

    private boolean optional;
    /**
     * Optional section (owner, 2026-12-04; ADMIN, never a critical one): on a roster it may be
     * left empty: no "Empty" alarm, not counted, does not stop "Confirm roster". Anyone placed
     * there is handled as usual (attendance, absent alarm).
     */
    public boolean isOptional() { return optional; }
    public void setOptional(boolean optional) { this.optional = optional; }
}
