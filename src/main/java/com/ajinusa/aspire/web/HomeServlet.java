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
        // A look-menu choice made on another page (owner, 2026-12-11: the palette is on every page):
        // save it, then go back to that page.
        String back = safeBack(req.getParameter("back"));
        if (back != null && (req.getParameter("style") != null || req.getParameter("bg") != null
                || req.getParameter("tint") != null)) {
            try {
                homeStyle(req, user);
                homeBackground(req, user);
                plainTint(req, user);
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            redirect(req, resp, back);
            return;
        }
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
            // Quality defects waiting for this TL / SV (owner, 2026-12-11).
            req.setAttribute("qualityDue", new com.ajinusa.aspire.service.QualityService(dataSource()).dueForMe(user));

        } catch (SQLException e) {
            throw new ServletException(e);
        }
        try {
            req.setAttribute("homeStyle", homeStyle(req, user));
            String bg = homeBackground(req, user);
            req.setAttribute("homeBg", bg);
            req.setAttribute("homeBgPics", BACKGROUNDS.get(bg));
            req.setAttribute("homeBgGradient", GRADIENTS.contains(bg));
            req.setAttribute("homeBgChoices", BACKGROUND_CHOICES);
            plainTint(req, user);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "home.jsp");
    }

    /**
     * Home page style: 1 = "Simple icons" (group cards with line icons, default), 2 = "Picture list"
     * (the Shift overview cards and the owner's new 3D icons). Owner, 2026-12-10: the new 3D icons
     * became the "Picture list"; the old picture list and picture tiles were discarded, so an old
     * saved 3 (or a 3 / 4 in an address) now means 2. Picked with the small links at the bottom
     * (?style=). Saved on the person (employee.home_style; owner, 2026-12-04: still that style at
     * the next sign-in) and kept in the session so the database is read once per sign-in.
     */
    private String homeStyle(HttpServletRequest req, CurrentUser user) throws SQLException {
        String asked = retired(req.getParameter("style"));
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
            saved = retired(new com.ajinusa.aspire.dao.EmployeeDao().homeStyle(conn, user.getEmployeeId()));
        }
        String style = isStyle(saved) ? saved : "1";
        req.getSession().setAttribute("homeStyle", style);
        return style;
    }

    /**
     * Home page backgrounds (owner, 2026-12-10): "1" to "3" = a picture style ("0" = Plain, see PLAIN),
     * a set of pictures that take turns behind the cards (js/home-background.js). Only style 1
     * ("Factory photos", /img/bg/style1, web copies of design/background/Style 1) exists so far; a
     * new style = its pictures under /img/bg/styleN, a line here and its name home.bgN in the
     * message files. Default = style 1 (the owner wanted to try it). Saved on the person like the
     * home page style (employee.home_background).
     */
    static final java.util.Map<String, java.util.List<String>> BACKGROUNDS;
    static {
        java.util.Map<String, java.util.List<String>> m = new java.util.LinkedHashMap<>();
        m.put("1", java.util.Arrays.asList("/img/bg/style1/factory-1.jpg", "/img/bg/style1/factory-2.jpg",
                "/img/bg/style1/factory-3.jpg", "/img/bg/style1/factory-4.jpg", "/img/bg/style1/factory-5.jpg"));
        BACKGROUNDS = java.util.Collections.unmodifiableMap(m);
    }
    static final String DEFAULT_BACKGROUND = "1";

    /**
     * Gradient backgrounds (owner, 2026-12-10: "let's try gradient background"): no pictures, a colour
     * gradient drawn by CSS (.home-bg.grad-N in css/app.css). "4" = Sky, "5" = Sunrise, "6" = Navy,
     * "7" = Magic hour orange, "8" = Magic hour purple, "9" = Sky glass (the Sky variant in a "liquid glass"
     * look: light blue backdrop with drifting light, frosted see-through cards; owner, 2026-12-10).
     */
    static final java.util.List<String> GRADIENTS = java.util.Arrays.asList("0", "4", "5", "6", "7", "8", "9");

    /**
     * "Plain" (owner, 2026-12-11; brought back as a whole new look, code "0"): plain white page, grey round
     * tiles, black text, status colours from the owner's palette (red, orange, yellow, green, blue, grey).
     * Unlike the other backgrounds it restyles EVERY page: top.jspf puts class "look-plain" on the body
     * (CSS block "Plain look" at the end of css/app.css).
     */
    static final String PLAIN = "0";

    /** The choices offered: Plain first, then every picture style that exists, then the gradients. */
    static final java.util.List<String> BACKGROUND_CHOICES;
    static {
        java.util.List<String> c = new java.util.ArrayList<>();
        c.add(PLAIN);
        c.addAll(BACKGROUNDS.keySet());
        for (String g : GRADIENTS) {
            if (!PLAIN.equals(g)) {
                c.add(g);
            }
        }
        BACKGROUND_CHOICES = java.util.Collections.unmodifiableList(c);
    }

    static boolean isBackground(String s) {
        return BACKGROUNDS.containsKey(s) || GRADIENTS.contains(s);
    }

    /** Same pattern as homeStyle: ?bg= picks and saves; else the session; else the saved choice. */
    private String homeBackground(HttpServletRequest req, CurrentUser user) throws SQLException {
        String asked = req.getParameter("bg");
        if (isBackground(asked)) {
            Object kept = req.getSession().getAttribute("homeBg");
            if (!asked.equals(kept)) {
                try (java.sql.Connection conn = dataSource().getConnection()) {
                    new com.ajinusa.aspire.dao.EmployeeDao().setHomeBackground(conn, user.getEmployeeId(), asked);
                }
            }
            req.getSession().setAttribute("homeBg", asked);
            return asked;
        }
        Object kept = req.getSession().getAttribute("homeBg");
        if (kept instanceof String && isBackground((String) kept)) {
            return (String) kept;
        }
        String saved;
        try (java.sql.Connection conn = dataSource().getConnection()) {
            saved = new com.ajinusa.aspire.dao.EmployeeDao().homeBackground(conn, user.getEmployeeId());
        }
        String bg = isBackground(saved) ? saved : DEFAULT_BACKGROUND;
        req.getSession().setAttribute("homeBg", bg);
        return bg;
    }

    /**
     * The Plain look's page colour (owner's list, 2026-12-11): code -> colour. White is the default; with
     * any other colour the grey tiles turn white (CSS body.look-plain.tint-CODE). Saved on the person
     * (employee.plain_tint), kept in the session as "plainTint"; offered in the look menu while Plain is on.
     */
    static final java.util.Map<String, String> TINTS;
    static {
        java.util.Map<String, String> m = new java.util.LinkedHashMap<>();
        m.put("WHITE", "#FFFFFF");
        m.put("CLOUD", "#E5E9EF");
        m.put("SKY", "#CDDFF4");
        m.put("LAVENDER", "#DDD0F0");
        m.put("SAGE", "#D5E5D9");
        m.put("SAND", "#EDE0CA");
        TINTS = java.util.Collections.unmodifiableMap(m);
    }
    static final String DEFAULT_TINT = "WHITE";

    static boolean isTint(String s) {
        return s != null && TINTS.containsKey(s);
    }

    /** ?tint= picks and saves (and switches the look to Plain); else the session; else the saved one. */
    private void plainTint(HttpServletRequest req, CurrentUser user) throws SQLException {
        String asked = req.getParameter("tint");
        if (isTint(asked)) {
            try (java.sql.Connection conn = dataSource().getConnection()) {
                com.ajinusa.aspire.dao.EmployeeDao emp = new com.ajinusa.aspire.dao.EmployeeDao();
                emp.setPlainTint(conn, user.getEmployeeId(), asked);
                // Always saved (another session may have changed the look meanwhile).
                emp.setHomeBackground(conn, user.getEmployeeId(), PLAIN);
                req.getSession().setAttribute("homeBg", PLAIN);
                req.setAttribute("homeBg", PLAIN);
            }
            req.getSession().setAttribute("plainTint", asked);
            return;
        }
        if (req.getSession().getAttribute("plainTint") instanceof String) {
            return;
        }
        String saved;
        try (java.sql.Connection conn = dataSource().getConnection()) {
            saved = new com.ajinusa.aspire.dao.EmployeeDao().plainTint(conn, user.getEmployeeId());
        }
        req.getSession().setAttribute("plainTint", isTint(saved) ? saved : DEFAULT_TINT);
    }

    /** Styles 3 (picture tiles) and 4 (the 3D preview) were retired on 2026-12-10: both become 2. */
    static String retired(String s) {
        return "3".equals(s) || "4".equals(s) ? "2" : s;
    }

    static boolean isStyle(String s) {
        return "1".equals(s) || "2".equals(s);
    }
}
