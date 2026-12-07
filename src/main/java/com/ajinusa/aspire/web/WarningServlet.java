package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.Warning;
import com.ajinusa.aspire.service.CertificationService;
import com.ajinusa.aspire.service.WarningService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * One warning (owner, 2026-12-05):
 *  /warnings/warning?id=   = the warning (printable); SV: the serve form (worker signs and says
 *                            whether they agree, or refuses with a reason; the SV signs);
 *                            HR / ADMIN: cancel with a note.
 *  /warnings/signature?id= = the worker's signature picture, only for people who may see the warning.
 */
@WebServlet({"/warnings/warning", "/warnings/signature"})
public class WarningServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        Long id = longParam(req, "id");
        if (id == null || !WarningService.maySee(user)) {
            resp.sendError(id == null ? HttpServletResponse.SC_NOT_FOUND : HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        WarningService service = new WarningService(dataSource());
        try {
            if ("/warnings/signature".equals(req.getServletPath())) {
                byte[] png = service.workerSignature(user, id);
                if (png == null) {
                    resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                    return;
                }
                resp.setContentType("image/png");
                resp.setHeader("X-Content-Type-Options", "nosniff");
                resp.setHeader("Cache-Control", "private, no-store");
                resp.setContentLength(png.length);
                resp.getOutputStream().write(png);
                return;
            }
            Warning w = service.find(user, id);
            req.setAttribute("w", w);
            java.util.List<Warning> others = new java.util.ArrayList<Warning>();
            for (Warning o : service.history(user, w.getEmployeeId())) {
                if (o.getWarningId() != w.getWarningId()) {
                    others.add(o);
                }
            }
            req.setAttribute("others", others);
            // Edit pop-up (not served yet).
            req.setAttribute("kinds", Warning.SV_KINDS);
            req.setAttribute("today", java.time.LocalDate.now(com.ajinusa.aspire.util.AppClock.INSTANCE).toString());
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "warnings/warning.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        Long id = longParam(req, "id");
        if (id == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        WarningService service = new WarningService(dataSource());
        String action = req.getParameter("action");
        try {
            if ("serve".equals(action)) {
                WarningService.Serve s = new WarningService.Serve();
                s.plan = req.getParameter("plan");
                s.refused = "Y".equals(req.getParameter("refused"));
                s.refusalReason = req.getParameter("refusalReason");
                s.agrees = req.getParameter("agrees");
                s.comment = req.getParameter("comment");
                s.workerSignature = req.getParameter("workerSignature");
                s.svSignatureId = SignatureParam.resolve(req, new CertificationService(dataSource()), user);
                Flash.set(req, Msg.of("warning.servedMsg", service.serve(user, id, s)));
            } else if ("update".equals(action)) {
                // Edit before serving (owner, 2026-12-07).
                WarningService.Request r = new WarningService.Request();
                r.kind = req.getParameter("kind");
                r.incidentDate = CalendarServlet.date(req.getParameter("incidentDate"));
                r.reason = req.getParameter("reason");
                r.plan = req.getParameter("plan");
                Flash.set(req, Msg.of("warning.updatedMsg", service.update(user, id, r)));
            } else if ("delete".equals(action)) {
                // Delete before serving (owner, 2026-12-07): back to the list.
                Flash.set(req, Msg.of("warning.deletedMsg", service.delete(user, id)));
                redirect(req, resp, "/warnings");
                return;
            } else if ("cancel".equals(action)) {
                Flash.set(req, Msg.of("warning.cancelledMsg", service.cancel(user, id, req.getParameter("note"))));
            } else {
                throw new UserException("error.invalidInput");
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/warnings/warning?id=" + id);
    }
}
