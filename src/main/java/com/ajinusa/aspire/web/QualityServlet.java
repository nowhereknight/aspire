package com.ajinusa.aspire.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.MultipartConfig;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.model.QualityDefect;
import com.ajinusa.aspire.service.CertificationService;
import com.ajinusa.aspire.service.QualityService;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Quality defects (owner, 2026-12-11; rules in QualityService):
 *  /quality             = the list (everyone signed in): search, line, show, sortable, batches;
 *  /quality/new         = QUALITY / ADMIN record a defect (title, lines, date, description, pictures);
 *  /quality/defect?id=  = one defect: every occurrence with pictures and signatures. POST action =
 *                         sign (TL / SV), recur, pictures, edit (QUALITY / ADMIN);
 *  /quality/signoff?occurrence= = the TL / SV's tablet page: team members working now sign. POST = workerSign;
 *  /quality/picture?id=, /quality/signature?id= = a picture / a team member's drawn signature.
 * Pictures stay in memory while uploading (fileSizeThreshold above the per-file limit).
 */
@WebServlet({"/quality", "/quality/new", "/quality/defect", "/quality/signoff", "/quality/picture",
        "/quality/signature", "/quality/record"})
@MultipartConfig(maxFileSize = QualityServlet.MAX_FILE,
        maxRequestSize = QualityServlet.MAX_FILE * QualityService.MAX_PICTURES + 200_000,
        fileSizeThreshold = (int) QualityServlet.MAX_FILE + 1)
public class QualityServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    /** A little above the service's 10 MB, so a slightly larger file gets the clear message. */
    static final long MAX_FILE = 12L * 1024 * 1024;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        QualityService service = new QualityService(dataSource());
        String path = req.getServletPath();
        try {
            switch (path) {
                case "/quality/picture": {
                    Long id = longParam(req, "id");
                    Object[] pic = id == null ? null : service.picture(id);
                    if (pic == null) {
                        resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                        return;
                    }
                    send(resp, (String) pic[0], (byte[]) pic[1], "private, max-age=86400");
                    return;
                }
                case "/quality/signature": {
                    Long id = longParam(req, "id");
                    byte[] png = id == null ? null : service.workerSignature(id);
                    if (png == null) {
                        resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                        return;
                    }
                    send(resp, "image/png", png, "private, no-store");
                    return;
                }
                case "/quality/new":
                    req.setAttribute("kind", kind(req));
                    if (!QualityService.mayRecord(user, kind(req))) {
                        resp.sendError(HttpServletResponse.SC_FORBIDDEN);
                        return;
                    }
                    formLists(req, service);
                    req.setAttribute("today", today());
                    // Shown again after a problem: what was picked stays picked (the JSP reads param.*).
                    req.setAttribute("picked", new java.util.HashSet<Long>(
                            "POST".equals(req.getMethod()) ? lineIds(req) : new ArrayList<Long>()));
                    render(req, resp, "quality/new.jsp");
                    return;
                case "/quality/record": {
                    Long id = longParam(req, "id");
                    Long line = longParam(req, "line");
                    if (id != null) {
                        QualityDefect one = service.view(user, id);
                        req.setAttribute("defects", java.util.Collections.singletonList(one));
                        req.setAttribute("kind", one.getKind());
                    } else if (line != null) {
                        QualityService.LineRecord r = service.lineRecord(user, line);
                        // One kind of floor training per printout (the list page sends its kind).
                        String k = kind(req);
                        r.getDefects().removeIf(x -> !k.equals(x.getKind()));
                        req.setAttribute("kind", k);
                        req.setAttribute("lineRecord", r);
                        req.setAttribute("defects", r.getDefects());
                    } else {
                        resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                        return;
                    }
                    req.setAttribute("shiftNames", shiftNames(service));
                    java.time.LocalDateTime now = java.time.LocalDateTime.now(AppClock.INSTANCE);
                    req.setAttribute("printedAt", now.toLocalDate() + " "
                            + String.format("%02d:%02d", now.getHour(), now.getMinute()));
                    render(req, resp, "quality/record.jsp");
                    return;
                }
                case "/quality/defect": {
                    Long id = longParam(req, "id");
                    if (id == null) {
                        resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                        return;
                    }
                    QualityDefect d = service.view(user, id);
                    req.setAttribute("d", d);
                    req.setAttribute("kind", d.getKind());
                    req.setAttribute("shiftNames", shiftNames(service));
                    req.setAttribute("today", today());
                    if (d.isCanRecord()) {
                        formLists(req, service);
                        java.util.Set<Long> picked = new java.util.HashSet<Long>();
                        for (QualityDefect.LineRef l : d.getLines()) {
                            picked.add(l.getLineId());
                        }
                        req.setAttribute("picked", picked);
                    }
                    render(req, resp, "quality/defect.jsp");
                    return;
                }
                case "/quality/signoff": {
                    Long occ = longParam(req, "occurrence");
                    if (occ == null) {
                        resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                        return;
                    }
                    try {
                        QualityService.Signoff so = service.signoff(user, occ);
                        req.setAttribute("so", so);
                        req.setAttribute("kind", so.getDefect().getKind());
                    } catch (UserException e) {
                        // Not theirs (or not signed yet): back to the defect with the reason.
                        Flash.setError(req, e.getMsg());
                        Long defect = defectOf(service, user, occ);
                        redirect(req, resp, defect == null ? "/quality" : "/quality/defect?id=" + defect);
                        return;
                    }
                    req.setAttribute("shiftNames", shiftNames(service));
                    render(req, resp, "quality/signoff.jsp");
                    return;
                }
                default:
                    list(req, resp, user, service);
            }
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void list(HttpServletRequest req, HttpServletResponse resp, CurrentUser user, QualityService service)
            throws SQLException, ServletException, IOException {
        String kind = kind(req);
        List<QualityDefect> all = service.list(user);
        all.removeIf(d -> !kind.equals(d.getKind()));
        String fq = blank(req.getParameter("q"));
        Long fline = longParam(req, "line");
        String fshow = blank(req.getParameter("show"));
        if (fshow != null && !QualityService.SHOWS.contains(fshow)) {
            fshow = null;
        }
        String fcat = blank(req.getParameter("cat"));
        if (fcat != null && (QualityDefect.GENERAL.equals(kind) || !QualityDefect.CATEGORIES.containsKey(fcat))) {
            fcat = null;
        }
        PageRequest pr = PageRequest.parse(req.getParameter("page"), req.getParameter("size"),
                req.getParameter("sort"), req.getParameter("dir"), QualityService.SORT_KEYS,
                QualityService.DEFAULT_SORT, false);
        Page<QualityDefect> pg = QualityService.page(all, kind, fq, fline, fcat, fshow, pr)
                .withFilters(Page.query("kind", QualityDefect.GENERAL.equals(kind) ? kind : null, "q", fq, "line", fline == null ? null : fline.toString(), "cat", fcat,
                        "show", fshow));
        int mine = 0;
        int kept = 0;
        for (QualityDefect d : all) {
            mine += d.isMySlotOpen() ? 1 : 0;
            kept += d.isDiscarded() ? 0 : 1;
        }
        req.setAttribute("keptCount", kept);
        req.setAttribute("fcat", fcat);
        req.setAttribute("categories", QualityDefect.CATEGORIES);
        req.setAttribute("pg", pg);
        req.setAttribute("allCount", all.size());
        req.setAttribute("mineCount", mine);
        req.setAttribute("fq", fq);
        req.setAttribute("fline", fline);
        req.setAttribute("fshow", fshow);
        req.setAttribute("lines", service.lineChoices());
        req.setAttribute("canRecord", QualityService.mayRecord(user, kind));
        req.setAttribute("kind", kind);
        render(req, resp, "quality/list.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        QualityService service = new QualityService(dataSource());
        String path = req.getServletPath();
        try {
            if ("/quality/new".equals(path)) {
                QualityService.Request r = new QualityService.Request();
                defectInput(req, r);
                r.kind = kind(req);
                r.occurrence = occurrenceInput(req);
                r.pictures = pictures(req);
                long id = service.create(user, r);
                Flash.set(req, Msg.of(QualityDefect.GENERAL.equals(r.kind) ? "floor.generalCreated" : "quality.created"));
                redirect(req, resp, "/quality/defect?id=" + id);
                return;
            }
            if ("/quality/signoff".equals(path)) {
                Long occ = longParam(req, "occurrence");
                Long emp = longParam(req, "employee");
                if (occ == null || emp == null) {
                    throw new UserException("error.invalidInput");
                }
                try {
                    Flash.set(req, Msg.of("quality.workerSigned", service.workerSign(user, occ, emp,
                            req.getParameter("workerSignature"))));
                } catch (UserException e) {
                    Flash.setError(req, e.getMsg());
                }
                redirect(req, resp, "/quality/signoff?occurrence=" + occ);
                return;
            }
            if (!"/quality/defect".equals(path)) {
                resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            Long id = longParam(req, "id");
            if (id == null) {
                resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            String action = req.getParameter("action");
            String anchor = "";
            try {
                if ("sign".equals(action)) {
                    Long occ = longParam(req, "occurrence");
                    if (occ == null) {
                        throw new UserException("error.invalidInput");
                    }
                    Long sig = SignatureParam.resolve(req, new CertificationService(dataSource()), user);
                    int n = service.signMine(user, occ, sig);
                    Flash.set(req, Msg.of("quality.signedSlots", n));
                    anchor = "#occ-" + occ;
                } else if ("recur".equals(action)) {
                    int n = service.recur(user, id, occurrenceInput(req), pictures(req));
                    boolean general = service.view(user, id).isGeneral();
                    Flash.set(req, general ? Msg.of("floor.repeated", n) : Msg.of("quality.recurred", n - 1));
                } else if ("editOccurrence".equals(action)) {
                    Long occ = longParam(req, "occurrence");
                    if (occ == null) {
                        throw new UserException("error.invalidInput");
                    }
                    boolean changed = service.editOccurrence(user, occ, occurrenceInput(req));
                    Flash.set(req, Msg.of(changed ? "common.saved" : "areas.nothingChanged"));
                    anchor = "#occ-" + occ;
                } else if ("discardOccurrence".equals(action)) {
                    Long occ = longParam(req, "occurrence");
                    if (occ == null) {
                        throw new UserException("error.invalidInput");
                    }
                    service.discardOccurrence(user, occ, req.getParameter("note"));
                    Flash.set(req, Msg.of("quality.occurrenceDiscarded"));
                } else if ("discard".equals(action)) {
                    service.discard(user, id, req.getParameter("note"));
                    Flash.set(req, Msg.of("quality.discarded"));
                } else if ("removePicture".equals(action)) {
                    Long pic = longParam(req, "picture");
                    if (pic == null) {
                        throw new UserException("error.invalidInput");
                    }
                    service.removePicture(user, pic);
                    Flash.set(req, Msg.of("quality.pictureRemoved"));
                    Long occ = longParam(req, "occurrence");
                    anchor = occ == null ? "" : "#occ-" + occ;
                } else if ("pictures".equals(action)) {
                    Long occ = longParam(req, "occurrence");
                    if (occ == null) {
                        throw new UserException("error.invalidInput");
                    }
                    Flash.set(req, Msg.of("quality.picturesAdded", service.addPictures(user, occ, pictures(req))));
                    anchor = "#occ-" + occ;
                } else if ("edit".equals(action)) {
                    QualityService.DefectInput in = new QualityService.DefectInput();
                    defectInput(req, in);
                    boolean changed = service.edit(user, id, in);
                    Flash.set(req, Msg.of(changed ? "common.saved" : "areas.nothingChanged"));
                } else {
                    throw new UserException("error.invalidInput");
                }
            } catch (UserException e) {
                Flash.setError(req, e.getMsg());
            }
            redirect(req, resp, "/quality/defect?id=" + id + anchor);
        } catch (UserException e) {
            // The new-defect form: shown again with what was typed (the JSP reads param.*).
            Flash.setError(req, e.getMsg());
            req.setAttribute("retry", Boolean.TRUE);
            doGet(req, resp);
        } catch (IllegalStateException e) {
            // A file (or the whole upload) over the limit.
            Flash.setError(req, Msg.of("quality.pictureTooBig", QualityService.MAX_PICTURE_BYTES / (1024 * 1024)));
            redirect(req, resp, "/quality/new".equals(path) ? "/quality/new?kind=" + kind(req)
                    : "/quality/defect?id=" + longParam(req, "id"));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // ------------------------------------------------------------------ helpers

    private static Long defectOf(QualityService service, CurrentUser user, long occurrenceId) {
        try {
            return service.defectOf(occurrenceId);
        } catch (SQLException e) {
            return null;
        }
    }

    /** The lists the defect forms need: lines, sections with stations, categories, where found. */
    private static void formLists(HttpServletRequest req, QualityService service) throws SQLException {
        req.setAttribute("lines", service.lineChoices());
        req.setAttribute("sections", service.sectionChoices());
        req.setAttribute("categories", QualityDefect.CATEGORIES);
        req.setAttribute("foundAts", QualityDefect.FOUND_AT);
    }

    /** Floor training kind from ?kind= (owner, 2026-12-11): GENERAL, else QUALITY. */
    static String kind(HttpServletRequest req) {
        return QualityDefect.GENERAL.equals(req.getParameter("kind")) ? QualityDefect.GENERAL : QualityDefect.QUALITY;
    }

    private static void defectInput(HttpServletRequest req, QualityService.DefectInput in) {
        in.title = req.getParameter("title");
        in.category = blank(req.getParameter("category"));
        in.type = blank(req.getParameter("type"));
        in.lineIds = lineIds(req);
        in.sectionId = optionalId(req.getParameter("section"));
        in.stationId = optionalId(req.getParameter("station"));
        in.critical = "Y".equals(req.getParameter("critical"));
    }

    private static QualityService.OccurrenceInput occurrenceInput(HttpServletRequest req) {
        QualityService.OccurrenceInput o = new QualityService.OccurrenceInput();
        o.occurredOn = CalendarServlet.date(req.getParameter("occurredOn"));
        o.description = req.getParameter("description");
        o.foundAt = blank(req.getParameter("foundAt"));
        o.rootCause = req.getParameter("rootCause");
        return o;
    }

    private static Long optionalId(String s) {
        if (s == null || s.trim().isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            throw new UserException("error.invalidInput");
        }
    }

    private static List<Long> lineIds(HttpServletRequest req) {
        List<Long> out = new ArrayList<Long>();
        String[] values = req.getParameterValues("line");
        if (values != null) {
            for (String v : values) {
                try {
                    out.add(Long.parseLong(v.trim()));
                } catch (RuntimeException e) {
                    throw new UserException("error.invalidInput");
                }
            }
        }
        return out;
    }

    /** Every file sent as "pictures" (several may be picked at once). */
    private static List<byte[]> pictures(HttpServletRequest req) throws IOException, ServletException {
        List<byte[]> out = new ArrayList<byte[]>();
        String type = req.getContentType();
        if (type == null || !type.toLowerCase(java.util.Locale.ROOT).startsWith("multipart/")) {
            return out;
        }
        for (Part p : req.getParts()) {
            if ("pictures".equals(p.getName()) && p.getSize() > 0) {
                out.add(readAll(p.getInputStream()));
            }
        }
        return out;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = input.read(buffer)) != -1) {
                out.write(buffer, 0, n);
                if (out.size() > MAX_FILE) {
                    break;
                }
            }
            return out.toByteArray();
        }
    }

    private static void send(HttpServletResponse resp, String type, byte[] data, String cache) throws IOException {
        resp.setContentType(type);
        resp.setHeader("X-Content-Type-Options", "nosniff");
        resp.setHeader("Cache-Control", cache);
        resp.setContentLength(data.length);
        resp.getOutputStream().write(data);
    }

    /** Shift code -> its name (three languages). */
    private static java.util.Map<String, com.ajinusa.aspire.util.LocalText> shiftNames(QualityService service)
            throws SQLException {
        java.util.Map<String, com.ajinusa.aspire.util.LocalText> out =
                new java.util.LinkedHashMap<String, com.ajinusa.aspire.util.LocalText>();
        for (com.ajinusa.aspire.model.ShiftOption s : service.shifts()) {
            out.put(s.getCode(), s.getName());
        }
        return out;
    }

    private static String today() {
        return java.time.LocalDate.now(AppClock.INSTANCE).toString();
    }

    private static String blank(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }
}
