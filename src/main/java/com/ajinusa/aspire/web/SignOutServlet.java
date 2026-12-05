package com.ajinusa.aspire.web;

import java.io.IOException;

import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

/**
 * Sign out at /signout. POST only (with CSRF token), so a link on another
 * site cannot sign people out. (Copied from the uniform app.)
 */
@WebServlet("/signout")
public class SignOutServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        HttpSession session = req.getSession(false);
        if (session != null) {
            session.invalidate(); // throws away everything stored for this browser
        }
        resp.sendRedirect(req.getContextPath() + "/signin?signedout=1");
    }
}
