package com.ajinusa.aspire.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** After moving the time, roster pages open the shift running at the new time (owner, 2026-12-01). */
class DevClockServletTest {

    @Test
    void rosterPagesFollowTheClockOtherPagesStay() {
        assertEquals("/roster/line?line=6", DevClockServlet.followTheClock("/roster/line?line=6&date=2026-12-17&shift=DAY"));
        assertEquals("/roster/line?line=6", DevClockServlet.followTheClock("/roster/line?date=2026-12-17&line=6&shift=NIGHT"));
        assertEquals("/roster", DevClockServlet.followTheClock("/roster?date=2026-12-17&shift=DAY"));
        assertEquals("/admin/users?q=9020", DevClockServlet.followTheClock("/admin/users?q=9020"));
        assertEquals("/home", DevClockServlet.followTheClock("/home"));
    }
}
