package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.naming.NamingException;
import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import com.ajinusa.aspire.model.SignInResult;
import com.ajinusa.aspire.service.AuthService;
import com.ajinusa.aspire.util.Db;
import com.ajinusa.aspire.util.Msg;

/**
 * Sign-in page at /signin. GET shows the form; POST checks the employee ID
 * and password (rules in AuthService).
 */
@WebServlet("/signin")
public class SignInServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final String VIEW = "/WEB-INF/jsp/signin.jsp";

    private transient AuthService authService;

    @Override
    public void init() throws ServletException {
        try {
            authService = new AuthService(Db.lookup());
        } catch (NamingException e) {
            throw new ServletException("Database connection " + Db.JNDI_NAME + " is not configured", e);
        }
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (alreadySignedIn(req) || rememberedNow(req, resp)) {
            resp.sendRedirect(req.getContextPath() + "/home");
            return;
        }
        showForm(req, resp, null, null);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        // (CsrfFilter has already checked the form token.)
        String employeeId = req.getParameter("employeeId");
        String password = req.getParameter("password");

        SignInResult result;
        int idleSeconds;
        try {
            result = authService.signIn(employeeId, password, req.getRemoteAddr());
            idleSeconds = authService.idleTimeoutSeconds();
        } catch (SQLException e) {
            throw new ServletException("Sign-in failed", e);
        }

        switch (result.getOutcome()) {
            case COOLDOWN:
                showForm(req, resp, Msg.of("signin.cooldown", result.getWaitMinutes()), employeeId);
                return;
            case INACTIVE:
                showForm(req, resp, Msg.of("signin.noAccess"), employeeId);
                return;
            case FAILED:
                // One message for every failure, so nobody can tell which IDs exist.
                showForm(req, resp, Msg.of("signin.failed"), employeeId);
                return;
            default:
                break;
        }

        AuthFilter.startSession(req, result.getEmployeeId(), idleSeconds);
        // "Remember me" ticked (owner, 2026-12-21): this browser stays signed in for one day,
        // even after the idle timeout or closing the browser. Not ticked: an older token of
        // this browser is forgotten, so only this sign-in counts.
        try {
            String old = RememberCookie.read(req);
            authService.forget(old);
            if ("1".equals(req.getParameter("remember"))) {
                String token = authService.remember(result.getEmployeeId());
                RememberCookie.set(req, resp, token, AuthService.REMEMBER_SECONDS);
            } else if (old != null) {
                RememberCookie.clear(req, resp);
            }
        } catch (SQLException e) {
            throw new ServletException("Sign-in failed", e);
        }
        resp.sendRedirect(req.getContextPath() + "/home");
    }

    /** Signed in again from a "Remember me" cookie (a bad one is removed). */
    private boolean rememberedNow(HttpServletRequest req, HttpServletResponse resp) throws ServletException {
        String token = RememberCookie.read(req);
        if (token == null) {
            return false;
        }
        try {
            Long id = authService.signInRemembered(token, req.getRemoteAddr());
            if (id == null || authService.loadUser(id) == null) {
                RememberCookie.clear(req, resp);
                return false;
            }
            AuthFilter.startSession(req, id, authService.idleTimeoutSeconds());
            return true;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void showForm(HttpServletRequest req, HttpServletResponse resp, Msg error, String employeeId)
            throws ServletException, IOException {
        Csrf.prepare(req);
        req.setAttribute("error", error);
        req.setAttribute("employeeId", employeeId); // re-filled in the form; the password never is
        resp.setHeader("Cache-Control", "no-store");
        req.getRequestDispatcher(VIEW).forward(req, resp);
    }

    private boolean alreadySignedIn(HttpServletRequest req) throws ServletException {
        HttpSession session = req.getSession(false);
        if (session == null || session.getAttribute(SessionKeys.USER_ID) == null) {
            return false;
        }
        try {
            return authService.loadUser((Long) session.getAttribute(SessionKeys.USER_ID)) != null;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }
}
