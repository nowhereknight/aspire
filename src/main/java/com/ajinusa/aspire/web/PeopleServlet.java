package com.ajinusa.aspire.web;

import java.io.IOException;
import java.io.PrintWriter;
import java.sql.SQLException;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.service.RosterService;
import com.ajinusa.aspire.util.I18n;
import com.ajinusa.aspire.util.Json;
import com.ajinusa.aspire.util.Texts;

/**
 * "Type ahead" list for adding someone to a roster: /roster/people?roster=ID&q=text
 * returns up to 10 ACTIVE employees whose employee ID or name contains the text, free
 * people first, as JSON:
 *   [{"id": 5, "aid": "9005", "name": "Operator, Dev", "shift": "DAY"}, ...]
 * People already on a roster for that roster's date + shift also have
 * "busy": "Already on the MVa DASH roster" (shown greyed out, cannot be picked).
 * &section=ID (a critical section's box, owner 2026-12-03): only people certified U/O
 * there; with no q, all of them.
 * Only people of the roster's shift (or &shift=, when there is no roster) and people with no
 * shift on record are listed (owner, 2026-12-04).
 * For the people who edit rosters (TL, SV, ADMIN). Read only; nothing is changed.
 */
@WebServlet("/roster/people")
public class PeopleServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        // The Training Manager looks people up to record their certificates, and with HR adds
        // people to new-hire training sessions (2026-12-05).
        if (!(user.isTl() || user.isSv() || user.isAdmin() || user.isTraining() || user.isHr())) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        List<RosterService.PickPerson> people;
        try {
            Long rosterId = longParam(req, "roster");
            Long crewLine = longParam(req, "crew");
            String q = Texts.fitChars(req.getParameter("q"), 50);
            // crew = a line's tab on a shared roster (owner, 2026-12-03): only that roster's crew.
            // section = that section's box: a critical one lists only people qualified there
            // (owner, 2026-12-03), the whole pool when nothing is typed.
            people = crewLine != null && rosterId != null
                    ? new RosterService(dataSource()).findCrew(q, rosterId, crewLine, longParam(req, "section"))
                    : new RosterService(dataSource()).findPeople(q, rosterId, longParam(req, "section"),
                            Texts.fitChars(req.getParameter("shift"), 10));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        resp.setContentType("application/json;charset=UTF-8");
        PrintWriter out = resp.getWriter();
        out.write('[');
        for (int i = 0; i < people.size(); i++) {
            RosterService.PickPerson pp = people.get(i);
            UserRow p = pp.getPerson();
            out.write(i == 0 ? "" : ",");
            // busy = already on a roster that date + shift: shown greyed out, cannot be picked
            // (owner, 2026-12-03); the text says which roster, in the person's language.
            String lang = (String) req.getAttribute("lang");
            String busy = !pp.isBusy() ? null : I18n.format(lang, pp.getBusyKey(),
                    pp.getBusyLine() == null ? "" : pp.getBusyLine());
            out.write("{\"id\":" + p.getEmployeeId()
                    + ",\"aid\":" + Json.quote(p.getAssociateId())
                    + ",\"name\":" + Json.quote(p.getLastName() + ", " + p.getFirstName())
                    + ",\"shift\":" + Json.quote(p.getShiftCode())
                    + (busy == null ? "" : ",\"busy\":" + Json.quote(busy))
                    // also = on another line's roster (owner, 2026-12-04): still pickable, a note only
                    + (pp.getAlsoLine() == null ? "" : ",\"also\":"
                            + Json.quote(I18n.format(lang, "roster.pickAlso", pp.getAlsoLine())))
                    + "}");
        }
        out.write(']');
    }
}
