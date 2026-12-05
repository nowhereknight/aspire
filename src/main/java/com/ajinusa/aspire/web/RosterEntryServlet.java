package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.RosterDay;
import com.ajinusa.aspire.service.RosterService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Change one slot of a roster at /roster/entry?id= (sections only; stations are
 * fixed by the plant structure):
 *   action=update : section and from-to times
 *   action=rotate : from a time, the person moves to another section (or leaves) and/or
 *                   someone else takes their place
 *   action=remove : take the slot off the roster
 * Back to the roster afterwards.
 */
@WebServlet("/roster/entry")
public class RosterEntryServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long id = longParam(req, "id");
        if (id == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        try {
            RosterService.EntryView v = new RosterService(dataSource()).entry(user(req), id);
            if (!v.isCanEdit()) {
                resp.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            req.setAttribute("v", v);
            req.setAttribute("back", RosterServlet.url(v.getDay().getLineId(), v.getDay().getWorkDate(),
                    v.getDay().getShiftCode()));
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "roster/entry.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long id = longParam(req, "id");
        if (id == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        RosterService service = new RosterService(dataSource());
        RosterDay day;
        try {
            day = service.entry(user(req), id).getDay();
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
            redirect(req, resp, "/roster");
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        String back = RosterServlet.url(day.getLineId(), day.getWorkDate(), day.getShiftCode());
        String again = "/roster/entry?id=" + id;
        String action = req.getParameter("action");
        try {
            if ("remove".equals(action)) {
                service.remove(user(req), id);
                Flash.set(req, Msg.of("roster.removed"));
            } else if ("rotate".equals(action)) {
                service.rotate(user(req), id, req.getParameter("at"), longParam(req, "toSection"),
                        req.getParameter("employee"), longParam(req, "pick"));
                Flash.set(req, Msg.of("roster.rotated"));
            } else {
                Long section = longParam(req, "section");
                if (section == null) {
                    throw new UserException("error.invalidInput");
                }
                service.update(user(req), id, section, req.getParameter("from"), req.getParameter("to"));
                Flash.set(req, Msg.of("common.saved"));
                back += "#entry-" + id;
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
            back = "remove".equals(action) ? back : again; // stay on the form to fix it
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, back);
    }
}
