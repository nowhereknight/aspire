package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.dao.CertificationDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.model.CertRow;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.service.CertificationService;
import com.ajinusa.aspire.service.CoverageService;
import com.ajinusa.aspire.util.Texts;

/**
 * Certifications start page at /certs (every signed-in role):
 *  - "Find a worker" (q, all): workers by employee ID or name, to open their page or record
 *    an assessment (also workers with no certification yet). Terminated workers only when
 *    "include terminated" is ticked (their history stays).
 *  - Otherwise the list of EVERY certification (owner, 2026-12-03: approved ones disappeared
 *    from Approvals and could not be found): filters find (worker / section / line text),
 *    line (main line + sublines), level, state, shift, term (include terminated workers);
 *    sortable headings; batches of 10/20/50; newest first by default.
 */
@WebServlet("/certs")
public class CertsServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    /** The "Status" filter choices (EXPIRING / EXPIRED are ACTIVE certifications by date). */
    static final List<String> STATES = Arrays.asList("PENDING", "ACTIVE", "EXPIRING", "EXPIRED", "REJECTED",
            "VOIDED", "SUPERSEDED");

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String q = Texts.fitChars(Texts.clean(req.getParameter("q")), 50);
        boolean all = "Y".equals(req.getParameter("all"));
        CertificationService service = new CertificationService(dataSource());
        try {
            if (q != null) {
                PageRequest pageRequest = PageRequest.parse(req.getParameter("page"), req.getParameter("size"),
                        req.getParameter("sort"), req.getParameter("dir"), EmployeeDao.USER_SORT_KEYS, "name", true);
                Page<UserRow> page = service.searchWorkers(q, all, pageRequest)
                        .withFilters(Page.query("q", q, "all", all ? "Y" : null));
                req.setAttribute("pg", page);
            } else {
                CertificationDao.ListFilter f = new CertificationDao.ListFilter();
                f.text = Texts.fitChars(Texts.clean(req.getParameter("find")), 50);
                f.lineId = longParam(req, "line");
                String level = Texts.clean(req.getParameter("level"));
                f.levelCode = level != null && level.matches("[A-Z]{1,2}") ? level : null;
                String state = req.getParameter("state");
                f.state = STATES.contains(state) ? state : null;
                String shift = Texts.clean(req.getParameter("shift"));
                f.shift = shift != null && shift.matches("[A-Z]{1,10}") ? shift : null;
                f.includeTerminated = "Y".equals(req.getParameter("term"));
                PageRequest pageRequest = PageRequest.parse(req.getParameter("page"), req.getParameter("size"),
                        req.getParameter("sort"), req.getParameter("dir"), CertificationDao.LIST_SORT_KEYS, "date", false);
                Page<CertRow> list = service.listAll(f, pageRequest).withFilters(Page.query(
                        "find", f.text, "line", f.lineId == null ? null : f.lineId.toString(), "level", f.levelCode,
                        "state", f.state, "shift", f.shift, "term", f.includeTerminated ? "Y" : null));
                req.setAttribute("pg", list); // pager.jspf reads "pg"
                req.setAttribute("f", f);
                req.setAttribute("filtered", f.text != null || f.lineId != null || f.levelCode != null
                        || f.state != null || f.shift != null || f.includeTerminated);
                CoverageService coverage = new CoverageService(dataSource());
                req.setAttribute("lines", coverage.mainLines());
                req.setAttribute("shifts", coverage.shifts());
                req.setAttribute("levels", service.levels());
                req.setAttribute("states", STATES);
            }
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        req.setAttribute("q", q);
        req.setAttribute("all", all);
        render(req, resp, "certs/search.jsp");
    }
}
