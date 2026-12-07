package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.Questionnaire;
import com.ajinusa.aspire.model.RosterDay;
import com.ajinusa.aspire.service.EvaluationService;
import com.ajinusa.aspire.service.RosterService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * One end-of-shift questionnaire at /roster/questionnaire?roster=&employee=&section= :
 * FIRST = ratings + ILUO grade + comment; FOLLOWUP = move up to the next level or
 * stay + comment (per section: no station checks).
 * Back to the roster's questionnaire list afterwards.
 */
@WebServlet("/roster/questionnaire")
public class QuestionnaireServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long rosterId = longParam(req, "roster");
        Long employeeId = longParam(req, "employee");
        Long sectionId = longParam(req, "section");
        if (rosterId == null || employeeId == null || sectionId == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        EvaluationService service = new EvaluationService(dataSource());
        try {
            Questionnaire q = service.one(rosterId, employeeId, sectionId);
            RosterService rosters = new RosterService(dataSource());
            RosterDay day = rosters.rosterDay(rosterId);
            req.setAttribute("q", q);
            req.setAttribute("day", day);
            req.setAttribute("shifts", rosters.shifts()); // shift name on the person card
            req.setAttribute("levels", service.levels());
            req.setAttribute("items", EvaluationService.ITEMS);
            req.setAttribute("ratings", EvaluationService.RATINGS);
            req.setAttribute("back", "/roster/questionnaires?roster=" + rosterId);
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "roster/questionnaire.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long rosterId = longParam(req, "roster");
        Long employeeId = longParam(req, "employee");
        Long sectionId = longParam(req, "section");
        if (rosterId == null || employeeId == null || sectionId == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        EvaluationService service = new EvaluationService(dataSource());
        String back = "/roster/questionnaires?roster=" + rosterId;
        try {
            // Both kinds rate the four items (owner, 2026-11-30: every assessment is rated).
            List<String> ratings = new ArrayList<String>();
            for (String item : EvaluationService.ITEMS) {
                ratings.add(req.getParameter("rating_" + item));
            }
            if ("FIRST".equals(req.getParameter("kind"))) {
                service.answerFirst(user(req), rosterId, employeeId, sectionId, ratings, req.getParameter("level"),
                        req.getParameter("comment"));
            } else {
                service.answerFollowUp(user(req), rosterId, employeeId, sectionId, ratings,
                        req.getParameter("decision"), req.getParameter("comment"));
            }
            Flash.set(req, Msg.of("eval.saved"));
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
            back = "/roster/questionnaire?roster=" + rosterId + "&employee=" + employeeId + "&section=" + sectionId;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, back);
    }
}
