package com.ajinusa.aspire.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.MultipartConfig;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;

import com.ajinusa.aspire.dao.ImportDao;
import com.ajinusa.aspire.service.WarningImportService;
import com.ajinusa.aspire.service.WarningService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.TextDecoding;

/**
 * HR's attendance CSV at /warnings/import (owner, 2026-12-05; HR and ADMIN): upload the file,
 * see what it did and the recent runs. ?sample=1 downloads a sample file for testing. The file
 * is kept in memory only.
 */
@WebServlet("/warnings/import")
@MultipartConfig(maxFileSize = WarningImportServlet.MAX_BYTES,
        maxRequestSize = WarningImportServlet.MAX_BYTES + 100_000,
        fileSizeThreshold = (int) WarningImportServlet.MAX_BYTES + 200_000)
public class WarningImportServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;
    static final long MAX_BYTES = 5L * 1024 * 1024;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!WarningService.mayImport(user(req))) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        if ("1".equals(req.getParameter("sample"))) {
            try {
                byte[] csv = new WarningImportService(dataSource()).sampleCsv().getBytes(StandardCharsets.UTF_8);
                resp.setContentType("text/csv;charset=UTF-8");
                resp.setHeader("Content-Disposition", "attachment; filename=\"sample-attendance-warnings.csv\"");
                resp.setContentLength(csv.length);
                resp.getOutputStream().write(csv);
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        show(req, resp, null, null);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!WarningService.mayImport(user(req))) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        Part part;
        try {
            part = req.getPart("file");
        } catch (IllegalStateException e) {
            show(req, resp, null, Msg.of("import.tooLarge"));
            return;
        }
        if (part == null || part.getSize() == 0) {
            show(req, resp, null, Msg.of("import.chooseFile"));
            return;
        }
        String name = part.getSubmittedFileName() == null ? "" : part.getSubmittedFileName();
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1).trim();
        if (name.length() > 200) {
            name = name.substring(0, 200);
        }
        if (!name.toLowerCase().endsWith(".csv")) {
            show(req, resp, null, Msg.of("import.mustBeCsv"));
            return;
        }
        String text;
        try (InputStream in = part.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            text = TextDecoding.decode(out.toByteArray());
        }
        try {
            show(req, resp, new WarningImportService(dataSource())
                    .importCsv(new StringReader(text), name, user(req).getEmployeeId()), null);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void show(HttpServletRequest req, HttpServletResponse resp, WarningImportService.Result result, Msg error)
            throws ServletException, IOException {
        try (Connection conn = dataSource().getConnection()) {
            req.setAttribute("runs", new ImportDao().recent(conn, WarningImportService.KIND, 10));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        req.setAttribute("result", result);
        req.setAttribute("error", error);
        req.setAttribute("idNames", String.join(" / ", WarningImportService.ID_NAMES));
        req.setAttribute("dateNames", String.join(" / ", WarningImportService.DATE_NAMES));
        req.setAttribute("typeNames", String.join(" / ", WarningImportService.TYPE_NAMES));
        req.setAttribute("textNames", String.join(" / ", WarningImportService.TEXT_NAMES));
        render(req, resp, "warnings/import.jsp");
    }
}
