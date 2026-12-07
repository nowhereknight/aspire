package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.Training;
import com.ajinusa.aspire.model.TrainingCert;
import com.ajinusa.aspire.service.CertificationService;
import com.ajinusa.aspire.service.TrainingService;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Trainings (owner, 2026-12-05). Everyone signed in may look; buttons only for those allowed.
 *  /trainings               = every training type (+ "New training" pop-up for the Training
 *                             Manager / ADMIN) and the certificates waiting for my approval;
 *  /trainings/training?id=  = one training: its rules, the stations that need it, every
 *                             certificate, "Record certificate" (Training Manager), "Edit training";
 *  /trainings/cert?id=      = one certificate: approve / reject (approver), void (Training Manager, QUALITY).
 */
@WebServlet({"/trainings", "/trainings/training", "/trainings/cert"})
public class TrainingsServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        TrainingService service = new TrainingService(dataSource());
        req.setAttribute("canManage", TrainingService.mayManage(user));
        req.setAttribute("canRecord", TrainingService.mayRecord(user));
        req.setAttribute("approvers", Training.APPROVERS);
        try {
            switch (req.getServletPath()) {
                case "/trainings/training": {
                    Long id = longParam(req, "id");
                    if (id == null) {
                        resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                        return;
                    }
                    req.setAttribute("tr", service.training(id));
                    req.setAttribute("certs", service.certsOf(user, id));
                    req.setAttribute("stations", service.stationsNeeding(id));
                    req.setAttribute("today", LocalDate.now(AppClock.INSTANCE).toString());
                    render(req, resp, "trainings/training.jsp");
                    return;
                }
                case "/trainings/cert": {
                    Long id = longParam(req, "id");
                    if (id == null) {
                        resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                        return;
                    }
                    TrainingCert c = service.cert(user, id);
                    req.setAttribute("c", c);
                    req.setAttribute("tr", service.training(c.getTrainingId()));
                    render(req, resp, "trainings/cert.jsp");
                    return;
                }
                default:
                    req.setAttribute("trainings", service.trainings());
                    req.setAttribute("waiting", service.waitingForMe(user));
                    render(req, resp, "trainings/list.jsp");
            }
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        TrainingService service = new TrainingService(dataSource());
        String action = req.getParameter("action");
        String back = "/trainings";
        try {
            if ("save".equals(action)) {
                TrainingService.TrainingForm f = new TrainingService.TrainingForm();
                f.id = longParam(req, "id");
                f.name = req.getParameter("name");
                f.nameEs = req.getParameter("nameEs");
                f.nameKo = req.getParameter("nameKo");
                f.description = req.getParameter("description");
                f.validityMonths = req.getParameter("validityMonths");
                f.passingScore = req.getParameter("passingScore");
                f.approverRole = req.getParameter("approverRole");
                f.driver = checked(req, "driver");
                f.active = f.id == null || checked(req, "active");
                if (f.id != null) {
                    back = "/trainings/training?id=" + f.id;
                }
                long id = service.saveTraining(user, f);
                back = "/trainings/training?id=" + id;
                Flash.set(req, Msg.of(f.id == null ? "training.added" : "common.saved"));
            } else if ("record".equals(action)) {
                TrainingService.RecordForm f = new TrainingService.RecordForm();
                Long tid = longParam(req, "training");
                if (tid == null) {
                    throw new UserException("error.invalidInput");
                }
                back = "/trainings/training?id=" + tid;
                f.trainingId = tid;
                f.pickId = longParam(req, "pick");
                f.typed = req.getParameter("who");
                f.trainedOn = CalendarServlet.date(req.getParameter("trainedOn"));
                f.score = req.getParameter("score");
                f.passed = checked(req, "passed");
                f.trainer = req.getParameter("trainer");
                f.note = req.getParameter("note");
                f.signatureId = SignatureParam.resolve(req, new CertificationService(dataSource()), user);
                long certId = service.record(user, f);
                TrainingCert c = service.cert(user, certId);
                // One message per outcome (keys listed so the language test sees them).
                String key = "ACTIVE".equals(c.getStatus()) ? "training.recorded.ACTIVE"
                        : "PENDING".equals(c.getStatus()) ? "training.recorded.PENDING" : "training.recorded.FAILED";
                Flash.set(req, Msg.of(key, c.getName()));
            } else if ("approve".equals(action) || "reject".equals(action) || "void".equals(action)) {
                Long id = longParam(req, "id");
                if (id == null) {
                    throw new UserException("error.invalidInput");
                }
                back = "/trainings/cert?id=" + id;
                if ("void".equals(action)) {
                    service.voidCert(user, id, req.getParameter("note"));
                    Flash.set(req, Msg.of("training.voided"));
                } else {
                    boolean approve = "approve".equals(action);
                    service.decide(user, id, approve, req.getParameter("note"),
                            approve ? SignatureParam.resolve(req, new CertificationService(dataSource()), user) : null);
                    Flash.set(req, Msg.of(approve ? "training.approved" : "training.rejected"));
                }
            } else {
                throw new UserException("error.invalidInput");
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, back);
    }
}
