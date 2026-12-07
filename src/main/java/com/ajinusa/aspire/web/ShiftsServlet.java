package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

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
        String action = req.getParameter("action");
        String anchor = "";
        try {
            if ("add".equals(action)) {
                service.addBreak(actor, req.getParameter("shift"), req.getParameter("nameEn"),
                        req.getParameter("nameEs"), req.getParameter("nameKo"), req.getParameter("start"),
                        req.getParameter("end"));
                anchor = "#shift-" + req.getParameter("shift");
                Flash.set(req, Msg.of("shifts.breakAdded"));
            } else if ("saveShift".equals(action)) {
                // One table per shift (owner's picture, 2026-12-07): break = ids on the form;
                // nameEn_<id>, nameEs_<id>, nameKo_<id>, start_<id>, end_<id>, active_<id> (Y).
                String shift = req.getParameter("shift");
                List<ShiftService.BreakEdit> edits = new ArrayList<ShiftService.BreakEdit>();
                String[] ids = req.getParameterValues("break");
                if (ids != null) {
                    for (String idText : ids) {
                        long id;
                        try {
                            id = Long.parseLong(idText.trim());
                        } catch (RuntimeException e) {
                            throw new UserException("error.invalidInput");
                        }
                        edits.add(new ShiftService.BreakEdit(id, req.getParameter("nameEn_" + id),
                                req.getParameter("nameEs_" + id), req.getParameter("nameKo_" + id),
                                req.getParameter("start_" + id), req.getParameter("end_" + id),
                                "Y".equals(req.getParameter("active_" + id))));
                    }
                }
                anchor = "#shift-" + shift;
                int n = service.saveShift(actor, shift, edits);
                Flash.set(req, n == 0 ? Msg.of("shifts.nothingChanged") : Msg.of("shifts.savedBreaks", n));
            } else if ("delete".equals(action)) {
                Long id = longParam(req, "break");
                if (id == null) {
                    throw new UserException("error.invalidInput");
                }
                anchor = "#shift-" + req.getParameter("shift");
                Flash.set(req, Msg.of("shifts.breakDeleted", service.deleteBreak(actor, id)));
            } else {
                Long id = longParam(req, "break");
                if (id == null) {
                    throw new UserException("error.invalidInput");
                }
                service.updateBreak(actor, id, req.getParameter("nameEn"), req.getParameter("nameEs"),
                        req.getParameter("nameKo"), req.getParameter("start"), req.getParameter("end"),
                        checked(req, "active"));
                Flash.set(req, Msg.of("common.saved"));
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/admin/shifts" + anchor);
    }
}
