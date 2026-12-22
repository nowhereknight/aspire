package com.ajinusa.aspire.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.sql.Connection;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.MultipartConfig;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;

import com.ajinusa.aspire.dao.ImportDao;
import com.ajinusa.aspire.model.EmployeeImportResult;
import com.ajinusa.aspire.service.AdpEmployeeImportService;
import com.ajinusa.aspire.service.AdpEmployeeParser;
import com.ajinusa.aspire.util.AppConfig;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.ReportFile;

/**
 * ADP employee import at /admin/import (ADMIN): upload the ADP employee report
 * (CSV), see the result and the recent runs (uploads and drop folder).
 *
 * The uploaded file is kept in memory only (never written to disk):
 * fileSizeThreshold above maxFileSize ensures that.
 */
@WebServlet("/admin/import")
@MultipartConfig(maxFileSize = AdpImportServlet.MAX_BYTES,
        maxRequestSize = AdpImportServlet.MAX_BYTES + 100_000,
        fileSizeThreshold = (int) AdpImportServlet.MAX_BYTES + 200_000)
public class AdpImportServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    /** Largest file accepted: 5 MB (about 450 employees is well under 100 KB). */
    static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final int MAX_FILE_NAME = 200;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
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
        // CSV or Excel (owner, 2026-12-21: ADP sends some reports as .xls); Excel becomes CSV text.
        if (!ReportFile.isAccepted(fileName)) {
            showPage(req, resp, null, Msg.of("import.mustBeReport"));
            return;
        }
        String text;
        try {
            text = ReportFile.text(fileName, readAll(part.getInputStream()));
        } catch (IOException e) {
            showPage(req, resp, null, Msg.of("import.badExcel"));
            return;
        }
        try {
            EmployeeImportResult result = new AdpEmployeeImportService(dataSource())
                    .importCsv(new StringReader(text), fileName, user(req).getEmployeeId(), "UPLOAD");
            showPage(req, resp, result, null);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void showPage(HttpServletRequest req, HttpServletResponse resp, EmployeeImportResult result, Msg error)
            throws ServletException, IOException {
        try (Connection conn = dataSource().getConnection()) {
            req.setAttribute("runs", new ImportDao().recent(conn, AdpEmployeeImportService.KIND, 10));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        req.setAttribute("result", result);
        req.setAttribute("error", error);
        req.setAttribute("folderImport", AppConfig.adpImportDir() != null);
        req.setAttribute("columns", String.join(", ", AdpEmployeeParser.REQUIRED_COLUMNS));
        req.setAttribute("deptDay", AdpEmployeeParser.DEPT_DAY);
        req.setAttribute("deptNight", AdpEmployeeParser.DEPT_NIGHT);
        render(req, resp, "admin/adp-import.jsp");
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
