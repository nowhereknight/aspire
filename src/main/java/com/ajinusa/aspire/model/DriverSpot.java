package com.ajinusa.aspire.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The forklift driver "spot" of one main line on a roster (owner, 2026-12-04): the line's
 * assigned driver for that shift (from the Forklift drivers screen), who actually drove
 * (time slots), and when the line had no driver present. Checked like a section: nobody
 * placed at some time = confirming is refused; nobody PRESENT at some time = red alarm.
 */
public final class DriverSpot {

    /** One driver on the spot for a time slot. */
    public static final class Row {
        private final long rowId;
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final int slotStart;
        private final int slotEnd;
        private final String kind;
        private final String attendance;
        private final String attendanceSource;
        private String fromText;
        private String toText;

        public Row(long rowId, long employeeId, String associateId, String name, int slotStart, int slotEnd,
                   String kind, String attendance, String attendanceSource) {
            this.rowId = rowId;
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.slotStart = slotStart;
            this.slotEnd = slotEnd;
            this.kind = kind;
            this.attendance = attendance;
            this.attendanceSource = attendanceSource;
        }

        public long getRowId() { return rowId; }
        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        public int getSlotStart() { return slotStart; }
        public int getSlotEnd() { return slotEnd; }
        /** ASSIGNED (the line's driver) or SPARE (replaced them from a time). */
        public String getKind() { return kind; }
        public boolean isSpare() { return "SPARE".equals(kind); }
        public String getAttendance() { return attendance; }
        public String getAttendanceSource() { return attendanceSource; }
        public boolean isPresent() { return "PRESENT".equals(attendance); }
        /** Nobody marked them yet ("Attendance pending"). */
        public boolean isNotMarked() { return !isPresent() && "NONE".equals(attendanceSource); }
        /** Marked absent (by the TL or the clock-in report). */
        public boolean isMarkedAbsent() { return !isPresent() && !isNotMarked(); }
        public boolean isNoClockIn() { return !isPresent() && "PUNCH".equals(attendanceSource); }
        /** "HH:mm" clock times of the slot. */
        public String getFromText() { return fromText; }
        public String getToText() { return toText; }
        public void setTimes(String fromText, String toText) {
            this.fromText = fromText;
            this.toText = toText;
        }
        /** True if the slot runs at this minute of the shift. */
        public boolean covers(int minute) { return minute >= slotStart && minute < slotEnd; }
    }

    private final long lineId;
    private final String lineName;
    private final Long assignedId;
    private final String assignedName;
    private final List<Row> rows = new ArrayList<Row>();
    private final List<RosterSection.Shortage> emptyTimes = new ArrayList<RosterSection.Shortage>();
    private boolean unplaced;
    private boolean editable;

    public DriverSpot(long lineId, String lineName, Long assignedId, String assignedName) {
        this.lineId = lineId;
        this.lineName = lineName;
        this.assignedId = assignedId;
        this.assignedName = assignedName;
    }

    public long getLineId() { return lineId; }
    public String getLineName() { return lineName; }
    /** The line's driver for this shift (null = none assigned now). */
    public Long getAssignedId() { return assignedId; }
    public String getAssignedName() { return assignedName; }
    /** Who drove, by start time. */
    public List<Row> getRows() { return rows; }

    /** The assigned driver is not on the spot (e.g. assigned after the roster started). */
    public boolean isAssignedMissing() {
        if (assignedId == null) {
            return false;
        }
        for (Row r : rows) {
            if (r.getEmployeeId() == assignedId) {
                return false;
            }
        }
        return true;
    }

    /** Times with no driver PRESENT (red alarm). */
    public List<RosterSection.Shortage> getEmptyTimes() { return emptyTimes; }
    public boolean isEmptySpot() { return !emptyTimes.isEmpty(); }

    // Focus on the present (owner, 2026-12-04): the card no longer lists every gap of the shift.
    private boolean shiftRunning;
    private RosterSection.Shortage nowGap;
    private RosterSection.Shortage nextGap;
    /** The roster's shift is running right now. */
    public boolean isShiftRunning() { return shiftRunning; }
    public void setShiftRunning(boolean shiftRunning) { this.shiftRunning = shiftRunning; }
    /** The stretch with no driver present that includes now (null = a driver is present now). */
    public RosterSection.Shortage getNowGap() { return nowGap; }
    public void setNowGap(RosterSection.Shortage nowGap) { this.nowGap = nowGap; }
    /** The next stretch with no driver present, later in the shift (null = none). */
    public RosterSection.Shortage getNextGap() { return nextGap; }
    public void setNextGap(RosterSection.Shortage nextGap) { this.nextGap = nextGap; }
    /** Some time of the shift has no driver placed at all: confirming is refused. */
    public boolean isUnplaced() { return unplaced; }
    public void setUnplaced(boolean unplaced) { this.unplaced = unplaced; }
    /** The user may change this spot (TL/SV of the roster, ADMIN). */
    public boolean isEditable() { return editable; }
    public void setEditable(boolean editable) { this.editable = editable; }

    /** Drivers on the spot not present (pending or absent), each counted once. */
    public int getAbsentCount() {
        Set<Long> absent = new HashSet<Long>();
        Set<Long> present = new HashSet<Long>();
        for (Row r : rows) {
            (r.isPresent() ? present : absent).add(r.getEmployeeId());
        }
        absent.removeAll(present);
        return absent.size();
    }
}
