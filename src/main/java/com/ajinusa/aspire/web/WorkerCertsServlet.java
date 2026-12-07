package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.CertRow;
import com.ajinusa.aspire.service.CertificationService;
import com.ajinusa.aspire.util.UserException;

/**
 * One worker's certifications at /certs/worker?id= (every signed-in role):
 * current ones (ACTIVE, including expired, and PENDING) and the history
 * (superseded, voided, rejected). TLs/SVs who may assess this worker get a
 * "Record assessment" button.
 */
@WebServlet("/certs/worker")
public class WorkerCertsServlet extends BaseServlet {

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
            req.setAttribute("worker", service.worker(id));
            List<CertRow> current = new ArrayList<CertRow>();
            List<CertRow> history = new ArrayList<CertRow>();
            for (CertRow c : service.workerCerts(user(req), id)) {
                (c.isActive() || c.isPending() ? current : history).add(c);
            }
            req.setAttribute("current", current);
            req.setAttribute("history", history);
            req.setAttribute("canAssess", !service.assessableSections(user(req), id).isEmpty());
            // Days worked per section, last 12 months (Phase 6 worker record).
            req.setAttribute("daysWorked", new com.ajinusa.aspire.service.ReportService(dataSource()).daysWorked(id));
            // Training certificates (owner, 2026-12-05).
            req.setAttribute("trainingCerts",
                    new com.ajinusa.aspire.service.TrainingService(dataSource()).personCerts(user(req), id));
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "certs/worker.jsp");
    }
}
