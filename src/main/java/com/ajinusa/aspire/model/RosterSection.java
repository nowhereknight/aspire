package com.ajinusa.aspire.model;

import java.util.ArrayList;
import java.util.List;

/**
 * One section block on the roster screen: the section (with its stations, fixed by
 * the plant structure), which (sub)line it is on, the people on it (regular crew
 * slots and lunch-cover slots), and the times it is short of qualified people.
 */
public final class RosterSection {

    /** A stretch of the shift when a critical section has too few qualified people. */
    public static final class Shortage {
        private final String fromText;
        private final String toText;
        private final int have;
        private final int need;

        public Shortage(String fromText, String toText, int have, int need) {
            this.fromText = fromText;
            this.toText = toText;
            this.have = have;
            this.need = need;
        }

        public String getFromText() { return fromText; }
        public String getToText() { return toText; }
        public int getHave() { return have; }
        public int getNeed() { return need; }
    }

    private final SectionRow section;
    private final String lineName;
    private final boolean subline;
    private final List<RosterEntry> entries = new ArrayList<RosterEntry>();
    private final List<RosterEntry> covers = new ArrayList<RosterEntry>();
    private final List<Shortage> shortages = new ArrayList<Shortage>();
    private boolean editable;
    private String managerName;
    private long unitLineId;
    private final List<CrewPlan> planned = new ArrayList<CrewPlan>();

    /** Shared crews: the main line (tab) this section belongs to on the roster. */
    public long getUnitLineId() { return unitLineId; }
    public void setUnitLineId(long unitLineId) { this.unitLineId = unitLineId; }
    /** Shared crews (owner, 2026-12-03): the people placed here for when the crew works this line. */
    public List<CrewPlan> getPlanned() { return planned; }

    /** The TL who manages this section's line on the roster's shift (null = nobody). */
    public String getManagerName() { return managerName; }
    public void setManagerName(String managerName) { this.managerName = managerName; }

    /** True if the person looking may change the people on this section (they manage its line). */
    public boolean isEditable() { return editable; }
    public void setEditable(boolean editable) { this.editable = editable; }

    public RosterSection(SectionRow section, String lineName, boolean subline) {
        this.section = section;
        this.lineName = lineName;
        this.subline = subline;
    }

    public SectionRow getSection() { return section; }
    /** "Section 1", or "MX5a COWL: Section 1" for a subline's section (names repeat across lines). */
    public String getLabel() { return subline ? lineName + ": " + section.getName() : section.getName(); }
    public String getLineName() { return lineName; }
    public boolean isSubline() { return subline; }
    /** The line's own crew on this section (time slots, by start time). */
    public List<RosterEntry> getEntries() { return entries; }
    /** People from other lines covering this section during break windows. */
    public List<RosterEntry> getCovers() { return covers; }
    /** When a critical section is short of qualified people (empty = fine all shift). */
    public List<Shortage> getShortages() { return shortages; }

    /** RED: critical section short of qualified people at some time of the shift. */
    public boolean isUnderstaffed() {
        return !shortages.isEmpty();
    }

    // Owner, 2026-11-30: an alert whenever a spot is empty (nobody, or only people
    // marked absent), on ANY active section, critical or not. Same time rules as the
    // shortages: during a break the line is not checked if it stops, and only cover
    // people count if it runs. (Have = 0, need = 1.)
    private final List<Shortage> emptyTimes = new ArrayList<Shortage>();

    private boolean unplaced;

    /**
     * Nobody PLACED on this section at some time (present or not): the roster cannot be
     * confirmed until someone is added (owner, 2026-11-30).
     */
    public boolean isUnplaced() { return unplaced; }

    private boolean full;

    /**
     * One person per section (owner, 2026-12-03; two where ADMIN added a second person): the
     * section's places are taken (people marked absent leave theirs free), so no add box.
     */
    public boolean isFull() { return full; }
    public void setFull(boolean full) { this.full = full; }

    private int certifiedFree = -1;

    /**
     * Critical sections (owner, 2026-12-03): how many people qualified there (U/O, not
     * expired) are not on any roster this date + shift; -1 = not counted (not critical).
     */
    public int getCertifiedFree() { return certifiedFree; }
    public void setCertifiedFree(int certifiedFree) { this.certifiedFree = certifiedFree; }

    /** Critical and nobody qualified is free: "No certified people are available". */
    public boolean isNoneCertified() { return certifiedFree == 0; }

    private int crewCertified = -1;

    /**
     * Shared crews, critical sections (owner, 2026-12-03): how many of the roster's crew are
     * qualified here (a line's tab places only the crew); -1 = not counted (not critical).
     */
    public int getCrewCertified() { return crewCertified; }
    public void setCrewCertified(int crewCertified) { this.crewCertified = crewCertified; }

    /** Critical and nobody of the crew is qualified here. */
    public boolean isNoneOfCrewCertified() { return crewCertified == 0; }
    public void setUnplaced(boolean unplaced) { this.unplaced = unplaced; }

    /** When nobody present is on this section. */
    public List<Shortage> getEmptyTimes() { return emptyTimes; }

    /**
     * Colour of this section's stations on the line picture (owner, 2026-12-04):
     * "present" (green) = someone here is marked present; "alert" (light yellow + alert mark)
     * = nobody present and someone marked absent, or an empty spot; "" = nothing to say yet.
     */
    public String getMapState() {
        boolean absentMarked = false;
        for (RosterEntry e : entries) {
            if (e.isPresent()) {
                return "present";
            }
            absentMarked |= !e.isNotMarked();
        }
        for (RosterEntry e : covers) {
            if (e.isPresent()) {
                return "present";
            }
        }
        return absentMarked || isEmptySpot() ? "alert" : "";
    }

    private boolean lineOff;

    /**
     * Roster groups (owner, 2026-12-21): the section's line is marked "won't run today" on this
     * roster, so the section is not checked (no empty spot, critical or coverage) and takes nobody.
     */
    public boolean isLineOff() { return lineOff; }
    public void setLineOff(boolean lineOff) { this.lineOff = lineOff; }

    /** Must be staffed: active, not optional, and its line runs today. */
    public boolean isNeeded() { return section.isActive() && !section.isOptional() && !lineOff; }

    /** RED alert: the section is empty at some time of the shift. */
    public boolean isEmptySpot() {
        return !emptyTimes.isEmpty();
    }

    /** People of the line's crew on this section marked absent (each counted once). */
    public int getAbsentCount() {
        java.util.Set<Long> absent = new java.util.HashSet<Long>();
        for (RosterEntry e : entries) {
            if (e.isAbsent()) {
                absent.add(e.getEmployeeId());
            }
        }
        return absent.size();
    }
}
