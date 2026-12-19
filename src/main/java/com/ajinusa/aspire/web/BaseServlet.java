package com.ajinusa.aspire.web;

import java.io.IOException;

import javax.naming.NamingException;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.util.Db;

/**
 * Common base for every signed-in page. AuthFilter has already checked that
 * someone is signed in; pages for ADMIN only must also call requireAdmin().
 * Servlets stay thin: read the form, call a service, show a JSP.
 */
public abstract class BaseServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    private transient DataSource dataSource;

    @Override
    public void init() throws ServletException {
        try {
            dataSource = Db.lookup();
        } catch (NamingException e) {
            throw new ServletException("Database connection " + Db.JNDI_NAME + " is not configured", e);
        }
    }

    protected DataSource dataSource() {
        return dataSource;
    }

    /** The signed-in person (set by AuthFilter; never taken from the browser). */
    protected CurrentUser user(HttpServletRequest req) {
        return (CurrentUser) req.getAttribute(SessionKeys.USER_ATTR);
    }

    /**
     * True if the user is an ADMIN. Otherwise sends "403 Forbidden" and
     * returns false; the caller must then stop.
     */
    protected boolean requireAdmin(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        if (user(req).isAdmin()) {
            return true;
        }
        resp.sendError(HttpServletResponse.SC_FORBIDDEN);
        return false;
    }

    /** Shows a JSP from /WEB-INF/jsp/, with any one-time message. */
    protected void render(HttpServletRequest req, HttpServletResponse resp, String jsp)
            throws ServletException, IOException {
        Flash.moveToRequest(req);
        // The time bar under the menu (signed-in pages): now, the running shift, how far in.
        if (user(req) != null) {
            if (req.getAttribute("moment") == null) { // some pages work it out themselves
                try {
                    req.setAttribute("moment", new com.ajinusa.aspire.service.ClockService(dataSource()).now());
                } catch (java.sql.SQLException e) {
                    throw new ServletException(e);
                }
            }
            req.setAttribute("devClock", devTools(req));
            req.setAttribute("clockMoved", com.ajinusa.aspire.util.AppClock.isMoved());
            req.setAttribute("weather", weather(req));
            // The look menu on every page (owner, 2026-12-11; jspf/look-menu.jspf): the background
            // choices, and this page's address so a choice comes back here.
            req.setAttribute("lookChoices", HomeServlet.BACKGROUND_CHOICES);
            req.setAttribute("lookTints", HomeServlet.TINTS);
            // The person's saved look, read once per sign-in even when the first page is not home
            // (the motif at the top of the page and the menu's current choice need it).
            javax.servlet.http.HttpSession session = req.getSession();
            if (!(session.getAttribute("homeBg") instanceof String)) {
                try (java.sql.Connection conn = dataSource().getConnection()) {
                    com.ajinusa.aspire.dao.EmployeeDao emp = new com.ajinusa.aspire.dao.EmployeeDao();
                    String bg = emp.homeBackground(conn, user(req).getEmployeeId());
                    session.setAttribute("homeBg", HomeServlet.isBackground(bg) ? bg : HomeServlet.DEFAULT_BACKGROUND);
                    String tint = emp.plainTint(conn, user(req).getEmployeeId());
                    session.setAttribute("plainTint", HomeServlet.isTint(tint) ? tint : HomeServlet.DEFAULT_TINT);
                    if (!(session.getAttribute("homeStyle") instanceof String)) {
                        String st = HomeServlet.retired(emp.homeStyle(conn, user(req).getEmployeeId()));
                        session.setAttribute("homeStyle", HomeServlet.isStyle(st) ? st : "1");
                    }
                } catch (java.sql.SQLException e) {
                    throw new ServletException(e);
                }
            }
            if ("GET".equals(req.getMethod())) {
                String path = req.getServletPath() + (req.getPathInfo() == null ? "" : req.getPathInfo());
                String q = req.getQueryString();
                req.setAttribute("lookBack", q == null ? path : path + "?" + q);
            } else {
                req.setAttribute("lookBack", req.getServletPath());
            }
        }
        req.getRequestDispatcher("/WEB-INF/jsp/" + jsp).forward(req, resp);
    }

    /**
     * The testing tools ("Test time" and the weather preview): development servers only
     * (aspire/devClock), for anyone signed in (owner, 2026-12-10: kept for every tester, not ADMIN only).
     */
    protected boolean devTools(HttpServletRequest req) {
        return com.ajinusa.aspire.util.AppClock.isDevAllowed() && user(req) != null;
    }

    /**
     * The weather for the side bar time card (owner, 2026-12-10), or null. Dev servers only
     * (devTools): ?wx=night-rain previews a kind for the tester's session (?wx=off = back to
     * the real weather), so every picture can be checked without the weather service.
     */
    private com.ajinusa.aspire.model.Weather weather(HttpServletRequest req) {
        java.time.Instant now = java.time.Instant.now();
        if (devTools(req)) {
            String asked = req.getParameter("wx");
            if (asked != null) {
                if (com.ajinusa.aspire.service.WeatherService.sample(asked, now) != null) {
                    req.getSession().setAttribute("devWeather", asked);
                } else {
                    req.getSession().removeAttribute("devWeather");
                }
            }
            Object kept = req.getSession().getAttribute("devWeather");
            if (kept instanceof String) {
                return com.ajinusa.aspire.service.WeatherService.sample((String) kept, now);
            }
        }
        return com.ajinusa.aspire.service.WeatherService.current(now);
    }

    /**
     * A "come back here afterwards" address sent by a page: only an address inside this
     * app ("/roster/line?..."), never another site; null if missing or not acceptable.
     */
    protected static String safeBack(String back) {
        if (back == null || !back.startsWith("/") || back.startsWith("//") || back.contains("\\")
                || back.contains("\r") || back.contains("\n") || back.length() > 500) {
            return null;
        }
        return back;
    }

    /** Sends the browser to another page of this app (after a save). */
    protected void redirect(HttpServletRequest req, HttpServletResponse resp, String path) throws IOException {
        resp.sendRedirect(req.getContextPath() + path);
    }

    /** A whole-number request parameter, or null if missing or not a number. */
    protected static Long longParam(HttpServletRequest req, String name) {
        String v = req.getParameter(name);
        if (v == null) {
            return null;
        }
        try {
            return Long.valueOf(v.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** True if a checkbox was ticked (value "Y"). */
    protected static boolean checked(HttpServletRequest req, String name) {
        return "Y".equals(req.getParameter(name));
    }
}
