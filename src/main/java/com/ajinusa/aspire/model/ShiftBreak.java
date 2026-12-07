package com.ajinusa.aspire.model;

import com.ajinusa.aspire.util.LocalText;

/**
 * A break window of a shift (lunch etc.), with its times both as clock text and
 * as minutes from the shift start (see util.ShiftClock).
 */
public final class ShiftBreak {

    private final long breakId;
    private final String shiftCode;
    private final LocalText name;
    private final String startTime;
    private final String endTime;
    private final boolean active;
    private final int startMin;
    private final int endMin;

    public ShiftBreak(long breakId, String shiftCode, LocalText name, String startTime, String endTime,
                      boolean active, int startMin, int endMin) {
        this.breakId = breakId;
        this.shiftCode = shiftCode;
        this.name = name;
        this.startTime = startTime;
        this.endTime = endTime;
        this.active = active;
        this.startMin = startMin;
        this.endMin = endMin;
    }

    public long getBreakId() { return breakId; }
    public String getShiftCode() { return shiftCode; }
    public LocalText getName() { return name; }
    public String getStartTime() { return startTime; }
    public String getEndTime() { return endTime; }
    public boolean isActive() { return active; }
    /** Minutes from the shift start (-1 if the time lies outside the shift). */
    public int getStartMin() { return startMin; }
    public int getEndMin() { return endMin; }
    /** True if the window lies inside the shift and is not empty. */
    public boolean isUsable() { return startMin >= 0 && endMin > startMin; }
    /** How long the break lasts in minutes (0 when the window is not usable). */
    public int getMinutes() { return isUsable() ? endMin - startMin : 0; }

    public boolean contains(int minute) {
        return minute >= startMin && minute < endMin;
    }
}
