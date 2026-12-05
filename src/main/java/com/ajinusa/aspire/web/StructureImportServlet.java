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
import com.ajinusa.aspire.model.ImportResult;
import com.ajinusa.aspire.service.StructureImportService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.TextDecoding;

/**
 * Structure CSV import at /admin/structure/import (ADMIN): upload a file,
 * see the result and the recent runs. ?template=1 downloads an empty file
 * with the right column headings.
 *
 * The uploaded file is kept in memory only (never written to disk):
 * fileSizeThreshold above maxFileSize ensures that.
 */
@WebServlet("/admin/structure/import")
@MultipartConfig(maxFileSize = StructureImportServlet.MAX_BYTES,
        maxRequestSize = StructureImportServlet.MAX_BYTES + 100_000,
        fileSizeThreshold = (int) StructureImportServlet.MAX_BYTES + 200_000)
public class StructureImportServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    /** Largest file accepted: 5 MB (about 600 stations is well under 100 KB). */
    static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final int MAX_FILE_NAME = 200;

    /** Column headings for the template (same names the import reads). */
    private static final String TEMPLATE =
            "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\r\n";

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        if ("1".equals(req.getParameter("template"))) {
            resp.setContentType("text/csv");
            resp.setCharacterEncoding("UTF-8");
            resp.setHeader("Content-Disposition", "attachment; filename=\"aspire-structure-template.csv\"");
            // Byte-order mark so Excel opens the file as UTF-8 (Korean names stay readable).
            resp.getOutputStream().write(("﻿" + TEMPLATE).getBytes(StandardCharsets.UTF_8));
            return;
        }
        showPage(req, resp, null, null);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        Part part;
        try {
            part = req.getPart("file");
        } catch (IllegalStateException e) {
            showPage(req, resp, null, Msg.of("import.tooLarge"));
            return;
        }
        if (part == null || part.getSize() == 0) {
            showPage(req, resp, null, Msg.of("import.chooseFile"));
            return;
        }
        String fileName = cleanFileName(part.getSubmittedFileName());
        if (!fileName.toLowerCase().endsWith(".csv")) {
            showPage(req, resp, null, Msg.of("import.mustBeCsv"));
            return;
        }
        String text = TextDecoding.decode(readAll(part.getInputStream()));
        try {
            ImportResult result = new StructureImportService(dataSource())
                    .importCsv(new StringReader(text), fileName, user(req).getEmployeeId(), "UPLOAD");
            showPage(req, resp, result, null);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void showPage(HttpServletRequest req, HttpServletResponse resp, ImportResult result, Msg error)
            throws ServletException, IOException {
        try (Connection conn = dataSource().getConnection()) {
            req.setAttribute("runs", new ImportDao().recent(conn, StructureImportService.KIND, 10));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        req.setAttribute("result", result);
        req.setAttribute("error", error);
        render(req, resp, "admin/structure-import.jsp");
    }

    private static byte[] readAll(InputStream in) throws IOException {
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = input.read(buffer)) != -1) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    /** Just the file's name (browsers may send a full path), shortened to fit the log. */
    private static String cleanFileName(String submitted) {
        String name = submitted == null ? "" : submitted;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1).trim();
        return name.length() > MAX_FILE_NAME ? name.substring(0, MAX_FILE_NAME) : name;
    }
}
