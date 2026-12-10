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
    /** Stored on the slot (owner, 2026-12-10): PRESENT = working on this line then (allocated). */
    private final String slotAttendance;
    private final String slotSource;
    // What the screens and checks use, worked out from the slot and the person's daily mark.
    private String attendance;
    private String attendanceSource;
    private String plant;
    private String plantSource;
    private boolean missing;
    private String missingLine;
    private String missingFrom;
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
        this.slotAttendance = attendance;
        this.slotSource = attendanceSource;
        this.attendance = attendance;
        this.attendanceSource = attendanceSource;
        this.source = source;
    }

    /**
     * Attendance is ONE mark per person per work date + shift (owner, 2026-12-10; table
     * attendance_mark: present in the plant or not), and the slot says whether the person is
     * ALLOCATED to this line then (slot PRESENT = working here). What counts on this roster:
     * <ul>
     *   <li>not marked yet = "Attendance pending"; marked absent = absent;</li>
     *   <li>present and allocated here = present (working here);</li>
     *   <li>present but allocated on another running line at this time (slot ABSENT, source
     *       MANUAL) = MISSING here: the place is empty, the alarm goes off;</li>
     *   <li>present, not allocated anywhere yet: counts on a roster not confirmed yet; on a
     *       confirmed roster it waits for "Working here" (source WAITING, not counted).</li>
     * </ul>
     * Lunch cover, overtime and swap slots keep their own value (they are placed present).
     *
     * @param plantMark   PRESENT, ABSENT or null (not marked)
     * @param plantSrc    MANUAL or PUNCH
     * @param confirmed   the roster is confirmed (the line started)
     */
    public void applyPlant(String plantMark, String plantSrc, boolean confirmed) {
        this.plant = plantMark;
        this.plantSource = plantSrc;
        if ("COVER".equals(kind) || "OVERTIME".equals(source) || "SWAP".equals(source)) {
            return;
        }
        boolean allocated = "PRESENT".equals(slotAttendance);
        if (plantMark == null) {
            attendance = "ABSENT";
            attendanceSource = "NONE";
        } else if ("ABSENT".equals(plantMark)) {
            attendance = "ABSENT";
            attendanceSource = plantSrc == null ? "MANUAL" : plantSrc;
        } else if (allocated) {
            attendance = "PRESENT";
            attendanceSource = plantSrc == null ? "MANUAL" : plantSrc;
        } else if ("MANUAL".equals(slotSource)) {
            attendance = "ABSENT";
            attendanceSource = "MISSING";
            missing = true;
        } else if (!confirmed) {
            attendance = "PRESENT";
            attendanceSource = plantSrc == null ? "MANUAL" : plantSrc;
        } else {
            attendance = "ABSENT";
            attendanceSource = "WAITING";
        }
    }

    /** As stored on the slot: PRESENT = allocated to this line then. */
    public String getSlotAttendance() { return slotAttendance; }
    public String getSlotSource() { return slotSource; }
    /** Allocated to this line for this slot. */
    public boolean isAllocated() { return "PRESENT".equals(slotAttendance); }
    /** The person's daily mark: PRESENT, ABSENT or null = not marked yet. */
    public String getPlant() { return plant; }
    public String getPlantSource() { return plantSource; }
    /** Marked present in the plant (whatever line they work on). */
    public boolean isPlantPresent() { return "PRESENT".equals(plant); }
    /** Marked absent for the day. */
    public boolean isPlantAbsent() { return "ABSENT".equals(plant); }
    /** Present, but working on another line at this time: the place here is empty. */
    public boolean isMissing() { return missing; }
    /** Present, on a confirmed roster, not allocated here yet ("Working here" puts them here). */
    public boolean isWaiting() { return "WAITING".equals(attendanceSource); }
    /** Missing: the line they work on, and from when ("HH:mm"); set by the roster service. */
    public String getMissingLine() { return missingLine; }
    public String getMissingFrom() { return missingFrom; }
    public void setMissingWhere(String line, String from) {
        this.missingLine = line;
        this.missingFrom = from;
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

    /** Counts as working on this section (see applyPlant). */
    public boolean isPresent() { return "PRESENT".equals(attendance); }
    /**
     * Not counted, but not an absence either: nobody marked them yet ("Attendance pending"),
     * or present and waiting for "Working here" on a confirmed roster. Such a person still
     * holds their place.
     */
    public boolean isNotMarked() { return !isPresent() && ("NONE".equals(attendanceSource)
            || "WAITING".equals(attendanceSource)); }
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
