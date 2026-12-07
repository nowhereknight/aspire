package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.HireFollowup;
import com.ajinusa.aspire.model.NewHire;
import com.ajinusa.aspire.service.CertificationService;
import com.ajinusa.aspire.service.HireService;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * New hires (owner, 2026-12-05):
 *  /newhires        = people hired in the last 90 days with their 30 / 60 / 90-day follow-ups;
 *                     filters: search (name / ID), shift, show (in probation / follow-ups due / all).
 *                     Sortable headings (?sort=&dir=, 2026-12-07).
 *  /newhires/report = the same list (filters + order) as a printable landscape report with both
 *                     parts of every follow-up (who, rating, comment) and the training sessions.
 *  /newhires/hire   = one person: follow-ups (SV part, TL part: comment, rating, signature),
 *                     where they worked recently and with which team leader, training sessions.
 */
@WebServlet({"/newhires", "/newhires/hire", "/newhires/report"})
public class NewHiresServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        if (!HireService.maySee(user)) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        HireService service = new HireService(dataSource());
        try {
            try (java.sql.Connection conn = dataSource().getConnection()) {
                req.setAttribute("shifts", new com.ajinusa.aspire.dao.ShiftDao().active(conn));
            }
            if ("/newhires/hire".equals(req.getServletPath())) {
                Long id = longParam(req, "id");
                if (id == null) {
                    resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                    return;
                }
                req.setAttribute("p", service.page(user, id));
                req.setAttribute("ratings", HireFollowup.RATINGS);
                req.setAttribute("recentDays", HireService.RECENT_DAYS);
                req.setAttribute("canRecord", HireService.mayRecordSessions(user));
                render(req, resp, "newhires/hire.jsp");
                return;
            }
            String q = trim(req.getParameter("q"));
            String shift = trim(req.getParameter("shift"));
            String show = trim(req.getParameter("show"));
            // Sorting (owner, 2026-12-07): a fixed list of keys; default = newest hire first.
            String sort = trim(req.getParameter("sort"));
            if (!SORT_KEYS.contains(sort)) {
                sort = "hired";
            }
            boolean asc = req.getParameter("dir") == null ? !"hired".equals(sort) : "asc".equals(req.getParameter("dir"));
            List<NewHire> rows = new ArrayList<NewHire>();
            int due = 0;
            for (NewHire h : service.list(user)) {
                due += h.getDueCount() > 0 ? 1 : 0;
                if (!q.isEmpty() && !(h.getName().toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT))
                        || h.getAssociateId().toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))) {
                    continue;
                }
                if (!shift.isEmpty() && !("none".equals(shift) ? h.getShiftCode() == null : shift.equals(h.getShiftCode()))) {
                    continue;
                }
                if ("due".equals(show) && h.getDueCount() == 0) {
                    continue;
                }
                if ("notrained".equals(show) && h.getSessions() > 0) {
                    continue;
                }
                rows.add(h);
            }
            Comparator<NewHire> order = comparator(sort);
            rows.sort(asc ? order : order.reversed());
            req.setAttribute("rows", rows);
            req.setAttribute("dueCount", due);
            req.setAttribute("q", q);
            req.setAttribute("shift", shift);
            req.setAttribute("show", show);
            req.setAttribute("sort", sort);
            req.setAttribute("asc", asc);
            req.setAttribute("canRecord", HireService.mayRecordSessions(user));
            // Graphs of the people shown (owner, 2026-12-07): on the report and folded on the list.
            req.setAttribute("stats", com.ajinusa.aspire.model.NewHireStats.of(rows));
            if ("/newhires/report".equals(req.getServletPath())) {
                // Printable report (owner, 2026-12-07): the same people, filters and order as the list.
                req.setAttribute("sessionsOf", service.sessionsOf(user, rows));
                LocalDateTime now = LocalDateTime.now(AppClock.INSTANCE);
                req.setAttribute("printedAt", now.toLocalDate() + " " + String.format("%02d:%02d", now.getHour(), now.getMinute()));
                render(req, resp, "newhires/report.jsp");
                return;
            }
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "newhires/list.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        Long id = longParam(req, "id");
        Long milestone = longParam(req, "milestone");
        if (id == null || milestone == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        try {
            boolean asSv = "SV".equals(req.getParameter("part"));
            String name = new HireService(dataSource()).writeFollowup(user, id, milestone.intValue(), asSv,
                    req.getParameter("comment"), req.getParameter("rating"),
                    SignatureParam.resolve(req, new CertificationService(dataSource()), user));
            Flash.set(req, Msg.of("hire.followupSaved", name));
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/newhires/hire?id=" + id + "#followup-" + milestone);
    }

    /** Columns the list can be sorted by (headings on the list; the report follows). */
    static final List<String> SORT_KEYS = Arrays.asList("name", "hired", "shift", "f30", "f60", "f90", "training");

    /** Ascending order for a sort key; ties: newest hire first, then name. */
    static Comparator<NewHire> comparator(String sort) {
        Comparator<NewHire> byName = Comparator.comparing(h -> h.getName().toLowerCase(Locale.ROOT));
        Comparator<NewHire> byHired = Comparator.comparing(NewHire::getHireDate,
                Comparator.nullsFirst(Comparator.<LocalDate>naturalOrder()));
        Comparator<NewHire> tie = byHired.reversed().thenComparing(byName);
        switch (sort) {
            case "name":
                return byName.thenComparing(byHired.reversed());
            case "shift":
                return Comparator.comparing((NewHire h) -> h.getShiftCode() == null ? "~" : h.getShiftCode()).thenComparing(tie);
            case "f30":
                return followup(0).thenComparing(tie);
            case "f60":
                return followup(1).thenComparing(tie);
            case "f90":
                return followup(2).thenComparing(tie);
            case "training":
                return Comparator.comparingInt(NewHire::getSessions).thenComparing(tie);
            default:
                return byHired.thenComparing(byName);
        }
    }

    /** A follow-up column, most urgent first: overdue, due, upcoming, done; then by its date. */
    private static Comparator<NewHire> followup(int index) {
        List<String> urgency = Arrays.asList("OVERDUE", "DUE", "UPCOMING", "DONE");
        return Comparator.comparingInt((NewHire h) -> h.getFollowups().size() > index
                        ? urgency.indexOf(h.getFollowups().get(index).getState()) : 9)
                .thenComparing(h -> h.getFollowups().size() > index ? h.getFollowups().get(index).getDueDate() : null,
                        Comparator.nullsLast(Comparator.<LocalDate>naturalOrder()));
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
