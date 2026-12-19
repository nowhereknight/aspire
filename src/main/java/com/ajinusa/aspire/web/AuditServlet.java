package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.model.AuditRow;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.Texts;

/**
 * Audit log at /admin/audit (owner, 2026-12-11; ADMIN, read only): who did what and when.
 * Filters user, action, from / to date and a text search; sortable headings; batches of 10/20/50.
 * Nothing here changes the log. The details stay in English (they are a record).
 */
@WebServlet("/admin/audit")
public class AuditServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    /** Days shown when no dates are given: the last week. */
    static final int DEFAULT_DAYS = 7;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        LocalDate today = LocalDate.now(AppClock.INSTANCE);
        AuditDao.Filter f = new AuditDao.Filter();
        f.from = date(req.getParameter("from"), today.minusDays(DEFAULT_DAYS - 1));
        f.to = date(req.getParameter("to"), today);
        if (f.from != null && f.to != null && f.from.isAfter(f.to)) { // swapped by mistake: show them the right way round
            LocalDate x = f.from;
            f.from = f.to;
            f.to = x;
        }
        f.text = Texts.fitChars(Texts.clean(req.getParameter("q")), 100);
        String userParam = req.getParameter("user");
        if ("none".equals(userParam)) {
            f.actorId = AuditDao.NOBODY;
        } else if (userParam != null && userParam.matches("\\d{1,18}")) {
            f.actorId = Long.valueOf(userParam);
        }

        PageRequest pr = PageRequest.parse(req.getParameter("page"), req.getParameter("size"),
                req.getParameter("sort"), req.getParameter("dir"), AuditDao.SORT_KEYS, "when", false);
        AuditDao dao = new AuditDao();
        try (Connection conn = dataSource().getConnection()) {
            List<String> actions = dao.actions(conn);
            String action = req.getParameter("action");
            f.action = actions.contains(action) ? action : null; // only actions in the log
            List<AuditDao.Actor> actors = dao.actors(conn);
            Page<AuditRow> pg = dao.search(conn, f, pr).withFilters(Page.query(
                    "user", userParam == null || f.actorId == null ? null : ("none".equals(userParam) ? "none" : String.valueOf(f.actorId)),
                    "action", f.action,
                    "from", f.from == null ? "" : f.from.toString(),
                    "to", f.to == null ? "" : f.to.toString(),
                    "q", f.text));
            req.setAttribute("pg", pg);
            req.setAttribute("actions", actions);
            req.setAttribute("actors", actors);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        req.setAttribute("userParam", f.actorId == null ? "" : (f.actorId == AuditDao.NOBODY ? "none" : String.valueOf(f.actorId)));
        req.setAttribute("action", f.action);
        req.setAttribute("fromText", f.from == null ? "" : f.from.toString());
        req.setAttribute("toText", f.to == null ? "" : f.to.toString());
        req.setAttribute("todayText", today.toString());
        req.setAttribute("q", f.text);
        render(req, resp, "admin/audit.jsp");
    }

    /** A yyyy-MM-dd date; missing, empty or anything else = the default (older days: pick an earlier date). */
    private static LocalDate date(String text, LocalDate fallback) {
        if (text == null || text.trim().isEmpty()) {
            return fallback;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }
}
