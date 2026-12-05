package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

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
            req.setAttribute("att", new AttendanceService(dataSource()).list(user(req)));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "roster/attendance.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!AttendanceService.mayUse(user(req))) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        String action = req.getParameter("action");
        String value = req.getParameter("value");
        String back = "/roster/attendance";
        try {
            AttendanceService service = new AttendanceService(dataSource());
            if ("mark".equals(action)) {
                // Someone on a roster: the roster's own rule (all their slots there, absent elsewhere from now).
                Long assignment = longParam(req, "assignment");
                Long line = longParam(req, "line");
                if (assignment == null) {
                    throw new UserException("error.invalidInput");
                }
                new RosterService(dataSource()).setAttendance(user(req), assignment, value);
                back += line == null ? "" : "#att-line-" + line;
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
