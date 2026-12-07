package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.service.CertificationService;
import com.ajinusa.aspire.service.HireService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * New-hire follow-ups from the home page (owner, 2026-12-07): the pop-up of the home card
 * "New-hire follow-ups" sends every follow-up due for this TL / SV, one row each
 * (rating_<employee>_<milestone>, comment_<employee>_<milestone>), signed once. Only rows of the
 * user's own due list are read (the list is worked out again here; nothing in the form decides
 * who may write what). Back to the home page.
 */
@WebServlet("/newhires/followups")
public class HireFollowupsServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        HireService service = new HireService(dataSource());
        try {
            List<HireService.Due> due = service.dueList(user);
            final Map<Long, String> names = new HashMap<Long, String>();
            List<HireService.Entry> entries = new ArrayList<HireService.Entry>();
            for (HireService.Due d : due) {
                names.put(d.getEmployeeId(), d.getHire().getName());
                entries.add(new HireService.Entry(d.getEmployeeId(), d.getMilestone(),
                        req.getParameter("rating_" + d.getKey()), req.getParameter("comment_" + d.getKey())));
            }
            boolean anyFilled = false;
            for (HireService.Due d : due) {
                String rt = req.getParameter("rating_" + d.getKey());
                anyFilled |= rt != null && !rt.trim().isEmpty();
            }
            // Only store a signature when something will be saved with it.
            Long signature = anyFilled ? SignatureParam.resolve(req, new CertificationService(dataSource()), user) : null;
            HireService.ManyResult r = service.writeMany(user, entries, signature, id -> names.get(id));
            if (r.getFailed().isEmpty()) {
                Flash.set(req, Msg.of("hire.bulkSaved", r.getSaved().size()));
            } else {
                Flash.setError(req, Msg.of("hire.bulkSavedSome", r.getSaved().size(), String.join(", ", r.getFailed())));
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/home");
    }
}
