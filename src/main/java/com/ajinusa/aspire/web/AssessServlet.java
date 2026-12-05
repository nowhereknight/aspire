package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.LineSections;
import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.service.CertificationService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Record an assessment (TL/SV) at /certs/assess?employee= in two steps:
 *   1. pick the section (only the ones this person may assess for this worker);
 *   2. ?employee=&section= : the four ratings (Quality, Safety, Cycle time, Standard
 *      work; required, owner 2026-11-30), level (I, L, U, O) and note -> PENDING
 *      (per section, no station checks).
 * The service checks everything again when the form is sent.
 */
@WebServlet("/certs/assess")
public class AssessServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long employeeId = longParam(req, "employee");
        // Started from the roster (pop-up or "Certify T/M"): go back to the roster afterwards
        // (owner, 2026-11-30), and problems are told there instead of an error page.
        String back = safeBack(req.getParameter("back"));
        if (employeeId == null) {
            if (back != null) {
                Flash.setError(req, Msg.of("roster.certifyPick")); // "Certify T/M" without a pick
                redirect(req, resp, back);
                return;
            }
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        Long sectionId = longParam(req, "section");
        CertificationService service = new CertificationService(dataSource());
        req.setAttribute("back", back);
        try {
            com.ajinusa.aspire.model.UserRow worker = service.worker(employeeId);
            req.setAttribute("worker", worker);
            List<LineSections> choices = service.assessableSections(user(req), employeeId);
            SectionRow section = sectionId == null ? null : find(choices, sectionId);
            if (back != null && sectionId != null && section == null) {
                // "Certify T/M" on a section this user may not assess this person for.
                Flash.setError(req, Msg.of("roster.certifyNotYours",
                        worker.getLastName() + ", " + worker.getFirstName()));
                redirect(req, resp, back);
                return;
            }
            if (choices.isEmpty()) {
                resp.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            if (section == null) {
                req.setAttribute("choices", choices);
                render(req, resp, "certs/assess-section.jsp");
                return;
            }
            req.setAttribute("section", section);
            req.setAttribute("line", service.line(section.getLineId()));
            req.setAttribute("levels", service.levels());
            req.setAttribute("items", CertificationService.ITEMS);
            req.setAttribute("ratings", CertificationService.RATINGS);
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "certs/assess.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long employeeId = longParam(req, "employee");
        Long sectionId = longParam(req, "section");
        if (employeeId == null || sectionId == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String back = safeBack(req.getParameter("back"));
        try {
            // The TL signs the assessment (owner, 2026-12-01); a bundle can reuse one signature.
            CertificationService service = new CertificationService(dataSource());
            // An SV recording it signs too (owner, 2026-12-03): then no TL signature is needed.
            Long signature = user(req).isTl() || user(req).isSv() ? SignatureParam.resolve(req, service, user(req)) : null;
            Long rosterId = longParam(req, "roster");
            boolean onRoster = rosterId != null && back != null;
            // An SV filling a roster certifies (owner, 2026-12-04): no TL needed, approved and
            // signed at once with the SV's one signature.
            boolean approved = false;
            if (onRoster && user(req).isSv()) {
                approved = service.assessAndApproveOnRoster(user(req), employeeId, sectionId,
                        req.getParameter("level"), ratings(req), req.getParameter("note"), signature);
            } else {
                service.assessSigned(user(req), employeeId, sectionId,
                        req.getParameter("level"), ratings(req), req.getParameter("note"), signature);
            }
            // Assessed from the roster (owner, 2026-12-04): the person is there, so their place
            // on that section is marked present (unless the TL marked them absent).
            boolean present = onRoster
                    && new com.ajinusa.aspire.service.RosterService(dataSource())
                            .markPresentAfterAssess(user(req), rosterId, employeeId, sectionId);
            Flash.set(req, Msg.of(approved ? (present ? "cert.approvedOnRosterPresent" : "cert.approvedOnRoster")
                    : (present ? "cert.recordedPresent" : "cert.recorded")));
            redirect(req, resp, back != null ? back : "/certs/worker?id=" + employeeId);
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
            if (back != null && "popup".equals(req.getParameter("from"))) {
                // From the roster pop-up: back to the roster, the pop-up open on this person.
                redirect(req, resp, back + "#certify-" + employeeId + "-" + sectionId);
                return;
            }
            redirect(req, resp, "/certs/assess?" + com.ajinusa.aspire.model.Page.query("employee",
                    String.valueOf(employeeId), "section", String.valueOf(sectionId), "back", back,
                    "roster", req.getParameter("roster")));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    /** The four ratings from the form (rating_quality ...), in CertificationService.ITEMS order. */
    static List<String> ratings(HttpServletRequest req) {
        List<String> out = new java.util.ArrayList<String>();
        for (String item : CertificationService.ITEMS) {
            out.add(req.getParameter("rating_" + item));
        }
        return out;
    }

    private static SectionRow find(List<LineSections> choices, long sectionId) {
        for (LineSections ls : choices) {
            for (SectionRow s : ls.getSections()) {
                if (s.getSectionId() == sectionId) {
                    return s;
                }
            }
        }
        return null;
    }
}
