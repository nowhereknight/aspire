package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.ShiftMoment;
import com.ajinusa.aspire.service.ClockService;

/** Home page after sign-in (also the app's start address "/"). */
@WebServlet(urlPatterns = {"", "/home"})
public class HomeServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        try {
            // Now (time bar) and the red alarm for rosters not confirmed in time.
            ShiftMoment moment = new ClockService(dataSource()).now();
            req.setAttribute("moment", moment);
            // "Needs attention" (owner, 2026-12-04: HOME PAGE ONLY): the TL/SV's rosters on the
            // running shift that are overdue, or have an empty spot or someone absent.
            if (user.isTl() || user.isSv()) {
                com.ajinusa.aspire.service.RosterService rosters =
                        new com.ajinusa.aspire.service.RosterService(dataSource());
                req.setAttribute("lateRosters", rosters.lateRosters(user, moment));
                java.util.List<com.ajinusa.aspire.service.RosterService.OverviewRow> alerts =
                        new java.util.ArrayList<com.ajinusa.aspire.service.RosterService.OverviewRow>(
                                rosters.alertRosters(user, moment));
                // Worst first.
                alerts.sort((a, b) -> (b.getEmptyCount() + b.getAbsentCount())
                        - (a.getEmptyCount() + a.getAbsentCount()));
                req.setAttribute("alertRosters", alerts);
                // "Congratulations, no alerts" (owner, 2026-12-04): nothing above, and this
                // person does run at least one line on the shift running now.
                boolean runsALine = false;
                if (moment.getShift() != null) {
                    for (com.ajinusa.aspire.service.RosterService.OverviewRow r
                            : rosters.overview(user, moment.getWorkDate(), moment.getShiftCode())) {
                        runsALine |= r.isCanEdit() && !r.isBundled();
                    }
                }
                req.setAttribute("attentionOk", runsALine && alerts.isEmpty()
                        && ((java.util.List<?>) req.getAttribute("lateRosters")).isEmpty());
                // Attendance list card (owner, 2026-12-05): "Marked 12 of 40" on their rosters.
                if (runsALine) {
                    req.setAttribute("attHome", new com.ajinusa.aspire.service.AttendanceService(dataSource()).list(user));
                }
            }
            // Overtime (Phase 8): stayers leaving within the hour / left with nobody placed.
            req.setAttribute("otHome", new com.ajinusa.aspire.service.OvertimeService(dataSource())
                    .homeFlags(user, moment));
            // Warnings waiting for this SV to serve (owner, 2026-12-05).
            req.setAttribute("warningsToServe", new com.ajinusa.aspire.service.WarningService(dataSource())
                    .toServeCount(user));
            // New-hire follow-ups this TL / SV may write now (owner, 2026-12-05).
            // Owner, 2026-12-07: the list itself feeds the "New-hire follow-ups" card and its pop-up.
            java.util.List<com.ajinusa.aspire.service.HireService.Due> hireDue =
                    new com.ajinusa.aspire.service.HireService(dataSource()).dueList(user);
            req.setAttribute("hireDue", hireDue);
            req.setAttribute("hiresDue", hireDue.size());
            req.setAttribute("hireRatings", com.ajinusa.aspire.model.HireFollowup.RATINGS);

        } catch (SQLException e) {
            throw new ServletException(e);
        }
        try {
            req.setAttribute("homeStyle", homeStyle(req, user));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "home.jsp");
    }

    /**
     * Home page style (owner, 2026-12-04, trying three designs): 1 = group cards with simple
     * icons (default), 2 = group cards with the 3D pictures, 3 = picture tiles (the earlier
     * design). Picked with the small links at the bottom (?style=). Saved on the person
     * (employee.home_style; owner, 2026-12-04: still that style at the next sign-in) and kept
     * in the session so the database is read once per sign-in.
     */
    private String homeStyle(HttpServletRequest req, CurrentUser user) throws SQLException {
        String asked = req.getParameter("style");
        if (isStyle(asked)) {
            Object kept = req.getSession().getAttribute("homeStyle");
            if (!asked.equals(kept)) {
                try (java.sql.Connection conn = dataSource().getConnection()) {
                    new com.ajinusa.aspire.dao.EmployeeDao().setHomeStyle(conn, user.getEmployeeId(), asked);
                }
            }
            req.getSession().setAttribute("homeStyle", asked);
            return asked;
        }
        Object kept = req.getSession().getAttribute("homeStyle");
        if (kept instanceof String) {
            return (String) kept;
        }
        String saved;
        try (java.sql.Connection conn = dataSource().getConnection()) {
            saved = new com.ajinusa.aspire.dao.EmployeeDao().homeStyle(conn, user.getEmployeeId());
        }
        String style = isStyle(saved) ? saved : "1";
        req.getSession().setAttribute("homeStyle", style);
        return style;
    }

    private static boolean isStyle(String s) {
        return "1".equals(s) || "2".equals(s) || "3".equals(s);
    }
}
