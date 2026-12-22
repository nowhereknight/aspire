package com.ajinusa.aspire.web;

import java.io.IOException;
import java.io.Serializable;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.service.CertificationService;
import com.ajinusa.aspire.service.RosterService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * One roster at /roster/line?line=&date=&shift= (everyone may look).
 * POST actions (TL/SV of the line on that shift, or ADMIN; the service checks):
 *   start, add (every filled section box at once), attendance (assignment + PRESENT/ABSENT/UNKNOWN),
 *   confirm.
 */
@WebServlet("/roster/line")
public class RosterServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long lineId = longParam(req, "line");
        if (lineId == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        RosterService service = new RosterService(dataSource());
        try {
            // No date given: the shift running now opens its own work date (a night shift
            // after midnight is still yesterday's); any other shift opens today.
            String shift = req.getParameter("shift");
            com.ajinusa.aspire.model.ShiftMoment now = new com.ajinusa.aspire.service.ClockService(dataSource()).now();
            req.setAttribute("moment", now);
            if (shift == null || shift.isEmpty()) {
                // No shift given: the shift running now (else the person's first shift).
                shift = now.getShift() != null ? now.getShiftCode() : service.defaultShift(user(req));
            }
            LocalDate date = RosterListServlet.date(req, shift != null && shift.equals(now.getShiftCode())
                    ? now.getWorkDate() : service.today());
            // Shared crews (owner, 2026-12-03): one tab per line; none given = the line the crew is on now.
            RosterService.RosterView view = service.view(user(req), lineId, date, shift, longParam(req, "tab"));
            req.setAttribute("v", view);
            // Overtime (Phase 8): people of the shift before who stay, their reminder/alarm.
            req.setAttribute("ot", new com.ajinusa.aspire.service.OvertimeService(dataSource())
                    .rosterFlags(view.getDay(), now));
            // Clock-ins (Phase 5): who clocked in but is on no roster yet (GREY flag).
            req.setAttribute("clockIns", service.clockIns(date, shift));
            // Quality defects (owner, 2026-12-11): people on this roster who still have to sign one.
            if (view.getDay() != null) {
                req.setAttribute("qualityAsks", new com.ajinusa.aspire.service.QualityService(dataSource())
                        .toSignOnRoster(user(req), view.getDay().getLineId(), date, shift));
            }
            // Layout pictures of the line and its sublines (owner, 2026-12-01): each shown
            // above its own line's sections (line_id -> picture; lines without one are skipped).
            java.util.Map<Long, com.ajinusa.aspire.service.LayoutService.Layout> layoutOf =
                    new java.util.HashMap<Long, com.ajinusa.aspire.service.LayoutService.Layout>();
            // Shared crews (Phase 7): the pictures of every main line on the roster.
            for (com.ajinusa.aspire.service.LayoutService.Layout l : new com.ajinusa.aspire.service.LayoutService(
                    dataSource()).familyLayouts(view.getBundleLineIds())) {
                layoutOf.put(l.getLine().getLineId(), l);
            }
            req.setAttribute("layoutOf", layoutOf);
            // Part produced (owner, 2026-12-10): a short spinning 3D video (or a still picture) of the part,
            // shown small over the layout picture. One per picture page (line id): the line's own, else its
            // main line's (a subline without one); lines with neither are left out.
            com.ajinusa.aspire.service.PartVideoService parts = new com.ajinusa.aspire.service.PartVideoService(dataSource());
            java.util.Map<Long, com.ajinusa.aspire.service.PartVideoService.Media> partMedia =
                    new java.util.LinkedHashMap<Long, com.ajinusa.aspire.service.PartVideoService.Media>();
            for (Long pageLine : layoutOf.keySet()) {
                com.ajinusa.aspire.service.PartVideoService.Media m = parts.shown(pageLine);
                if (m != null) {
                    partMedia.put(pageLine, m);
                }
            }
            req.setAttribute("partMedia", partMedia);
            // Boxes whose person could not be added last time: shown again, filled in.
            req.setAttribute("retry", takeRetry(req, view.getDay() == null ? null : view.getDay().getRosterId()));
            List<RosterService.ToCertify> popup = toCertify(req, service,
                    view.getDay() == null ? null : view.getDay().getRosterId());
            req.setAttribute("toCertify", popup);
            if (!popup.isEmpty()) {
                // What the assessment form in the pop-up needs (same as /certs/assess).
                CertificationService certs = new CertificationService(dataSource());
                req.setAttribute("levels", certs.levels());
                req.setAttribute("items", CertificationService.ITEMS);
                req.setAttribute("ratings", CertificationService.RATINGS);
            }
            // Where an assessment started from this page comes back to.
            req.setAttribute("rosterPath", url(lineId, date, view.getShift()));
            req.setAttribute("shifts", service.shifts());
            req.setAttribute("prevDate", date.minusDays(1).toString());
            req.setAttribute("nextDate", date.plusDays(1).toString());
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "roster/roster.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long lineId = longParam(req, "line");
        if (lineId == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        RosterService service = new RosterService(dataSource());
        LocalDate date = RosterListServlet.date(req, service.today());
        String shift = req.getParameter("shift");
        String anchor = "";
        try {
            String action = req.getParameter("action");
            if ("start".equals(action)) {
                RosterService.StartResult r = service.start(user(req), lineId, date, shift);
                Flash.set(req, !r.isCopiedFromEarlier() ? Msg.of("roster.startedEmpty")
                        : r.getSkipped() > 0 ? Msg.of("roster.startedSkipped", r.getCopied(), r.getSkipped())
                        : Msg.of("roster.started", r.getCopied()));
            } else if ("add".equals(action)) {
                anchor = addAll(req, service);
            } else if ("attendance".equals(action)) {
                anchor = "#entry-" + longParam(req, "assignment");
                service.setAttendance(user(req), required(longParam(req, "assignment")), req.getParameter("value"));
            } else if ("swap".equals(action)) {
                // Move / Swap pop-up (owner, 2026-12-05): one person to another section of the
                // roster (main line or subline), or two people trade places; from now or whole shift.
                // target = "<sectionId>" (move there) or "<sectionId>-<assignmentId>" (swap with them).
                String target = req.getParameter("target") == null ? "" : req.getParameter("target");
                long toSection;
                Long with = null;
                try {
                    int dash = target.indexOf('-');
                    toSection = Long.parseLong(dash < 0 ? target : target.substring(0, dash));
                    with = dash < 0 ? null : Long.valueOf(target.substring(dash + 1));
                } catch (NumberFormatException e) {
                    throw new UserException("error.invalidInput");
                }
                RosterService.SwapResult done = service.swap(user(req), required(longParam(req, "assignment")),
                        toSection, with, "whole".equals(req.getParameter("from")));
                List<String> names = done.getNames();
                Flash.set(req, names.size() > 1 ? Msg.of("roster.swapped", names.get(0), names.get(1))
                        : Msg.of("roster.moved", names.get(0)));
                // Same as after "Add all" (owner, 2026-12-05): moved onto a section where they have no
                // certification (non-critical; critical ones were refused) -> the certify pop-up.
                if (!service.toCertify(done.getRosterId(), done.getMoved()).isEmpty()) {
                    req.getSession().setAttribute(CERTIFY_KEY, new Object[] {done.getRosterId(),
                            new ArrayList<long[]>(done.getMoved())});
                }
                anchor = "#section-" + toSection;
            } else if ("running".equals(action)) {
                service.setRunning(user(req), required(longParam(req, "roster")), required(longParam(req, "break")),
                        "Y".equals(req.getParameter("value")));
                anchor = "#breaks";
            } else if ("clear".equals(action)) {
                // "Clear roster" (owner, 2026-12-01): everyone off a draft, to start over.
                int removed = service.clear(user(req), required(longParam(req, "roster")));
                req.getSession().removeAttribute(CERTIFY_KEY); // the pop-up was about those people
                Flash.set(req, removed > 0 ? Msg.of("roster.cleared") : Msg.of("roster.nothingToClear"));
            } else if ("notRunning".equals(action)) {
                // Phase 7 (owner, 2026-12-03): the line does not run this date + shift.
                int people = service.markNotRunning(user(req), lineId, date, shift);
                req.getSession().removeAttribute(CERTIFY_KEY);
                Flash.set(req, people < 0 ? Msg.of("roster.notRunningAlready")
                        : people > 0 ? Msg.of("roster.notRunningSetPeople", people) : Msg.of("roster.notRunningSet"));
            } else if ("stop".equals(action)) {
                // Line stopped from a time (owner, 2026-12-04): nothing checked until it restarts.
                // "Now" or "Future time" (owner, 2026-12-10): running until a future time.
                boolean later = "later".equals(req.getParameter("when"));
                service.stopLine(user(req), required(longParam(req, "roster")), later ? req.getParameter("at") : null, later);
                Flash.set(req, later ? Msg.of("roster.stopPlannedSet") : Msg.of("roster.stoppedSet"));
            } else if ("restart".equals(action)) {
                // Also "Cancel the planned stop": restarting at or before the stop time undoes it.
                boolean cancel = "1".equals(req.getParameter("cancelPlanned"));
                service.restartLine(user(req), required(longParam(req, "roster")), req.getParameter("at"));
                Flash.set(req, Msg.of(cancel ? "roster.stopCancelled" : "roster.restartedSet"));
            } else if ("lineOff".equals(action)) {
                // Roster groups (owner, 2026-12-21): one line of the group won't run today (or runs again).
                long partLine = required(longParam(req, "partLine"));
                boolean runs = "Y".equals(req.getParameter("value"));
                String name = service.setLineRunning(user(req), required(longParam(req, "roster")), partLine, runs);
                Flash.set(req, Msg.of(runs ? "roster.lineOnSet" : "roster.lineOffSet", name));
                anchor = "#line-part-" + partLine;
            } else if ("runs".equals(action)) {
                RosterService.StartResult r = service.runsAfterAll(user(req), required(longParam(req, "roster")));
                Flash.set(req, r.getKept() > 0 ? Msg.of("roster.runsKept", r.getKept())
                        : !r.isCopiedFromEarlier() ? Msg.of("roster.runsEmpty")
                        : Msg.of("roster.runsCopied", r.getCopied()));
            } else if ("plan".equals(action)) {
                anchor = planAll(req, service);
            } else if ("unplan".equals(action)) {
                service.unplan(user(req), required(longParam(req, "roster")), required(longParam(req, "tab")),
                        required(longParam(req, "employee")));
                Flash.set(req, Msg.of("crew.unplanned"));
            } else if ("switchCrew".equals(action)) {
                // "Switch crew to <line>" (owner, 2026-12-03): everyone to their place on that tab.
                long to = required(longParam(req, "tab"));
                RosterService.SwitchResult r = service.switchCrew(user(req), required(longParam(req, "roster")), to,
                        req.getParameter("at"));
                Flash.set(req, r.getStayed().isEmpty() ? Msg.of("crew.switched", r.getMoved())
                        : Msg.of("crew.switchedSomeStay", r.getMoved(), String.join(", ", r.getStayed())));
            } else if ("mergeOwn".equals(action)) {
                // Shared crews (owner, 2026-12-03): people left on a line's own roster join this one.
                int moved = service.mergeOwnRosters(user(req), lineId, date, shift);
                Flash.set(req, moved > 0 ? Msg.of("roster.mergedOwn", moved) : Msg.of("roster.nothingToMerge"));
            } else if ("closeCertify".equals(action)) {
                // "Close, assess later" in the pop-up: the rows keep their Assess button.
                req.getSession().removeAttribute(CERTIFY_KEY);
            } else if ("workHere".equals(action)) {
                // "Working here" (owner, 2026-12-10): a present person works on this line from now.
                anchor = "#entry-" + longParam(req, "assignment");
                service.workHere(user(req), required(longParam(req, "assignment")));
                Flash.set(req, Msg.of("roster.workingHere"));
            } else if ("confirm".equals(action)) {
                // "Confirm roster · Start line" (owner, 2026-12-10): back to the roster list, as
                // after confirming before (owner, 2026-12-04). A refusal stays on the roster.
                // accept=1: the person saw the empty / absent spots and said OK (owner, 2026-12-10).
                String name = service.confirm(user(req), required(longParam(req, "roster")),
                        "1".equals(req.getParameter("accept")));
                req.getSession().removeAttribute(CERTIFY_KEY);
                Flash.set(req, Msg.of("roster.confirmedList", name));
                redirect(req, resp, "/roster?date=" + date + "&shift=" + java.net.URLEncoder.encode(
                        shift == null ? "" : shift, "UTF-8"));
                return;
            } else {
                throw new UserException("error.invalidInput");
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        Long tab = longParam(req, "tab");
        redirect(req, resp, url(lineId, date, shift) + (tab == null ? "" : "&tab=" + tab) + anchor);
    }

    /**
     * Shared crews (owner, 2026-12-03): places everyone typed or picked in a line tab's boxes
     * (plan_<sectionId> = typed, planpick_<sectionId> = picked) on their section of that line.
     * Each on their own; boxes that fail come back filled in (same as Add all).
     */
    private String planAll(HttpServletRequest req, RosterService service) throws SQLException {
        long rosterId = required(longParam(req, "roster"));
        int placed = 0;
        Msg problem = null;
        String anchor = "";
        Map<Long, Retry> retry = new HashMap<Long, Retry>();
        for (String name : Collections.list(req.getParameterNames())) {
            if (!name.startsWith("plan_")) {
                continue;
            }
            Long section;
            try {
                section = Long.valueOf(name.substring("plan_".length()));
            } catch (NumberFormatException e) {
                continue;
            }
            String typed = req.getParameter(name);
            Long pick = longParam(req, "planpick_" + section);
            if (pick == null && (typed == null || typed.trim().isEmpty())) {
                continue;
            }
            try {
                service.plan(user(req), rosterId, section, typed, pick);
                placed++;
                if (problem == null) {
                    anchor = "#section-" + section;
                }
            } catch (UserException e) {
                retry.put(section, new Retry(typed == null ? "" : typed.trim(), pick));
                if (problem == null) {
                    problem = e.getMsg();
                    anchor = "#section-" + section;
                }
            }
        }
        if (!retry.isEmpty()) {
            req.getSession().setAttribute(RETRY_KEY, new Object[] {rosterId, retry});
        }
        if (problem != null) {
            Flash.setError(req, placed > 0 ? Msg.of("roster.addedSome", placed, problem) : problem);
        } else if (placed == 0) {
            Flash.setError(req, Msg.of("roster.typeId"));
        } else {
            Flash.set(req, Msg.of("crew.planned", placed));
        }
        return anchor;
    }

    /**
     * Adds everyone typed or picked in the section boxes (ONE form for all sections,
     * owner 2026-11-30: adding one box at a time reloaded the page and emptied the
     * others; employee_<sectionId> = typed text, pick_<sectionId> = person picked from
     * the list). Each person is added on their own; a problem with one does not stop
     * the others. Boxes that could not be added are shown again, filled in (retry).
     * Returns the anchor to scroll back to.
     */
    private String addAll(HttpServletRequest req, RosterService service) throws SQLException {
        long rosterId = required(longParam(req, "roster"));
        int added = 0;
        Msg problem = null;
        String anchor = "";
        Map<Long, Retry> retry = new HashMap<Long, Retry>();
        List<long[]> addedPeople = new ArrayList<long[]>();
        for (String name : Collections.list(req.getParameterNames())) {
            if (!name.startsWith("employee_")) {
                continue;
            }
            Long section;
            try {
                section = Long.valueOf(name.substring("employee_".length()));
            } catch (NumberFormatException e) {
                continue;
            }
            String typed = req.getParameter(name);
            Long pick = longParam(req, "pick_" + section);
            if (pick == null && (typed == null || typed.trim().isEmpty())) {
                continue; // empty box
            }
            try {
                long employeeId = service.add(user(req), rosterId, typed, pick, section);
                addedPeople.add(new long[] {employeeId, section});
                added++;
                if (problem == null) {
                    anchor = "#section-" + section;
                }
            } catch (UserException e) {
                retry.put(section, new Retry(typed == null ? "" : typed.trim(), pick));
                if (problem == null) {
                    problem = e.getMsg();
                    anchor = "#section-" + section;
                }
            }
        }
        if (!retry.isEmpty()) {
            req.getSession().setAttribute(RETRY_KEY, new Object[] {rosterId, retry});
        }
        // Pop-up on the next page (owner, 2026-11-30): the people just added who have no
        // certification on their section -> assess now, or later in the day.
        if (!service.toCertify(rosterId, addedPeople).isEmpty()) {
            req.getSession().setAttribute(CERTIFY_KEY, new Object[] {rosterId, new ArrayList<long[]>(addedPeople)});
        }
        if (problem != null) {
            Flash.setError(req, added > 0 ? Msg.of("roster.addedSome", added, problem) : problem);
        } else if (added == 0) {
            Flash.setError(req, Msg.of("roster.typeId"));
        } else {
            Flash.set(req, added == 1 ? Msg.of("roster.added") : Msg.of("roster.addedMany", added));
        }
        return anchor;
    }

    private static final String RETRY_KEY = "rosterAddRetry";
    private static final String CERTIFY_KEY = "rosterAddToCertify";

    /**
     * The people to assess in the pop-up for this roster (owner, 2026-11-30): the ones
     * added with the last "Add all" who had no certification on their section. The list
     * stays (the pop-up comes back after each assessment, on the next person) until it is
     * closed or everyone in it has an assessment waiting. Each time it is worked out again,
     * so someone just assessed shows as done.
     */
    @SuppressWarnings("unchecked")
    private static List<RosterService.ToCertify> toCertify(HttpServletRequest req, RosterService service,
                                                           Long rosterId) throws SQLException {
        List<RosterService.ToCertify> none = new ArrayList<RosterService.ToCertify>();
        HttpSession session = req.getSession(false);
        Object stored = session == null ? null : session.getAttribute(CERTIFY_KEY);
        if (stored == null) {
            return none;
        }
        Object[] pair = (Object[]) stored;
        if (!pair[0].equals(rosterId)) {
            session.removeAttribute(CERTIFY_KEY); // another roster: the pop-up belonged to that one
            return none;
        }
        List<RosterService.ToCertify> list = service.toCertify(rosterId, (List<long[]>) pair[1]);
        boolean anyLeft = false;
        for (RosterService.ToCertify p : list) {
            anyLeft |= !p.isPending();
        }
        if (!anyLeft) {
            session.removeAttribute(CERTIFY_KEY); // everyone assessed (or certified meanwhile)
            return none;
        }
        return list;
    }

    /** A section box to fill in again: what was typed, and the person picked from the list (or null). */
    public static final class Retry implements Serializable {
        private static final long serialVersionUID = 1L;
        private final String text;
        private final Long pick;

        Retry(String text, Long pick) {
            this.text = text;
            this.pick = pick;
        }

        public String getText() { return text; }
        public Long getPick() { return pick; }
    }

    /** The boxes to fill in again for this roster (shown once), or an empty map. */
    @SuppressWarnings("unchecked")
    private static Map<Long, Retry> takeRetry(HttpServletRequest req, Long rosterId) {
        HttpSession session = req.getSession(false);
        Object stored = session == null ? null : session.getAttribute(RETRY_KEY);
        if (stored == null) {
            return new HashMap<Long, Retry>();
        }
        session.removeAttribute(RETRY_KEY);
        Object[] pair = (Object[]) stored;
        return pair[0].equals(rosterId) ? (Map<Long, Retry>) pair[1] : new HashMap<Long, Retry>();
    }

    static String url(long lineId, LocalDate date, String shift) {
        return "/roster/line?" + Page.query("line", String.valueOf(lineId), "date", date.toString(), "shift", shift);
    }

    private static long required(Long value) {
        if (value == null) {
            throw new UserException("error.invalidInput");
        }
        return value;
    }
}
