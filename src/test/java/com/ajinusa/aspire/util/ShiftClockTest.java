package com.ajinusa.aspire.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Clock times <-> minutes from the shift start, including a night shift across midnight. */
class ShiftClockTest {

    @Test
    void dayShift() {
        ShiftClock day = ShiftClock.of("06:30", "18:30");
        assertEquals(720, day.length());
        assertEquals(0, day.minutes("06:30", false));
        assertEquals(720, day.minutes("18:30", true));
        assertEquals(300, day.minutes("11:30", false));
        assertEquals(-1, day.minutes("05:00", false));   // before the shift
        assertEquals(-1, day.minutes("19:00", true));    // after the shift
        assertEquals("11:30", day.text(300));
    }

    @Test
    void nightShiftCrossesMidnight() {
        ShiftClock night = ShiftClock.of("18:30", "06:30");
        assertEquals(720, night.length());
        assertEquals(300, night.minutes("23:30", false));
        assertEquals(330, night.minutes("00:00", true));
        assertEquals(720, night.minutes("06:30", true));
        assertEquals("00:00", night.text(330));
        assertEquals(-1, night.minutes("12:00", false));
    }

    @Test
    void badTimes() {
        assertEquals(-1, ShiftClock.parse("24:00"));
        assertEquals(-1, ShiftClock.parse("7:5"));
        assertEquals(-1, ShiftClock.parse("ab:cd"));
        assertEquals(-1, ShiftClock.parse(null));
        assertEquals(7 * 60 + 5, ShiftClock.parse("7:05"));
    }
}
