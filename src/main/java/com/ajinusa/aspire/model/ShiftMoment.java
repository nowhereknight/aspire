package com.ajinusa.aspire.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import com.ajinusa.aspire.util.ShiftClock;

/**
 * "Now" as the plant sees it (owner, 2026-11-30): the date and time, which shift
 * is running, its work date (a night shift that started yesterday at 18:30 still
 * belongs to yesterday after midnight), how far into the shift we are, and when
 * its rosters had to be confirmed. Shown in the time bar under the menu.
 */
public final class ShiftMoment {

    private static final int DAY = 24 * 60;

    private final LocalDateTime now;
    private final ShiftOption shift;
    private final LocalDate workDate;
    private final int minutesIn;
    private final int length;
    private final String startText;
    private final String endText;
    private final String confirmByText;
    private final int confirmMinutes;

    private ShiftMoment(LocalDateTime now, ShiftOption shift, LocalDate workDate, int minutesIn, int length,
                        ShiftClock sc, int confirmMinutes) {
        this.now = now;
        this.shift = shift;
        this.workDate = workDate;
        this.minutesIn = minutesIn;
        this.length = length;
        this.startText = sc == null ? null : sc.text(0);
        this.endText = sc == null ? null : sc.text(sc.length());
        this.confirmByText = sc == null ? null : sc.text(Math.min(confirmMinutes, sc.length()));
        this.confirmMinutes = confirmMinutes;
    }

    /**
     * Works out the moment.
     *
     * @param shifts         active shifts
     * @param clocks         shift code -> its clock
     * @param confirmMinutes ROSTER_CONFIRM_MINUTES
     */
    public static ShiftMoment of(LocalDateTime now, List<ShiftOption> shifts, Map<String, ShiftClock> clocks,
                                 int confirmMinutes) {
        int minuteOfDay = now.getHour() * 60 + now.getMinute();
        for (ShiftOption s : shifts) {
            ShiftClock sc = clocks.get(s.getCode());
            if (sc == null) {
                continue;
            }
            int in = (minuteOfDay - sc.startOfDay() + DAY) % DAY;
            if (in < sc.length()) {
                // Before the start time on the clock = the shift began yesterday.
                LocalDate workDate = minuteOfDay >= sc.startOfDay() ? now.toLocalDate()
                        : now.toLocalDate().minusDays(1);
                return new ShiftMoment(now, s, workDate, in, sc.length(), sc, confirmMinutes);
            }
        }
        return new ShiftMoment(now, null, now.toLocalDate(), 0, 0, null, confirmMinutes);
    }

    public String getDateText() { return now.toLocalDate().toString(); }
    public String getTimeText() { return String.format("%02d:%02d", now.getHour(), now.getMinute()); }
    /** Minutes since midnight (the slider's position). */
    public int getMinuteOfDay() { return now.getHour() * 60 + now.getMinute(); }
    public LocalDateTime getNow() { return now; }

    /** The running shift (null between shifts, if there is such a gap). */
    public ShiftOption getShift() { return shift; }
    public String getShiftCode() { return shift == null ? null : shift.getCode(); }
    public LocalDate getWorkDate() { return workDate; }
    public String getWorkDateText() { return workDate.toString(); }

    public int getMinutesIn() { return minutesIn; }
    public int getLength() { return length; }
    /** 0-100: how far into the shift. */
    public int getPercent() { return length == 0 ? 0 : minutesIn * 100 / length; }
    /** "hh:mm" (owner, 2026-11-30: "02:05 hrs into the shift"): time since the shift started. */
    public String getElapsedText() { return String.format("%02d:%02d", minutesIn / 60, minutesIn % 60); }
    public String getStartText() { return startText; }
    public String getEndText() { return endText; }

    /** Clock time rosters of this shift had to be confirmed by. */
    public String getConfirmByText() { return confirmByText; }
    /** True once the roster confirmation deadline of the running shift has passed. */
    public boolean isPastConfirmDeadline() { return shift != null && minutesIn >= confirmMinutes; }
}
