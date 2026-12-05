package com.ajinusa.aspire.util;

/**
 * Turns clock times ("HH:MM", plant time) into minutes from a shift's start and
 * back. Roster time slots are stored as minutes from the shift start, so a night
 * shift that crosses midnight (18:30 to 06:30) needs no special handling:
 * 18:30 = 0, 23:30 = 300, 00:00 = 330, 06:30 = 720 (the shift's length).
 */
public final class ShiftClock {

    private static final int DAY = 24 * 60;

    private final int startOfDay;
    private final int length;

    private ShiftClock(int startOfDay, int length) {
        this.startOfDay = startOfDay;
        this.length = length;
    }

    /** A shift from its start and end times; end = start means a 24-hour shift. */
    public static ShiftClock of(String start, String end) {
        int s = parse(start);
        int e = parse(end);
        if (s < 0 || e < 0) {
            throw new IllegalArgumentException("Bad shift times " + start + " - " + end);
        }
        int len = (e - s + DAY) % DAY;
        return new ShiftClock(s, len == 0 ? DAY : len);
    }

    /** Length of the shift in minutes. */
    public int length() {
        return length;
    }

    /** The shift's start, in minutes since midnight. */
    public int startOfDay() {
        return startOfDay;
    }

    /** The clock time ("HH:MM") of a moment given in minutes from the shift start. */
    public String text(int minutesFromStart) {
        int m = ((startOfDay + minutesFromStart) % DAY + DAY) % DAY;
        return String.format("%02d:%02d", m / 60, m % 60);
    }

    /**
     * Minutes from the shift start for a clock time inside the shift, or -1 if the
     * text is not a time or the time is outside the shift. The shift's own end time
     * gives the shift length when {@code isEnd} (else 0, the start).
     */
    public int minutes(String hhmm, boolean isEnd) {
        int clock = parse(hhmm);
        if (clock < 0) {
            return -1;
        }
        int m = (clock - startOfDay + DAY) % DAY;
        if (m == 0 && isEnd) {
            return length;
        }
        return m <= length ? m : -1;
    }

    /** Minutes since midnight of "H:MM" / "HH:MM", or -1 if not a valid time. */
    public static int parse(String hhmm) {
        if (hhmm == null) {
            return -1;
        }
        String t = hhmm.trim();
        int colon = t.indexOf(':');
        if (colon < 1 || colon > 2 || t.length() != colon + 3) {
            return -1;
        }
        try {
            int h = Integer.parseInt(t.substring(0, colon));
            int m = Integer.parseInt(t.substring(colon + 1));
            return h >= 0 && h < 24 && m >= 0 && m < 60 ? h * 60 + m : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
