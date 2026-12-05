package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.ShiftMoment;
import com.ajinusa.aspire.service.ClockService;
import com.ajinusa.aspire.service.CoverageService;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Coverage finder at /coverage?line= (Phase 5; everyone signed in). Owner, 2026-12-02:
 * pick a LINE (no section, date or shift boxes); it shows every section of the line and
 * its sublines, always for today and the shift running now (work date: a night shift
 * after midnight is still the previous day's).
 * ?section= (from the roster's and the risk list's "Find cover") opens that section's
 * line with that section opened.
 */
@WebServlet("/coverage")
public class CoverageServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CoverageService service = new CoverageService(dataSource());
        try {
            ShiftMoment now = new ClockService(dataSource()).now();
            String shift = now.getShiftCode() != null ? now.getShiftCode() : service.shifts().get(0).getCode();
            LocalDate date = now.getShiftCode() != null ? now.getWorkDate() : LocalDate.now(AppClock.INSTANCE);
            req.setAttribute("moment", now);
            req.setAttribute("date", date.toString());
            req.setAttribute("lines", service.mainLines());

            Long sectionId = longParam(req, "section");
            Long lineId = longParam(req, "line");
            if (lineId == null && sectionId != null) {
                lineId = service.lineOfSection(sectionId);
            }
            // "Currently present" (owner, 2026-12-04): list only the people at work now.
            boolean presentOnly = "1".equals(req.getParameter("present"));
            req.setAttribute("presentOnly", presentOnly);
            if (lineId != null) {
                CoverageService.LineCoverage lc = service.forLine(lineId, date, shift, presentOnly);
                req.setAttribute("lc", lc);
                req.setAttribute("lineId", lc.getMainLine().getLineId());
                // The section shown on the right: the one asked for, else the first critical
                // section short of qualified people, else the first section.
                Long open = null;
                for (CoverageService.Coverage c : lc.getSections()) {
                    if (sectionId != null && c.getSection().getSectionId() == sectionId) {
                        open = sectionId;
                    }
                }
                if (open == null) {
                    for (CoverageService.Coverage c : lc.getSections()) {
                        if (open == null && c.isUnderCovered()) {
                            open = c.getSection().getSectionId();
                        }
                    }
                }
                if (open == null && !lc.getSections().isEmpty()) {
                    open = lc.getSections().get(0).getSection().getSectionId();
                }
                req.setAttribute("openSection", open);
            }
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "coverage/finder.jsp");
    }
}
