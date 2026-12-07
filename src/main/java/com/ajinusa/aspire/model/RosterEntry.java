package com.ajinusa.aspire.model;

import java.util.ArrayList;
import java.util.List;

/**
 * One time slot of one person on a roster: their section, from-to time within the
 * shift, attendance, and the certification facts the flags are based on.
 * Rosters place people on SECTIONS only (a section's stations are fixed by the
 * plant structure).
 *
 * kind REGULAR = the line's own crew; COVER = someone from another (stopped) line
 * working here during a break window (lunch relief).
 *
 * Flags (CLAUDE.md "Daily roster"):
 *   RED    - ABSENT
 *   YELLOW - not qualified: level L = "needs supervision"; I, none or expired = "not certified"
 */
public final class RosterEntry {

    private final long assignmentId;
    private final long rosterId;
    private final long employeeId;
    private final String associateId;
    private final String lastName;
    private final String firstName;
    private final long sectionId;
    private final int slotStart;
    private final int slotEnd;
    private final String kind;
    private final String attendance;
    private final String attendanceSource;
    private final String source;
    // Filled in by the service:
    private String levelCode;
    private boolean levelQualified;
    private boolean expired;
    private String fromText = "";
    private String toText = "";
    private boolean wholeShift;
    private String homeLineName;
    private final List<String> notes = new ArrayList<String>();

    public RosterEntry(long assignmentId, long rosterId, long employeeId, String associateId, String lastName,
                       String firstName, long sectionId, int slotStart, int slotEnd, String kind, String attendance,
                       String attendanceSource, String source) {
        this.assignmentId = assignmentId;
        this.rosterId = rosterId;
        this.employeeId = employeeId;
        this.associateId = associateId;
        this.lastName = lastName;
        this.firstName = firstName;
        this.sectionId = sectionId;
        this.slotStart = slotStart;
        this.slotEnd = slotEnd;
        this.kind = kind;
        this.attendance = attendance;
        this.attendanceSource = attendanceSource;
        this.source = source;
    }

    /** Sets the worker's active certification on this section (levelCode null = none). */
    public void setCert(String levelCode, boolean levelQualified, boolean expired) {
        this.levelCode = levelCode;
        this.levelQualified = levelQualified;
        this.expired = expired;
    }

    private boolean assessmentPending;
    private String clockIn;

    /** First clock-in for this shift ("HH:mm", Phase 5 punch import), or null if none. */
    public String getClockIn() { return clockIn; }
    public void setClockIn(String clockIn) { this.clockIn = clockIn; }
    /** Marked present by the clock-in report. */
    public boolean isPresentByPunch() { return isPresent() && "PUNCH".equals(attendanceSource); }
    /** Marked absent by the clock-in report: on the roster but did not clock in. */
    public boolean isNoClockIn() { return !isPresent() && "PUNCH".equals(attendanceSource); }

    /** True if an assessment for this person on this section waits for approval. */
    public boolean isAssessmentPending() { return assessmentPending; }
    public void setAssessmentPending(boolean pending) { this.assessmentPending = pending; }

    /** Sets the clock times of the slot, and whether it is the whole shift. */
    public void setTimes(String fromText, String toText, boolean wholeShift) {
        this.fromText = fromText;
        this.toText = toText;
        this.wholeShift = wholeShift;
    }

    /** COVER rows: the line the person belongs to today. */
    public void setHomeLineName(String homeLineName) { this.homeLineName = homeLineName; }

    /** E.g. "Covers Line 2 11:30-12:00" on the person's regular row. */
    public List<String> getNotes() { return notes; }

    public long getAssignmentId() { return assignmentId; }
    public long getRosterId() { return rosterId; }
    public long getEmployeeId() { return employeeId; }
    public String getAssociateId() { return associateId; }
    public String getLastName() { return lastName; }
    public String getFirstName() { return firstName; }
    public String getName() { return lastName + ", " + firstName; }
    public long getSectionId() { return sectionId; }
    public int getSlotStart() { return slotStart; }
    public int getSlotEnd() { return slotEnd; }
    public String getKind() { return kind; }
    public boolean isCover() { return "COVER".equals(kind); }
    /** Phase 8: someone of the shift before who stays into this shift (until its lunch). */
    public boolean isOvertime() { return "OVERTIME".equals(source); }
    /** Phase 8: moved here for the overtime hours by a swap (nobody certified could stay). */
    public boolean isSwap() { return "SWAP".equals(source); }
    public String getAttendance() { return attendance; }
    public String getAttendanceSource() { return attendanceSource; }
    public String getSource() { return source; }
    public String getLevelCode() { return levelCode; }
    public boolean isExpired() { return expired; }
    public String getFromText() { return fromText; }
    public String getToText() { return toText; }
    public boolean isWholeShift() { return wholeShift; }
    public String getHomeLineName() { return homeLineName; }

    /** Marked PRESENT by the TL (or, later, by a clock-in punch). */
    public boolean isPresent() { return "PRESENT".equals(attendance); }
    /** Absent only because nobody has marked them present yet (owner, 2026-11-30). */
    public boolean isNotMarked() { return !isPresent() && !"MANUAL".equals(attendanceSource)
            && !"PUNCH".equals(attendanceSource); }
    /**
     * Absent unless explicitly marked PRESENT (owner, 2026-11-30): everyone placed on a
     * roster starts absent; the TL marks who is there.
     */
    public boolean isAbsent() { return !isPresent(); }
    /** Counts for staffing only when marked present. */
    public boolean isCounted() { return isPresent(); }

    /** True if the slot covers this minute of the shift. */
    public boolean covers(int minute) { return minute >= slotStart && minute < slotEnd; }

    // Planned absences (owner, 2026-12-05; Phase 11): while planned out, the person does not
    // count on the section (the empty-spot and critical checks see the gap).
    private final List<PlannedAbsence> absences = new ArrayList<PlannedAbsence>();

    public List<PlannedAbsence> getAbsences() { return absences; }

    /** Planned out at this minute of the shift. */
    public boolean isAwayAt(int minute) {
        for (PlannedAbsence a : absences) {
            if (a.covers(minute)) {
                return true;
            }
        }
        return false;
    }

    /** "Current qualified": active, not expired, level U or O. */
    public boolean isQualified() { return levelCode != null && levelQualified && !expired; }
    /** Yellow "needs supervision": active, not expired, level L. */
    public boolean isNeedsSupervision() { return "L".equals(levelCode) && !expired; }
    /** Yellow "not certified": level I, no certification, or expired. */
    public boolean isNotCertified() { return !isQualified() && !isNeedsSupervision(); }
}
