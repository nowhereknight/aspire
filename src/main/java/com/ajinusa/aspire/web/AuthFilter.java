package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.naming.NamingException;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.service.AuthService;
import com.ajinusa.aspire.util.Db;

/**
 * Guards every page except sign-in, /health and the CSS/JS/image files.
 *
 * The session holds only the employee_id. On EVERY request this filter
 * re-reads the employee from the database, so someone who was terminated,
 * lost their role or had their password removed is signed out on their next
 * click. Individual pages still check roles (e.g. ADMIN only) on the server.
 */
public class AuthFilter implements Filter {

    private AuthService authService;

    @Override
    public void init(FilterConfig config) throws ServletException {
        try {
            authService = new AuthService(Db.lookup());
        } catch (NamingException e) {
            throw new ServletException("Database connection " + Db.JNDI_NAME + " is not configured", e);
        }
    }

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) req;
        HttpServletResponse response = (HttpServletResponse) res;

        if (isPublic(request.getServletPath())) {
            chain.doFilter(req, res);
            return;
        }

        HttpSession session = request.getSession(false);
        Long employeeId = session == null ? null : (Long) session.getAttribute(SessionKeys.USER_ID);

        CurrentUser user;
        try {
            user = authService.loadUser(employeeId);
        } catch (SQLException e) {
            throw new ServletException("Could not check sign-in", e);
        }

        if (user == null) {
            if (session != null && employeeId != null) {
                session.invalidate(); // was signed in, but is no longer allowed
            }
            response.sendRedirect(request.getContextPath() + "/signin");
            return;
        }

        request.setAttribute(SessionKeys.USER_ATTR, user);
        Csrf.prepare(request); // every page has forms (at least "Sign out")
        // Pages show personal data: never let the browser keep a copy (shared tablets).
        response.setHeader("Cache-Control", "no-store");
        chain.doFilter(req, res);
    }

    /** Pages anyone may open without signing in. */
    static boolean isPublic(String servletPath) {
        return "/signin".equals(servletPath)
                || "/health".equals(servletPath)
                || "/favicon.ico".equals(servletPath)
                || servletPath.startsWith("/css/")
                || servletPath.startsWith("/js/")
                || servletPath.startsWith("/img/");
    }

    @Override
    public void destroy() {
    }
}
