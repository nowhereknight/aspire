package com.ajinusa.aspire.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.MultipartConfig;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.HireTraining;
import com.ajinusa.aspire.model.NewHire;
import com.ajinusa.aspire.service.HireService;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * New-hire training sessions (owner, 2026-12-05):
 *  /newhires/trainings = every session (date, topic, attendees, PDFs attached); "New session"
 *                        pop-up with the recent hires to tick (Training Manager, HR, ADMIN).
 *  /newhires/training  = one session: details, attendees (add by ticking or look-up, remove),
 *                        PDFs (attendance list, test results, other: attach, open, remove).
 *  /newhires/file      = one PDF, shown in the browser, for anyone who may see new hires.
 */
@WebServlet({"/newhires/trainings", "/newhires/training", "/newhires/file"})
@MultipartConfig(maxFileSize = HireService.MAX_FILE_BYTES,
        maxRequestSize = HireService.MAX_FILE_BYTES + 200_000L,
        fileSizeThreshold = 1024 * 1024)
public class HireTrainingServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        if (!HireService.maySee(user)) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        HireService service = new HireService(dataSource());
        try {
            if ("/newhires/file".equals(req.getServletPath())) {
                Long id = longParam(req, "id");
                Object[] f = id == null ? null : service.file(user, id);
                if (f == null) {
                    resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                    return;
                }
                byte[] pdf = (byte[]) f[1];
                String name = ((String) f[0]).replaceAll("[\"\\\\\\r\\n]", "_");
                resp.setContentType("application/pdf");
                resp.setHeader("X-Content-Type-Options", "nosniff");
                resp.setHeader("Cache-Control", "private, no-store");
                resp.setHeader("Content-Disposition", "inline; filename=\"" + name.replaceAll("[^\\x20-\\x7E]", "_") + "\"");
                resp.setContentLength(pdf.length);
                resp.getOutputStream().write(pdf);
                return;
            }
            req.setAttribute("canRecord", HireService.mayRecordSessions(user));
            req.setAttribute("fileKinds", HireTraining.FILE_KINDS);
            req.setAttribute("today", LocalDate.now(AppClock.INSTANCE).toString());
            if ("/newhires/training".equals(req.getServletPath())) {
                Long id = longParam(req, "id");
                if (id == null) {
                    resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                    return;
                }
                HireTraining s = service.session(user, id);
                req.setAttribute("s", s);
                // New hires not on the session yet, to tick.
                List<NewHire> others = new ArrayList<NewHire>();
                if (HireService.mayRecordSessions(user)) {
                    for (NewHire h : service.list(user)) {
                        boolean on = false;
                        for (HireTraining.Attendee a : s.getAttendees()) {
                            on |= a.getEmployeeId() == h.getEmployeeId();
                        }
                        if (!on) {
                            others.add(h);
                        }
                    }
                }
                req.setAttribute("others", others);
                render(req, resp, "newhires/training.jsp");
                return;
            }
            req.setAttribute("sessions", service.sessions(user));
            if (HireService.mayRecordSessions(user)) {
                req.setAttribute("hires", service.list(user));
            }
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "newhires/trainings.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        HireService service = new HireService(dataSource());
        Long id = longParam(req, "id");
        String action = req.getParameter("action");
        String back = id == null ? "/newhires/trainings" : "/newhires/training?id=" + id;
        try {
            if ("save".equals(action)) {
                HireService.SessionForm f = new HireService.SessionForm();
                f.id = id;
                f.heldOn = date(req.getParameter("heldOn"));
                f.topic = req.getParameter("topic");
                f.trainer = req.getParameter("trainer");
                f.note = req.getParameter("note");
                f.active = id == null || checked(req, "active");
                f.attendees = ids(req.getParameterValues("employee"));
                long saved = service.saveSession(user, f);
                Flash.set(req, Msg.of(id == null ? "hire.sessionAdded" : "common.saved"));
                back = "/newhires/training?id=" + saved;
            } else if (id == null) {
                throw new UserException("error.invalidInput");
            } else if ("addPeople".equals(action)) {
                List<Long> people = ids(req.getParameterValues("employee"));
                Long picked = longParam(req, "pick");
                if (picked != null) {
                    people.add(picked);
                }
                int n = service.addAttendees(user, id, people);
                Flash.set(req, Msg.of("hire.peopleAdded", n));
                back += "#attendees";
            } else if ("removePerson".equals(action)) {
                Long e = longParam(req, "employee");
                if (e == null) {
                    throw new UserException("error.invalidInput");
                }
                service.removeAttendee(user, id, e);
                Flash.set(req, Msg.of("hire.personRemoved"));
                back += "#attendees";
            } else if ("addFile".equals(action)) {
                Part part;
                try {
                    part = req.getPart("file");
                } catch (IllegalStateException tooBig) {
                    throw new UserException("hire.fileTooBig");
                }
                if (part == null || part.getSize() == 0) {
                    throw new UserException("import.chooseFile");
                }
                byte[] bytes;
                try (InputStream in = part.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                    }
                    bytes = out.toByteArray();
                }
                service.addFile(user, id, req.getParameter("kind"), part.getSubmittedFileName(), bytes);
                Flash.set(req, Msg.of("hire.fileAdded"));
                back += "#files";
            } else if ("removeFile".equals(action)) {
                Long f = longParam(req, "file");
                if (f == null) {
                    throw new UserException("error.invalidInput");
                }
                service.removeFile(user, id, f);
                Flash.set(req, Msg.of("hire.fileRemoved"));
                back += "#files";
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

    private static LocalDate date(String s) {
        try {
            return s == null || s.trim().isEmpty() ? null : LocalDate.parse(s.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static List<Long> ids(String[] values) {
        List<Long> out = new ArrayList<Long>();
        if (values != null) {
            for (String v : values) {
                try {
                    out.add(Long.parseLong(v.trim()));
                } catch (NumberFormatException ignored) {
                    // not an id: skipped
                }
            }
        }
        return out;
    }
}
