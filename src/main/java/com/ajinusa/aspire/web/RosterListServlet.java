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
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Daily rosters at /roster?date=&shift= : the main lines this person leads on that
 * shift (ADMIN and QUALITY: all), each with its roster status for that date.
 * Defaults: today, and the first shift the person leads a line on.
 */
@WebServlet("/roster")
public class RosterListServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;
    /** Session: lines of a bulk "Starting now" with gaps (ask OK) / below the minimum (refused). */
    private static final String BULK_GAPS = "rosterBulkGaps";
    private static final String BULK_TOO_LOW = "rosterBulkTooLow";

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
            // Bulk "Starting now" (owner, 2026-12-10): lines that need a word come back in a pop-up, once.
            javax.servlet.http.HttpSession session = req.getSession(false);
            if (session != null && session.getAttribute(BULK_GAPS) != null) {
                req.setAttribute("bulkGaps", session.getAttribute(BULK_GAPS));
                req.setAttribute("bulkTooLow", session.getAttribute(BULK_TOO_LOW));
                session.removeAttribute(BULK_GAPS);
                session.removeAttribute(BULK_TOO_LOW);
            }
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "roster/list.jsp");
    }

    /**
     * Several lines ticked on the list (owner, 2026-12-10): action "starts" = "Starting now",
     * "notRunning" = "Line won’t start now", for the date + shift shown. Back to the same list.
     */
    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        RosterService service = new RosterService(dataSource());
        String shift = req.getParameter("shift");
        LocalDate date = date(req, null);
        String back = "/roster" + (date == null || shift == null ? ""
                : "?date=" + date + "&shift=" + java.net.URLEncoder.encode(shift, "UTF-8"));
        try {
            String action = req.getParameter("action");
            if (date == null || shift == null
                    || !("starts".equals(action) || "notRunning".equals(action) || "startGaps".equals(action))) {
                throw new UserException("error.invalidInput");
            }
            // "startGaps" = OK to start these rosters with their gaps (second step of "Starting now").
            boolean gapsOk = "startGaps".equals(action);
            java.util.List<Long> ids = ids(req, gapsOk ? "roster" : "line");
            if (ids.isEmpty()) {
                throw new UserException("roster.bulkPickLines");
            }
            boolean runs = !"notRunning".equals(action);
            RosterService.BulkRunResult r = gapsOk ? service.confirmMany(user(req), ids)
                    : service.setRunningMany(user(req), ids, date, shift, runs);
            if (!r.getGaps().isEmpty() || !r.getTooLow().isEmpty()) {
                req.getSession().setAttribute(BULK_GAPS, new java.util.ArrayList<RosterService.BulkLine>(r.getGaps()));
                req.getSession().setAttribute(BULK_TOO_LOW,
                        new java.util.ArrayList<RosterService.BulkLine>(r.getTooLow()));
            }
            if (!r.getFailed().isEmpty()) {
                // Each refused line with its reason, in the visitor's language.
                Messages t = (Messages) req.getAttribute("t");
                java.util.List<String> why = new java.util.ArrayList<String>();
                for (java.util.Map.Entry<String, com.ajinusa.aspire.util.Msg> f : r.getFailed().entrySet()) {
                    String text = t == null ? f.getValue().getKey() : java.text.MessageFormat.format(
                            t.get(f.getValue().getKey()), f.getValue().getArgs());
                    why.add(f.getKey() + ": " + text);
                }
                Flash.setError(req, Msg.of("roster.bulkSome", r.getChanged().size(), String.join(" | ", why)));
            } else {
                Flash.set(req, Msg.of(runs ? "roster.bulkStarted" : "roster.bulkNotRunning",
                        r.getChanged().size(), r.getUnchanged().size()));
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, back);
    }

    /** The ids sent in a parameter (bad values ignored; the server checks every one anyway). */
    private static java.util.List<Long> ids(HttpServletRequest req, String name) {
        java.util.List<Long> ids = new java.util.ArrayList<Long>();
        String[] picked = req.getParameterValues(name);
        if (picked != null) {
            for (String p : picked) {
                try {
                    ids.add(Long.parseLong(p.trim()));
                } catch (NumberFormatException e) {
                    // ignore
                }
            }
        }
        return ids;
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
