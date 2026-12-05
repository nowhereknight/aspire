package com.ajinusa.aspire.web;

import java.io.IOException;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.util.I18n;

/**
 * Refuses every POST that does not carry the session's CSRF token.
 * (Copied from the uniform app.) One exception: "Sign out" after the session
 * already timed out just goes to the sign-in page (there is nothing to sign out of).
 */
public class CsrfFilter implements Filter {

    @Override
    public void init(FilterConfig config) {
    }

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) req;
        HttpServletResponse resp = (HttpServletResponse) res;
        if ("POST".equalsIgnoreCase(request.getMethod()) && !Csrf.isValid(request)) {
            if ("/signout".equals(request.getServletPath()) && request.getSession(false) == null) {
                resp.sendRedirect(request.getContextPath() + "/signin");
                return;
            }
            resp.setStatus(HttpServletResponse.SC_FORBIDDEN);
            resp.setContentType("text/plain");
            resp.setCharacterEncoding("UTF-8");
            resp.getWriter().println(I18n.text((String) request.getAttribute("lang"), "csrf.expired"));
            return;
        }
        chain.doFilter(req, res);
    }

    @Override
    public void destroy() {
    }
}
