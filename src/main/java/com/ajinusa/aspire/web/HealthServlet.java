package com.ajinusa.aspire.web;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.naming.NamingException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import com.ajinusa.aspire.service.HealthCheck;
import com.ajinusa.aspire.util.Db;

/**
 * GET /health : plain-text "UP" (HTTP 200) or "DOWN" (HTTP 503) for IT monitoring.
 * No sign-in needed; it shows no data.
 */
@WebServlet("/health")
public class HealthServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = Logger.getLogger(HealthServlet.class.getName());

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        DataSource dataSource = null;
        try {
            dataSource = Db.lookup();
        } catch (NamingException e) {
            LOG.log(Level.WARNING, "Health check: JNDI lookup failed for " + Db.JNDI_NAME, e);
        }

        HealthCheck.Result result = HealthCheck.check(dataSource);

        resp.setStatus(result.ok ? HttpServletResponse.SC_OK : HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        resp.setContentType("text/plain");
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Cache-Control", "no-store");
        resp.getWriter().write(result.text);
    }
}
