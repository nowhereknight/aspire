package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.ShiftService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Shifts and their break windows at /admin/shifts (ADMIN): each shift's times and
 * its lunch/break windows; add a break, change one, or switch it off.
 */
@WebServlet("/admin/shifts")
public class ShiftsServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        try {
            req.setAttribute("shifts", new ShiftService(dataSource()).shifts());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "admin/shifts.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        ShiftService service = new ShiftService(dataSource());
        long actor = user(req).getEmployeeId();
        try {
            if ("add".equals(req.getParameter("action"))) {
                service.addBreak(actor, req.getParameter("shift"), req.getParameter("nameEn"),
                        req.getParameter("nameEs"), req.getParameter("nameKo"), req.getParameter("start"),
                        req.getParameter("end"));
            } else {
                Long id = longParam(req, "break");
                if (id == null) {
                    throw new UserException("error.invalidInput");
                }
                service.updateBreak(actor, id, req.getParameter("nameEn"), req.getParameter("nameEs"),
                        req.getParameter("nameKo"), req.getParameter("start"), req.getParameter("end"),
                        checked(req, "active"));
            }
            Flash.set(req, Msg.of("common.saved"));
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/admin/shifts");
    }
}
