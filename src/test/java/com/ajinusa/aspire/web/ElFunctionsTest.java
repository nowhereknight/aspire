package com.ajinusa.aspire.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Clock times shown with AM/PM in each language (owner, 2026-11-30). */
class ElFunctionsTest {

    @Test
    void clockTimesWithAmPm() {
        Messages en = new Messages("en");
        assertEquals("4:52 PM", ElFunctions.ampm(en, "16:52"));
        assertEquals("6:30 AM", ElFunctions.ampm(en, "06:30"));
        assertEquals("12:05 AM", ElFunctions.ampm(en, "00:05"));
        assertEquals("12:00 PM", ElFunctions.ampm(en, "12:00"));
        assertEquals("2026-12-01 7:05 AM", ElFunctions.ampm(en, "2026-12-01 07:05"));
        assertEquals("4:52 p. m.", ElFunctions.ampm(new Messages("es"), "16:52"));
        assertEquals("오후 4:52", ElFunctions.ampm(new Messages("ko"), "16:52"));
        // Not a time: shown as it is.
        assertEquals("", ElFunctions.ampm(en, null));
        assertEquals("soon", ElFunctions.ampm(en, "soon"));
    }
}
