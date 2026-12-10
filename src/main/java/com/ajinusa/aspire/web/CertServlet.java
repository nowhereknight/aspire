package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.CertRow;
import com.ajinusa.aspire.service.CertificationService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * One certification at /certs/cert?id= (every signed-in role can look):
 * level, dates, who assessed / decided / voided.
 * Buttons only for those allowed (the service checks again):
 *   action=approve (signed) | reject (SV of the worker's line + shift), action=void (SV or QUALITY),
 *   action=signTl (the worker's TL signs an assessment recorded without their signature).
 */
@WebServlet("/certs/cert")
public class CertServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long id = longParam(req, "id");
        if (id == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        CertificationService service = new CertificationService(dataSource());
        try {
            CertRow c = service.cert(user(req), id);
            req.setAttribute("c", c);
            // Where on the line (owner, 2026-12-10): the line picture with the section's
            // stations highlighted, shown live (not a copy kept with the certification).
            com.ajinusa.aspire.service.LayoutService.Layout lay =
                    new com.ajinusa.aspire.service.LayoutService(dataSource()).lineLayout(c.getLineId());
            if (lay.getImage() != null && marked(lay, c.getSectionId())) {
                req.setAttribute("certLayout", lay);
            }
            if (c.isCanVoid()) {
                req.setAttribute("reasons", service.voidReasons());
            }
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "certs/cert.jsp");
    }

    /** True when at least one station of the section has a box on the picture. */
    static boolean marked(com.ajinusa.aspire.service.LayoutService.Layout lay, long sectionId) {
        for (com.ajinusa.aspire.model.LayoutSpot sp : lay.getSpots()) {
            if (sp.getSection() != null && sp.getSection().getSectionId() == sectionId) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long id = longParam(req, "id");
        if (id == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        CertificationService service = new CertificationService(dataSource());
        String action = req.getParameter("action");
        try {
            if ("approve".equals(action)) {
                // The SV signs the approval (owner, 2026-12-01).
                Long signature = SignatureParam.resolve(req, service, user(req));
                if (signature == null) {
                    throw new UserException("cert.signRequired");
                }
                service.approve(user(req), id, req.getParameter("note"), signature);
                Flash.set(req, Msg.of("cert.approved"));
            } else if ("signTl".equals(action)) {
                // The worker's TL signs an assessment an SV (or a questionnaire) recorded.
                Long signature = SignatureParam.resolve(req, service, user(req));
                if (signature == null) {
                    throw new UserException("cert.signRequired");
                }
                service.signAsTl(user(req), id, signature);
                Flash.set(req, Msg.of("cert.tlSigned"));
            } else if ("reject".equals(action)) {
                service.reject(user(req), id, req.getParameter("note"));
                Flash.set(req, Msg.of("cert.rejected"));
            } else if ("void".equals(action)) {
                service.voidCert(user(req), id, req.getParameter("reason"), req.getParameter("note"));
                Flash.set(req, Msg.of("cert.voided"));
            } else {
                throw new UserException("error.invalidInput");
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/certs/cert?id=" + id);
    }
}
