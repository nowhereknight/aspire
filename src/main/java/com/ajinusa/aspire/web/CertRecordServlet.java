package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.CertRow;
import com.ajinusa.aspire.service.CertificationService;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Printable certification record (owner, 2026-12-01; IATF 16949 7.2 training records),
 * with the team leader's and the supervisor's signatures:
 *   /certs/record?cert=ID    one certification
 *   /certs/record?worker=ID  every certification of a worker, newest first per section
 * Anyone signed in may print (as they may see the certifications). The browser prints it
 * or saves it as PDF ("Print" button); print date and printed-by are on the page.
 */
@WebServlet("/certs/record")
public class CertRecordServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long certId = longParam(req, "cert");
        Long workerId = longParam(req, "worker");
        if (certId == null && workerId == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        CertificationService service = new CertificationService(dataSource());
        try {
            List<CertRow> certs = new ArrayList<CertRow>();
            if (certId != null) {
                CertRow c = service.cert(user(req), certId);
                certs.add(c);
                workerId = c.getEmployeeId();
                req.setAttribute("single", true);
            } else {
                certs.addAll(service.workerCerts(user(req), workerId));
                // The whole record also lists days worked per section (Phase 6).
                req.setAttribute("daysWorked", new com.ajinusa.aspire.service.ReportService(dataSource()).daysWorked(workerId));
            }
            req.setAttribute("worker", service.worker(workerId));
            req.setAttribute("certs", certs);
            req.setAttribute("places", places(certs, certId != null));
            LocalDateTime now = LocalDateTime.now(AppClock.INSTANCE);
            req.setAttribute("printedAt", now.toLocalDate() + " " + String.format("%02d:%02d", now.getHour(), now.getMinute()));
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "certs/record.jsp");
    }

    /** One section's line picture on the printed record. */
    public static final class Place {
        private final CertRow cert;
        private final com.ajinusa.aspire.service.LayoutService.Layout layout;

        Place(CertRow cert, com.ajinusa.aspire.service.LayoutService.Layout layout) {
            this.cert = cert;
            this.layout = layout;
        }

        /** The certification the picture is for (line, section, stations). */
        public CertRow getCert() { return cert; }
        public com.ajinusa.aspire.service.LayoutService.Layout getLayout() { return layout; }
    }

    /**
     * "Where on the line" on the printed record (owner, 2026-12-11): the line picture with the section's
     * stations marked, as on the certification page. One certification: its section. The whole record: each
     * section with a current (active or pending) certification, once. Only lines with a picture on which
     * that section's stations are marked (CertServlet.marked); the picture is the live one.
     */
    private List<Place> places(List<CertRow> certs, boolean single) throws SQLException {
        com.ajinusa.aspire.service.LayoutService layouts = new com.ajinusa.aspire.service.LayoutService(dataSource());
        java.util.Map<Long, com.ajinusa.aspire.service.LayoutService.Layout> byLine =
                new java.util.HashMap<Long, com.ajinusa.aspire.service.LayoutService.Layout>();
        java.util.Set<Long> sections = new java.util.HashSet<Long>();
        List<Place> out = new ArrayList<Place>();
        for (CertRow c : certs) {
            if (!single && !(c.isActive() || c.isPending())) {
                continue;
            }
            if (!sections.add(c.getSectionId())) {
                continue;
            }
            com.ajinusa.aspire.service.LayoutService.Layout lay = byLine.get(c.getLineId());
            if (lay == null) {
                lay = layouts.lineLayout(c.getLineId());
                byLine.put(c.getLineId(), lay);
            }
            if (lay.getImage() != null && CertServlet.marked(lay, c.getSectionId())) {
                out.add(new Place(c, lay));
            }
        }
        return out;
    }
}
