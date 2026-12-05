package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.Role;
import com.ajinusa.aspire.service.AdpEmployeeParser;
import com.ajinusa.aspire.service.StructureService;
import com.ajinusa.aspire.service.UserService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * One employee at /admin/user?id= (ADMIN): role, shift, lines led and
 * "reports to" (TL), the TLs reporting to them (SV), and setting their password.
 */
@WebServlet("/admin/user")
public class UserServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        Long id = longParam(req, "id");
        if (id == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        UserService users = new UserService(dataSource());
        try {
            com.ajinusa.aspire.model.UserRow u = users.user(id);
            req.setAttribute("u", u);
            req.setAttribute("supervisors", users.supervisors());
            if (u.isSv()) {
                req.setAttribute("team", users.team(id));
            }
            Set<Long> myLines = users.lineIds(id);
            // Offer active lines, plus any inactive line the person still has.
            List<LineRow> lines = new ArrayList<LineRow>();
            for (LineRow l : new StructureService(dataSource()).lineTree()) {
                if (l.isActive() || myLines.contains(l.getLineId())) {
                    lines.add(l);
                }
            }
            req.setAttribute("lines", lines);
            req.setAttribute("myLines", myLines);
            req.setAttribute("shifts", users.shifts());
            req.setAttribute("roles", Role.ALL);
            // AM / PM Assembly: the ADP import sets the shift every time (a hint on the page).
            req.setAttribute("adpShift", AdpEmployeeParser.shiftFromDepartment(u.getDepartment()));
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "admin/user.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        Long id = longParam(req, "id");
        if (id == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        UserService users = new UserService(dataSource());
        long actor = user(req).getEmployeeId();
        try {
            if ("password".equals(req.getParameter("action"))) {
                users.setPassword(actor, id, req.getParameter("password"), req.getParameter("confirm"));
                Flash.set(req, Msg.of("user.passwordSet"));
            } else if ("englishName".equals(req.getParameter("action"))) {
                users.setEnglishName(actor, id, req.getParameter("lastName"), req.getParameter("firstName"));
                Flash.set(req, Msg.of("common.saved"));
            } else {
                List<Long> lineIds = new ArrayList<Long>();
                String[] values = req.getParameterValues("line");
                if (values != null) {
                    for (String v : values) {
                        try {
                            lineIds.add(Long.valueOf(v));
                        } catch (NumberFormatException e) {
                            throw new UserException("error.invalidInput");
                        }
                    }
                }
                Long supervisorId = null;
                String sup = req.getParameter("supervisor");
                if (sup != null && !sup.trim().isEmpty()) {
                    try {
                        supervisorId = Long.valueOf(sup.trim());
                    } catch (NumberFormatException e) {
                        throw new UserException("error.invalidInput");
                    }
                }
                // The message says what really happened (saved, lines cleared, or nothing changed).
                Flash.set(req, users.updateProfile(actor, id, req.getParameter("role"), req.getParameter("shift"),
                        lineIds, supervisorId));
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/admin/user?id=" + id);
    }
}
