package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.RosterDay;
import com.ajinusa.aspire.service.EvaluationService;
import com.ajinusa.aspire.service.RosterService;
import com.ajinusa.aspire.util.UserException;

/**
 * End-of-shift questionnaires of one roster at /roster/questionnaires?roster= :
 * every new employee + section worked, answered or still open (everyone may look;
 * the TL/SV of the roster answers them).
 */
@WebServlet("/roster/questionnaires")
public class QuestionnairesServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long rosterId = longParam(req, "roster");
        if (rosterId == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        try {
            RosterDay day = new RosterService(dataSource()).rosterDay(rosterId);
            if (day == null) {
                resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            RosterService rosters = new RosterService(dataSource());
            req.setAttribute("v", rosters.view(user(req), day.getLineId(), day.getWorkDate(), day.getShiftCode()));
            req.setAttribute("shifts", rosters.shifts()); // the shift's name under the title
            req.setAttribute("list", new EvaluationService(dataSource()).forRoster(rosterId));
            req.setAttribute("back", RosterServlet.url(day.getLineId(), day.getWorkDate(), day.getShiftCode()));
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "roster/questionnaires.jsp");
    }
}
