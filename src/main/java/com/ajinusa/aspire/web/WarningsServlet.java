package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.model.Warning;
import com.ajinusa.aspire.service.WarningService;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Warnings (owner, 2026-12-05):
 *  /warnings      = the list (SV: people of their shift; HR / ADMIN: everyone), filters, sorting, batches;
 *  /warnings/new  = the SV's form (?employee= shows the person's warnings and the next step); POST
 *                   saves it and opens the warning to serve it.
 */
@WebServlet({"/warnings", "/warnings/new"})
public class WarningsServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        if (!WarningService.maySee(user)) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        WarningService service = new WarningService(dataSource());
        try {
            if ("/warnings/new".equals(req.getServletPath())) {
                if (!WarningService.mayIssue(user)) {
                    resp.sendError(HttpServletResponse.SC_FORBIDDEN);
                    return;
                }
                Long emp = longParam(req, "employee");
                if (emp == null) {
                    emp = longParam(req, "pick"); // the form shown again after a problem
                }
                if (emp != null) {
                    try (Connection conn = dataSource().getConnection()) {
                        UserRow person = new EmployeeDao().findUser(conn, emp);
                        req.setAttribute("person", person);
                        req.setAttribute("months", Settings.getInt(conn, Settings.WARNING_COUNT_MONTHS));
                    }
                    LocalDate today = LocalDate.now(AppClock.INSTANCE);
                    req.setAttribute("history", service.history(user, emp));
                    req.setAttribute("nextConduct", service.nextLevel(emp, Warning.DISCIPLINARY, today));
                }
                req.setAttribute("kinds", Warning.SV_KINDS);
                req.setAttribute("today", LocalDate.now(AppClock.INSTANCE).toString());
                render(req, resp, "warnings/new.jsp");
                return;
            }
            List<Warning> all = service.list(user);
            String fq = blank(req.getParameter("q"));
            String fkind = blank(req.getParameter("kind"));
            String fstatus = blank(req.getParameter("status"));
            PageRequest pr = PageRequest.parse(req.getParameter("page"), req.getParameter("size"),
                    req.getParameter("sort"), req.getParameter("dir"), WarningService.SORT_KEYS,
                    WarningService.DEFAULT_SORT, false);
            Page<Warning> pg = WarningService.page(all, fq, fkind, fstatus, pr)
                    .withFilters(Page.query("q", fq, "kind", fkind, "status", fstatus));
            int toServe = 0;
            for (Warning w : all) {
                toServe += w.isToServe() ? 1 : 0;
            }
            req.setAttribute("pg", pg);
            req.setAttribute("allCount", all.size());
            req.setAttribute("toServe", toServe);
            req.setAttribute("fq", fq);
            req.setAttribute("fkind", fkind);
            req.setAttribute("fstatus", fstatus);
            req.setAttribute("kinds", Warning.KINDS);
            req.setAttribute("statuses", Warning.STATUSES);
            req.setAttribute("canIssue", WarningService.mayIssue(user));
            req.setAttribute("canImport", WarningService.mayImport(user));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "warnings/list.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        if (!WarningService.mayIssue(user)) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        WarningService.Request r = new WarningService.Request();
        r.pickId = longParam(req, "pick");
        r.typed = req.getParameter("who");
        r.kind = req.getParameter("kind");
        r.incidentDate = CalendarServlet.date(req.getParameter("incidentDate"));
        r.reason = req.getParameter("reason");
        r.plan = req.getParameter("plan");
        try {
            long id = new WarningService(dataSource()).issue(user, r);
            Flash.set(req, Msg.of("warning.saved"));
            redirect(req, resp, "/warnings/warning?id=" + id);
        } catch (UserException e) {
            // Show the form again with what was typed (the JSP reads param.*).
            Flash.setError(req, e.getMsg());
            req.setAttribute("retry", Boolean.TRUE);
            doGet(req, resp);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private static String blank(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }
}
