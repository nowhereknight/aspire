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

import com.ajinusa.aspire.service.AuthService;
import com.ajinusa.aspire.util.Db;

/**
 * Sign out at /signout. POST only (with CSRF token), so a link on another
 * site cannot sign people out. (Copied from the uniform app.) Also forgets
 * this browser's "Remember me" sign-in (owner, 2026-12-21).
 */
@WebServlet("/signout")
public class SignOutServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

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
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
        String token = RememberCookie.read(req);
        if (token != null) {
            try {
                authService.forget(token);
            } catch (SQLException e) {
                throw new ServletException("Sign-out failed", e);
            }
            RememberCookie.clear(req, resp);
        }
        HttpSession session = req.getSession(false);
        if (session != null) {
            session.invalidate(); // throws away everything stored for this browser
        }
        resp.sendRedirect(req.getContextPath() + "/signin?signedout=1");
    }
}
