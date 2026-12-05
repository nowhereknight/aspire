package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.CertificationService;

/**
 * A signature picture at /certs/signature?id= (owner, 2026-12-01), shown on the
 * certification pages and printed records. Anyone signed in may see it (as they may
 * see the certification). A signature never changes, so the browser may keep it.
 */
@WebServlet("/certs/signature")
public class SignatureImageServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long id = longParam(req, "id");
        if (id == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        byte[] png;
        try {
            png = new CertificationService(dataSource()).signatureImage(id);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        if (png == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        resp.setContentType("image/png");
        resp.setHeader("X-Content-Type-Options", "nosniff");
        resp.setHeader("Cache-Control", "private, max-age=86400");
        resp.setContentLength(png.length);
        resp.getOutputStream().write(png);
    }
}
