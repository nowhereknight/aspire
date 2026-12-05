package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.ShiftMoment;
import com.ajinusa.aspire.service.ClockService;
import com.ajinusa.aspire.service.RosterService;
import com.ajinusa.aspire.util.UserException;

/**
 * Daily rosters at /roster?date=&shift= : the main lines this person leads on that
 * shift (ADMIN and QUALITY: all), each with its roster status for that date.
 * Defaults: today, and the first shift the person leads a line on.
 */
@WebServlet("/roster")
public class RosterListServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        RosterService service = new RosterService(dataSource());
        try {
            // Defaults: the running shift (if this person works it, or sees everything),
            // on its work date (a night shift after midnight is still yesterday's).
            ShiftMoment now = new ClockService(dataSource()).now();
            req.setAttribute("moment", now);
            String shift = req.getParameter("shift");
            if (shift == null || shift.isEmpty()) {
                shift = now.getShift() != null && runsShift(user(req), now.getShiftCode())
                        ? now.getShiftCode() : service.defaultShift(user(req));
            }
            LocalDate date = date(req, shift != null && shift.equals(now.getShiftCode())
                    ? now.getWorkDate() : service.today());
            req.setAttribute("date", date.toString());
            req.setAttribute("shift", shift);
            req.setAttribute("shifts", service.shifts());
            // Area pictures (owner, 2026-12-01): shown open; pointing at (or tapping) a line
            // shows its roster status and an "Open roster" button. My areas first; only
            // areas whose picture has been uploaded.
            java.util.List<?> areaLayouts = new com.ajinusa.aspire.service.LayoutService(dataSource())
                    .areaLayouts(user(req).getLineIds());
            req.setAttribute("areaLayouts", areaLayouts);
            CurrentUser user = user(req);
            boolean everyone = user.isAdmin() || user.isQuality();
            // The table lists the lines this person leads (ADMIN/QUALITY: all); the pictures
            // can show any line, so their status is worked out for every main line.
            java.util.List<RosterService.OverviewRow> all =
                    service.overview(user, date, shift, !areaLayouts.isEmpty());
            java.util.List<RosterService.OverviewRow> rows = new java.util.ArrayList<RosterService.OverviewRow>();
            java.util.Map<Long, RosterService.OverviewRow> status = new java.util.HashMap<Long, RosterService.OverviewRow>();
            for (RosterService.OverviewRow r : all) {
                status.put(r.getLine().getLineId(), r);
                // A line sharing its crew is on the other line's roster row (Phase 7).
                if ((r.isCanEdit() || everyone) && !r.isBundled()) {
                    rows.add(r);
                }
            }
            req.setAttribute("rows", rows);
            req.setAttribute("lineStatus", status);
            // Clock-ins (Phase 5): who clocked in but is on no roster yet (GREY flag).
            req.setAttribute("clockIns", service.clockIns(date, shift));
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "roster/list.jsp");
    }

    /** True if this person sees every line (ADMIN, QUALITY) or leads a line on this shift. */
    private static boolean runsShift(CurrentUser user, String shift) {
        if (user.isAdmin() || user.isQuality()) {
            return true;
        }
        for (Long lineId : user.getLineIds()) {
            if (user.leads(lineId, shift)) {
                return true;
            }
        }
        return false;
    }

    /** The "date" parameter (yyyy-MM-dd), or the given default if missing or not a date. */
    static LocalDate date(HttpServletRequest req, LocalDate fallback) {
        String v = req.getParameter("date");
        if (v == null || v.trim().isEmpty()) {
            return fallback;
        }
        try {
            return LocalDate.parse(v.trim());
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }
}
