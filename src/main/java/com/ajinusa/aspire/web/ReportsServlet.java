package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDateTime;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.CoverageService;
import com.ajinusa.aspire.service.ReportService;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Read-only reports (Phase 6; everyone signed in):
 *   /reports/matrix?line=&shift=   line training matrix (printable, landscape)
 *   /reports/expiring?line=        certifications expiring soon or expired, by line
 * Without a line the matrix shows only the line picker; the expiring report shows every line.
 */
@WebServlet({"/reports/matrix", "/reports/expiring"})
public class ReportsServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        ReportService reports = new ReportService(dataSource());
        CoverageService coverage = new CoverageService(dataSource());
        Long lineId = longParam(req, "line");
        try {
            req.setAttribute("lines", coverage.mainLines());
            req.setAttribute("lineId", lineId);
            LocalDateTime now = LocalDateTime.now(AppClock.INSTANCE);
            req.setAttribute("printedAt", now.toLocalDate() + " " + String.format("%02d:%02d", now.getHour(), now.getMinute()));
            if ("/reports/matrix".equals(req.getServletPath())) {
                String shift = req.getParameter("shift");
                req.setAttribute("shifts", coverage.shifts());
                req.setAttribute("shift", shift == null ? "" : shift);
                if (lineId != null) {
                    req.setAttribute("matrix", reports.matrix(lineId, shift));
                }
                render(req, resp, "reports/matrix.jsp");
            } else {
                req.setAttribute("report", reports.expiring(lineId));
                render(req, resp, "reports/expiring.jsp");
            }
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }
}
