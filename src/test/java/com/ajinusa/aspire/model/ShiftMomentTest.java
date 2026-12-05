package com.ajinusa.aspire.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.util.LocalText;
import com.ajinusa.aspire.util.ShiftClock;

/** The time bar: which shift is running, its work date, how far in, the roster deadline. */
class ShiftMomentTest {

    private static final List<ShiftOption> SHIFTS = Arrays.asList(
            new ShiftOption("DAY", new LocalText("Day shift", "Turno de día", "주간")),
            new ShiftOption("NIGHT", new LocalText("Night shift", "Turno de noche", "야간")));
    private static final Map<String, ShiftClock> CLOCKS = new HashMap<String, ShiftClock>();

    static {
        CLOCKS.put("DAY", ShiftClock.of("06:30", "18:30"));
        CLOCKS.put("NIGHT", ShiftClock.of("18:30", "06:30"));
    }

    private static ShiftMoment at(int day, int hour, int minute) {
        return ShiftMoment.of(LocalDateTime.of(2026, 12, day, hour, minute), SHIFTS, CLOCKS, 30);
    }

    @Test
    void dayShiftMorning() {
        ShiftMoment m = at(1, 6, 52);
        assertEquals("DAY", m.getShiftCode());
        assertEquals("2026-12-01", m.getWorkDateText());
        assertEquals(22, m.getMinutesIn());
        assertEquals("00:22", m.getElapsedText());
        assertEquals(3, m.getPercent());
        assertEquals("07:00", m.getConfirmByText());
        assertFalse(m.isPastConfirmDeadline());
        assertTrue(at(1, 7, 0).isPastConfirmDeadline());
    }

    @Test
    void nightShiftAfterMidnightBelongsToYesterday() {
        ShiftMoment m = at(2, 1, 0);
        assertEquals("NIGHT", m.getShiftCode());
        assertEquals("2026-12-01", m.getWorkDateText()); // started 2026-12-01 at 18:30
        assertEquals(390, m.getMinutesIn());
        assertEquals("18:30", m.getStartText());
        assertEquals("06:30", m.getEndText());
        assertEquals("19:00", m.getConfirmByText());
        // 18:30 sharp is the night shift's first minute; 06:30 the day shift's.
        assertEquals("NIGHT", at(1, 18, 30).getShiftCode());
        assertEquals("DAY", at(2, 6, 30).getShiftCode());
    }

    @Test
    void noShiftsNoShift() {
        ShiftMoment m = ShiftMoment.of(LocalDateTime.of(2026, 12, 1, 12, 0),
                java.util.Collections.<ShiftOption>emptyList(), CLOCKS, 30);
        assertNull(m.getShift());
        assertFalse(m.isPastConfirmDeadline());
    }
}
