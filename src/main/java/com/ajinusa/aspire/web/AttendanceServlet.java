package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.dao.AttendanceDao;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.service.AttendanceService;
import com.ajinusa.aspire.service.RosterService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Attendance list at /roster/attendance (owner, 2026-12-05; no ADP API for now): the people
 * on the rosters of the lines this TL/SV runs on the shift running now (ADMIN: every line),
 * plus the shift's operators on no roster yet. One tap marks present / absent and saves at
 * once (POST, back to the same place on the page); "Mark all present" per roster.
 */
@WebServlet("/roster/attendance")
public class AttendanceServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!AttendanceService.mayUse(user(req))) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        try {
            AttendanceService.AttendanceList att = new AttendanceService(dataSource()).list(user(req));
            req.setAttribute("att", att);
            freeList(req, att.getUnplaced());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "roster/attendance.jsp");
    }

    /** Sort keys of the "Employees without a roster" table (owner's design, 2026-12-05). */
    static final List<String> FREE_SORT_KEYS = Collections.singletonList("name");

    /**
     * "Employees without a roster" (owner's design, 2026-12-05): filters ?fq= (name or employee
     * ID) and &fatt= (PENDING, PRESENT, ABSENT), sorted by name, in batches (10/20/50). Only the
     * shift's assembly department is listed (AttendanceService.list), so there is no department
     * filter or column any more (owner, 2026-12-05). Worked out on the list in memory.
     */
    private static void freeList(HttpServletRequest req, List<AttendanceDao.Unplaced> all) {
        String q = trim(req.getParameter("fq"));

        String att = trim(req.getParameter("fatt"));
        if (!Arrays.asList("PENDING", "PRESENT", "ABSENT").contains(att)) {
            att = "";
        }

        String needle = q.toLowerCase(Locale.ROOT);
        List<AttendanceDao.Unplaced> rows = new ArrayList<AttendanceDao.Unplaced>();
        for (AttendanceDao.Unplaced u : all) {

            boolean hit = needle.isEmpty() || u.getName().toLowerCase(Locale.ROOT).contains(needle)
                    || (u.getAssociateId() != null && u.getAssociateId().toLowerCase(Locale.ROOT).contains(needle));

            hit = hit && (att.isEmpty() || ("PENDING".equals(att) ? u.getMark() == null : att.equals(u.getMark())));
            if (hit) {
                rows.add(u);
            }
        }
        PageRequest pr = PageRequest.parse(req.getParameter("page"), req.getParameter("size"),
                req.getParameter("sort"), req.getParameter("dir"), FREE_SORT_KEYS, "name", true).within(rows.size());
        if (!pr.isAscending()) {
            Collections.reverse(rows);
        }
        int from = Math.min(pr.getOffset(), rows.size());
        int to = Math.min(from + pr.getSize(), rows.size());
        String filters = Page.query("fq", q, "fatt", att);
        req.setAttribute("pg", new Page<AttendanceDao.Unplaced>(
                new ArrayList<AttendanceDao.Unplaced>(rows.subList(from, to)), rows.size(), pr).withFilters(filters));

        req.setAttribute("fq", q);

        req.setAttribute("fatt", att);
        req.setAttribute("freeFiltered", !q.isEmpty() || !att.isEmpty());
        // Where a tap on this table comes back to: the same filters, sort and batch.
        String query = req.getQueryString();
        req.setAttribute("freeBack", "/roster/attendance" + (query == null || query.isEmpty() ? "" : "?" + query));
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!AttendanceService.mayUse(user(req))) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        String action = req.getParameter("action");
        String value = req.getParameter("value");
        // Back to the same place: filters, sort and batch of the page (only an address of this page).
        String keep = safeBack(req.getParameter("back"));
        String back = keep != null && keep.startsWith("/roster/attendance") ? keep : "/roster/attendance";
        try {
            AttendanceService service = new AttendanceService(dataSource());
            if ("mark".equals(action)) {
                // Someone on a roster: the roster's own rule (all their slots there, absent elsewhere from now).
                Long assignment = longParam(req, "assignment");
                Long employee = longParam(req, "employee");
                if (assignment == null) {
                    throw new UserException("error.invalidInput");
                }
                new RosterService(dataSource()).setAttendance(user(req), assignment, value);
                // Back to that person's row in "Regular attendance".
                back += employee == null ? "" : "#att-emp-" + employee;
            } else if ("markDriver".equals(action)) {
                // A forklift driver (owner, 2026-12-05): the driver card's own rule (every roster
                // of the date + shift they drive for).
                Long row = longParam(req, "driverRow");
                Long employee = longParam(req, "employee");
                if (row == null) {
                    throw new UserException("error.invalidInput");
                }
                new com.ajinusa.aspire.service.DriverService(dataSource()).setAttendance(user(req), row, value);
                back += employee == null ? "" : "#att-emp-" + employee;
            } else if ("markMany".equals(action)) {
                // Several people ticked at once (owner, 2026-12-10). Each tick is saved on its own,
                // through the same rule as its own Present / Absent button: "a:<assignment>" =
                // someone on a roster, "d:<driver row>" = a forklift driver, "f:<employee>" =
                // someone on no roster. A refusal for one person does not stop the others.
                String[] picks = req.getParameterValues("pick");
                if (picks == null || picks.length == 0) {
                    throw new UserException("attendance.bulkPickPeople");
                }
                RosterService roster = new RosterService(dataSource());
                com.ajinusa.aspire.service.DriverService drivers = new com.ajinusa.aspire.service.DriverService(dataSource());
                int done = 0;
                java.util.Set<String> why = new java.util.LinkedHashSet<String>();
                int failed = 0;
                Messages t = (Messages) req.getAttribute("t");
                for (String pick : new java.util.LinkedHashSet<String>(Arrays.asList(picks))) {
                    try {
                        int colon = pick == null ? -1 : pick.indexOf(':');
                        long id;
                        try {
                            id = Long.parseLong(pick.substring(colon + 1));
                        } catch (RuntimeException e) {
                            throw new UserException("error.invalidInput");
                        }
                        String kind = colon < 0 ? "" : pick.substring(0, colon);
                        if ("a".equals(kind)) {
                            roster.setAttendance(user(req), id, value);
                        } else if ("d".equals(kind)) {
                            drivers.setAttendance(user(req), id, value);
                        } else if ("f".equals(kind)) {
                            service.markUnplaced(user(req), id, value);
                        } else {
                            throw new UserException("error.invalidInput");
                        }
                        done++;
                    } catch (UserException e) {
                        failed++;
                        Msg m = e.getMsg();
                        why.add(t == null ? m.getKey() : java.text.MessageFormat.format(t.get(m.getKey()), m.getArgs()));
                    }
                }
                String key = "PRESENT".equals(value) ? "attendance.bulkPresent" : "attendance.bulkAbsent";
                if (failed > 0) {
                    Flash.setError(req, Msg.of(key + "Some", done, failed, String.join(" | ", why)));
                } else {
                    Flash.set(req, Msg.of(key, done));
                }
            } else if ("allPresent".equals(action)) {
                Long roster = longParam(req, "roster");
                Long line = longParam(req, "line");
                if (roster == null) {
                    throw new UserException("error.invalidInput");
                }
                int n = service.markAllPresent(user(req), roster);
                Flash.set(req, Msg.of("attendance.allMarked", n));
                back += line == null ? "" : "#att-line-" + line;
            } else if ("markFree".equals(action)) {
                // Someone of the shift on no roster yet (kept in attendance_mark).
                Long employee = longParam(req, "employee");
                if (employee == null) {
                    throw new UserException("error.invalidInput");
                }
                service.markUnplaced(user(req), employee, value);
                back += "#att-free";
            } else {
                throw new UserException("error.invalidInput");
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, back);
    }
}
