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
            req.setAttribute("devClock", com.ajinusa.aspire.util.AppClock.isDevAllowed());
            req.setAttribute("clockMoved", com.ajinusa.aspire.util.AppClock.isMoved());
        }
        req.getRequestDispatcher("/WEB-INF/jsp/" + jsp).forward(req, resp);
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
