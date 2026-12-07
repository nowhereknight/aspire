package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDateTime;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.CoverageService;
import com.ajinusa.aspire.service.IluoAnalysisService;
import com.ajinusa.aspire.service.VersatilityService;
import com.ajinusa.aspire.util.AppClock;

/**
 * ILUO analysis (owner, 2026-12-07; read only, everyone signed in; in Reports): /reports/iluo?area=&shift=
 * area = an area id, 0 = lines in no area, blank = all; shift = a shift code, blank = all.
 * Plant summary, then one section per team leader (and shift) with the lines they lead.
 */
@WebServlet("/reports/iluo")
public class IluoAnalysisServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String shift = req.getParameter("shift");
        shift = shift == null ? "" : shift.trim();
        Long areaId = longParam(req, "area");
        try {
            CoverageService coverage = new CoverageService(dataSource());
            req.setAttribute("shifts", coverage.shifts());
            req.setAttribute("areas", new VersatilityService(dataSource()).areas());
            req.setAttribute("shift", shift);
            req.setAttribute("areaId", areaId);
            req.setAttribute("result", new IluoAnalysisService(dataSource()).analyse(areaId, shift));
            req.setAttribute("levels", IluoAnalysisService.LEVELS);
            LocalDateTime now = LocalDateTime.now(AppClock.INSTANCE);
            req.setAttribute("printedAt", now.toLocalDate() + " " + String.format("%02d:%02d", now.getHour(), now.getMinute()));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "reports/iluo.jsp");
    }
}
