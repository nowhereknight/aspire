package com.ajinusa.aspire.web;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.ClockService;
import com.ajinusa.aspire.util.AppClock;

/**
 * DEVELOPMENT ONLY (Tomcat setting aspire/devClock = true): moves the time for the
 * signed-in tester's own session, from the slider in the time bar.
 *   action=set   date (yyyy-MM-dd) + minute (minutes since midnight, 0-1439)
 *   action=real  back to the real time
 * On any other server this address does not exist (404).
 */
@WebServlet("/dev/clock")
public class DevClockServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!AppClock.isDevAllowed()) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        if ("set".equals(req.getParameter("action"))) {
            try {
                LocalDate date = LocalDate.parse(req.getParameter("date"));
                int minute = Integer.parseInt(req.getParameter("minute"));
                if (minute < 0 || minute >= 24 * 60) {
                    throw new NumberFormatException();
                }
                LocalDateTime wanted = date.atStartOfDay().plusMinutes(minute);
                java.time.Duration offset = ClockService.offsetFor(wanted);
                req.getSession().setAttribute(SessionKeys.DEV_CLOCK_OFFSET, offset);
                // As the real shift start would: start that shift's rosters (moved time).
                // Not for dates in the past (older than yesterday): no old rosters by surprise.
                if (!date.isBefore(LocalDate.now().minusDays(1))) {
                    AppClock.useOffset(offset);
                    try {
                        ShiftStartJob.startRunningShift(dataSource());
                    } finally {
                        AppClock.clearOffset();
                    }
                }
            } catch (DateTimeParseException | NumberFormatException | NullPointerException e) {
                // Bad input: leave the time as it was.
            }
        } else {
            req.getSession().removeAttribute(SessionKeys.DEV_CLOCK_OFFSET);
        }
        String back = safeBack(req.getParameter("back"));
        redirect(req, resp, back == null ? "/home" : followTheClock(back));
    }

    /**
     * A roster page's address names its date and shift, so coming back to it unchanged
     * would keep showing the old roster after the time moved (owner, 2026-12-01: "nothing
     * happens"). For the roster pages the date and shift are dropped: they then open the
     * shift running at the (moved) time. Other pages come back as they were.
     */
    static String followTheClock(String back) {
        if (!(back.startsWith("/roster/line?") || back.startsWith("/roster?"))) {
            return back;
        }
        int q = back.indexOf('?');
        StringBuilder kept = new StringBuilder();
        for (String part : back.substring(q + 1).split("&")) {
            if (part.isEmpty() || part.startsWith("date=") || part.startsWith("shift=")) {
                continue;
            }
            kept.append(kept.length() == 0 ? "?" : "&").append(part);
        }
        return back.substring(0, q) + kept;
    }
}
