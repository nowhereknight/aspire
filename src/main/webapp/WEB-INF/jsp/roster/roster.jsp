<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One roster: a main line (its sublines' sections included) on one date and shift.
     People are placed on SECTIONS (each section's stations are listed after its name).
     Each person has a time slot (whole shift unless rotated). One card per section:
       - the line's own crew, by start time;
       - lunch cover: people from other lines working here during a break window;
       - RED: times a critical section is short of qualified people; person marked absent
       - YELLOW: person needs supervision (L) or is not certified (I, none, expired)
     Buttons only for the TL/SV of the line on that shift and ADMIN (the server checks again).

     Layout (owner's design, 2026-12-03; the whole screen, no page scrolling on a big enough
     screen): title row (date, shift, status, due, "Roster actions"), one alert strip,
     "Staffing" / "Break coverage" tabs, one button per line of the family (main line and
     sublines; js/roster-view.js shows that line's sections), the sections on the left and
     that line's layout picture on the right (zoom: js/map-panel.js), and a bar at the
     bottom with "Add all" and "Confirm roster". --%>
<c:set var="pageTitle" value="${v.line.name}"/>
<c:set var="bodyClass" value="fit-screen wide roster-page"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>
<script src="<c:url value='/js/person-picker.js'/>" defer></script>
<script src="<c:url value='/js/open-dialog.js'/>" defer></script>
<c:set var="rosterBase"><c:url value='/roster/line'><c:param name='line' value='${v.line.lineId}'/><c:param name='shift' value='${v.shift}'/></c:url></c:set>


<%-- What "Roster actions" holds (only what this person may do). --%>
<%-- Clear: while the shift runs (or before), or a roster never complete (2026-12-05). --%>
<%-- Clear roster is the ONLY way a roster is emptied (owner, 2026-12-10), also one marked "won’t start now". --%>
<c:set var="canClear" value="${(v.canEdit or (not empty v.day and v.day.notRunning and v.canSetRunning)) and not empty v.day and (not v.day.confirmed or not v.shiftEnded) and v.headcount > 0}"/>
<c:set var="canNotRun" value="${v.canSetRunning and (empty v.day or not v.day.notRunning)}"/>
<c:set var="hasQuest" value="${not empty v.day and v.questionnaires > 0}"/>
<%-- Overtime (Phase 8): planned from the ending shift's roster; anyone may look. --%>
<c:set var="hasOt" value="${not empty v.day and not v.day.notRunning}"/>
<%-- Line stopped from a time (owner, 2026-12-04): on a started roster that runs. --%>
<c:set var="canStop" value="${v.canEdit and not empty v.day and not v.day.notRunning}"/>

<%-- Title row (owner, 2026-12-03: the header took half the screen, and on an iPad "Roster
     actions" dropped to a second row): back link, line name, date, shift, status, due and
     the menu stay on ONE row on screens 1000 px wide and up. The line name is cut short
     with "..." if needed (full name on hover); below 1300 px the back link and the menu
     show their icon only, and "confirmed by" moves into the status badge's tooltip. --%>
<%-- Header panel (owner's picture, 2026-12-04): back link on its own row; then line name,
     status, an orange "Overdue · Due at 7:00 AM", and on the right the date (button: "See
     another day") and "Roster actions". The Day/Night buttons and the date box moved into the
     "See another day" pop-up (owner, 2026-12-04; past days and today only). --%>
<c:set var="shiftName" value=""/>
<c:forEach items="${shifts}" var="s"><c:if test="${s.code == v.shift}"><c:set var="shiftName" value="${ui:local(t, s.name)}"/></c:if></c:forEach>
<div class="roster-head">
<a class="roster-back" href="<c:url value='/roster'><c:param name='date' value='${v.dateText}'/><c:param name='shift' value='${v.shift}'/></c:url>"><ic:icon name="arrow-left"/><c:out value="${t['nav.roster']}"/></a>
<div class="roster-title">
    <h1 title="<c:out value="${v.line.name}"/>"><c:out value="${v.line.name}"/></h1>
    <c:if test="${not empty v.day}">
        <c:choose>
            <c:when test="${v.day.notRunning}"><span class="badge paused big"><ic:icon name="circle-pause"/><c:out value="${t['rosterStatus.NOT_RUN']}"/></span></c:when>
            <%-- Confirmed = the TL / SV pressed "Confirm roster · Start line" (owner, 2026-12-10). --%>
            <c:when test="${v.done}">
                <span class="badge confirmed big" title="<c:out value="${t['roster.doneHint']}"/>"><ic:icon name="circle-check"/><c:out value="${t['rosterStatus.CONFIRMED']}"/></span></c:when>
            <c:otherwise><span class="badge draft big" title="<c:out value="${t['roster.todoHint']}"/>"><ic:icon name="file-pen"/><c:out value="${t['rosterStatus.DRAFT']}"/></span></c:otherwise>
        </c:choose>
    </c:if>
    <c:if test="${v.stopped}"><span class="badge grey big"><ic:icon name="octagon-pause"/><c:out value="${t['roster.stoppedBadge']}"/></span></c:if>
    <%-- Due at the start of the shift (owner, 2026-11-30): orange once the deadline passed and
         the roster is not complete (owner, 2026-12-04: less red; 2026-12-05: no confirming). --%>
    <c:choose>
        <c:when test="${v.late}"><span class="badge overdue big" title="<c:out value="${t['roster.todoHint']}"/>"><ic:icon name="clock"/><c:out value="${ui:fmt1(t, 'roster.overdueAt', ui:ampm(t, v.dueText))}"/></span></c:when>
        <c:when test="${v.canEdit and not v.done and not v.day.notRunning}"><span class="badge grey big" title="<c:out value="${t['roster.todoHint']}"/>"><ic:icon name="clock"/><c:out value="${ui:fmt1(t, 'roster.dueShort', ui:ampm(t, v.dueText))}"/></span></c:when>
    </c:choose>

    <%-- The date and shift shown; tapping it opens "See another day". --%>
    <button type="button" class="roster-date-button" data-open-dialog="roster-other-day"
            title="<c:out value="${t['roster.otherDay']}"/>">
        <span><c:out value="${ui:longDate(t, v.dateText)}"/><c:if test="${not empty shiftName}"> &middot; <c:out value="${shiftName}"/></c:if></span>
        <ic:icon name="calendar-days"/>
    </button>
        <details class="nav-group menu-right roster-menu">
            <summary title="<c:out value="${t['roster.actions']}"/>"><ic:icon name="ellipsis"/><span class="shrink-text"><c:out value="${t['roster.actions']}"/></span></summary>
            <div class="nav-menu">
                <button type="button" class="menu-item" data-open-dialog="roster-other-day"><span class="nav-icon"><ic:icon name="calendar-days"/></span><c:out value="${t['roster.otherDay']}"/></button>
                <c:if test="${hasQuest}">
                    <a class="menu-item" href="<c:url value='/roster/questionnaires'><c:param name='roster' value='${v.day.rosterId}'/></c:url>"><span class="nav-icon"><ic:icon name="clipboard-check"/></span><c:out value="${t['eval.title']}"/></a>
                </c:if>
                <c:if test="${hasOt}">
                    <a class="menu-item" href="<c:url value='/roster/overtime'><c:param name='roster' value='${v.day.rosterId}'/></c:url>"><span class="nav-icon"><ic:icon name="clock"/></span><c:out value="${t['overtime.planLink']}"/></a>
                </c:if>
                <%-- Clear roster (owner, 2026-12-01): everyone off a roster not confirmed yet, to
                     start over. Asks "are you sure?" first (js/confirm-submit.js). --%>
                <c:if test="${canClear}">
                    <form method="post" action="<c:url value='/roster/line'/>" data-confirm="<c:out value="${t['roster.clearAsk']}"/>">
                        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                        <input type="hidden" name="action" value="clear">
                        <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                        <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                        <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                        <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
                        <button type="submit" class="menu-item"><span class="nav-icon"><ic:icon name="eraser"/></span><c:out value="${t['roster.clear']}"/></button>
                    </form>
                </c:if>
                <%-- Line stopped from a time / restarted (owner, 2026-12-04): asks the time first. --%>
                <c:if test="${canStop}">
                    <button type="button" class="menu-item" data-open-dialog="roster-stop"><span class="nav-icon"><ic:icon name="${v.stopped ? 'circle-play' : 'octagon-pause'}"/></span><c:out value="${v.stopped ? t['roster.restartButton'] : not empty v.plannedStop ? ui:fmt1(t, 'roster.stopPlannedMenu', ui:ampm(t, v.plannedStop)) : t['roster.stopButton']}"/></button>
                </c:if>
                <%-- The line does not run this shift (Phase 7). Its people stay on it (owner, 2026-12-10). --%>
                <c:if test="${canNotRun}">
                    <form method="post" action="<c:url value='/roster/line'/>"
                          <c:if test="${not empty v.day and v.headcount > 0}">data-confirm="<c:out value="${t['roster.notRunningAsk']}"/>"</c:if>>
                        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                        <input type="hidden" name="action" value="notRunning">
                        <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                        <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                        <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                        <c:if test="${not empty v.day}"><input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>"></c:if>
                        <button type="submit" class="menu-item"><span class="nav-icon"><ic:icon name="circle-pause"/></span><c:out value="${t['roster.notRunningButton']}"/></button>
                    </form>
                </c:if>
            </div>
        </details>
</div>
<c:if test="${not empty v.day and not v.day.notRunning}">
    <%@ include file="/WEB-INF/jspf/roster-strip.jspf" %>
</c:if>
</div>
<%-- Quality defects (owner, 2026-12-11): people on this roster who still have to sign one (critical
     defects: also people added later). The TL / SV who signed has them sign on the tablet. --%>
<c:if test="${not empty qualityAsks}">
    <%-- Look (owner's design, 2026-12-21): a white card, header with the count, one row per defect (title #number,
         Critical tag, the people's names under it, a chevron); critical rows pale amber with an amber bar. The whole
         row opens the defect; "Have them sign" sits beside the chevron when the reader may ask. --%>
    <section class="roster-quality-asks" role="status">
        <h2 class="rqa-head"><ic:icon name="clipboard-pen"/><span><c:out value="${t['quality.rosterAsksTitle']}"/></span>
            <span class="rqa-count"><c:out value="${fn:length(qualityAsks)}"/></span></h2>
        <ul>
            <c:forEach items="${qualityAsks}" var="qa">
                <li class="${qa.critical ? 'critical' : ''}">
                    <a class="rqa-row" href="<c:url value='/quality/defect'><c:param name='id' value='${qa.defectId}'/></c:url>">
                        <span class="rqa-text">
                            <span class="rqa-title"><c:out value="${qa.general ? qa.title : t['quality.type.'.concat(qa.typeCode)]}"/> #<c:out value="${qa.defectId}"/>
                                <c:if test="${qa.critical}"><span class="badge critical"><c:out value="${t['quality.criticalBadge']}"/></span></c:if></span>
                            <span class="rqa-names"><c:forEach items="${qa.names}" var="n" varStatus="s"><c:if test="${not s.first}"> &middot; </c:if><c:out value="${n}"/></c:forEach></span>
                        </span>
                        <c:if test="${not qa.canAsk}"><ic:icon name="chevron-right"/></c:if>
                    </a>
                    <c:if test="${qa.canAsk}"><a class="rqa-sign" href="<c:url value='/quality/signoff'><c:param name='occurrence' value='${qa.occurrenceId}'/></c:url>"><c:out value="${t['quality.rosterHaveSign']}"/><ic:icon name="chevron-right"/></a></c:if>
                </li>
            </c:forEach>
        </ul>
    </section>
</c:if>

<%-- "See another day" (owner, 2026-12-04): date (today or before: no future days) and shift. --%>
<dialog class="popup" id="roster-other-day" aria-labelledby="roster-other-day-title">
    <h2 id="roster-other-day-title"><c:out value="${t['roster.otherDay']}"/></h2>
    <form method="get" action="<c:url value='/roster/line'/>" class="form">
        <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
        <label for="roster-other-date"><c:out value="${t['roster.date']}"/></label>
        <input id="roster-other-date" name="date" type="date" required
               value="<c:out value='${v.dateText > moment.dateText ? moment.dateText : v.dateText}'/>"
               max="<c:out value='${moment.dateText}'/>">
        <p class="hint"><c:out value="${t['roster.otherDayHint']}"/></p>
        <fieldset class="other-day-shifts">
            <legend><c:out value="${t['users.col.shift']}"/></legend>
            <c:forEach items="${shifts}" var="s">
                <label class="check"><input type="radio" name="shift" value="<c:out value='${s.code}'/>"<c:if test="${s.code == v.shift}"> checked</c:if>> <c:out value="${ui:local(t, s.name)}"/></label>
            </c:forEach>
        </fieldset>
        <div class="certify-actions">
            <button type="submit" class="button"><c:out value="${t['roster.otherDayGo']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>

<%-- Stop / restart the line (owner, 2026-12-04): from a time, default now.
     Owner, 2026-12-10: stop "Now" or at a "Future time" (running until then); a stop set for
     later can be cancelled. --%>
<c:if test="${canStop and not v.stopped and not empty v.plannedStop}">
<dialog class="popup" id="roster-stop" aria-labelledby="roster-stop-title">
    <h2 id="roster-stop-title"><c:out value="${t['roster.stopPlannedTitle']}"/></h2>
    <p><c:out value="${ui:fmt1(t, 'roster.stopsAt', ui:ampm(t, v.plannedStop))}"/></p>
    <form method="post" action="<c:url value='/roster/line'/>" class="certify-actions">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="action" value="restart">
        <input type="hidden" name="cancelPlanned" value="1">
        <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
        <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
        <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
        <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
        <button type="submit" class="button"><c:out value="${t['roster.stopCancelButton']}"/></button>
        <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.close']}"/></button>
    </form>
</dialog>
</c:if>
<c:if test="${canStop and not v.stopped and empty v.plannedStop}">
<dialog class="popup" id="roster-stop" aria-labelledby="roster-stop-title">
    <h2 id="roster-stop-title"><c:out value="${t['roster.stopButton']}"/></h2>
    <form method="post" action="<c:url value='/roster/line'/>" class="form stop-form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="action" value="stop">
        <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
        <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
        <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
        <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
        <fieldset class="stop-when">
            <legend><c:out value="${t['roster.stopWhen']}"/></legend>
            <label class="choice"><input type="radio" name="when" value="now" checked><c:out value="${t['roster.stopNow']}"/></label>
            <label class="choice"><input type="radio" name="when" value="later"><c:out value="${t['roster.stopLater']}"/></label>
        </fieldset>
        <div class="stop-later">
            <label for="roster-stop-at"><c:out value="${t['roster.stopAt']}"/></label>
            <input id="roster-stop-at" name="at" type="time" value="<c:out value='${v.stopNowText}'/>">
            <p class="hint"><c:out value="${t['roster.stopLaterHint']}"/></p>
        </div>
        <p class="hint"><c:out value="${t['roster.stopHint']}"/></p>
        <div class="certify-actions">
            <button type="submit" class="button"><c:out value="${t['roster.stopButton']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>
</c:if>
<c:if test="${canStop and v.stopped}">
<dialog class="popup" id="roster-stop" aria-labelledby="roster-stop-title">
    <h2 id="roster-stop-title"><c:out value="${v.stopped ? t['roster.restartButton'] : t['roster.stopButton']}"/></h2>
    <form method="post" action="<c:url value='/roster/line'/>" class="form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="action" value="${v.stopped ? 'restart' : 'stop'}">
        <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
        <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
        <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
        <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
        <label for="roster-stop-at"><c:out value="${v.stopped ? t['roster.restartAt'] : t['roster.stopAt']}"/></label>
        <input id="roster-stop-at" name="at" type="time" required value="<c:out value='${v.stopNowText}'/>">
        <p class="hint"><c:out value="${v.stopped ? t['roster.restartHint'] : t['roster.stopHint']}"/></p>
        <div class="certify-actions">
            <button type="submit" class="button"><c:out value="${v.stopped ? t['roster.restartButton'] : t['roster.stopButton']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>
</c:if>
<%-- When the line was stopped this shift (owner, 2026-12-04). --%>
<c:if test="${not empty v.stops}">
    <p class="hint roster-stops"><ic:icon name="octagon-pause"/>
        <c:forEach items="${v.stops}" var="st" varStatus="sx"><c:if test="${not sx.first}"> &middot; </c:if><c:choose>
            <c:when test="${empty st.to and st.planned}"><c:out value="${ui:fmt1(t, 'roster.stopsAt', ui:ampm(t, st.from))}"/></c:when>
            <c:when test="${empty st.to}"><c:out value="${ui:fmt1(t, 'roster.stoppedSince', ui:ampm(t, st.from))}"/></c:when>
            <c:otherwise><c:out value="${ui:fmt2(t, 'roster.stoppedFromTo', ui:ampm(t, st.from), ui:ampm(t, st.to))}"/></c:otherwise>
        </c:choose></c:forEach>
    </p>
</c:if>

<%-- Shared crew (Phase 7, owner 2026-12-03): one roster for several lines. The "One roster
     with ... the lines are filled together" line was REMOVED (owner, 2026-12-05). --%>
<c:if test="${not empty v.crewNames}">
    <%-- A line of this roster still has its OWN roster with people for this date + shift (made
         before it shared the crew): they are hidden there and "already on a roster" (owner,
         2026-12-03). One button brings them into this roster. --%>
    <c:forEach items="${v.ownRosters}" var="own">
        <div class="error" role="alert">
            <c:out value="${ui:fmt2(t, 'roster.ownRosterLeft', own.lineName, own.slots)}"/>
            <c:if test="${v.canEdit or (v.day.notRunning and v.canSetRunning)}">
                <form method="post" action="<c:url value='/roster/line'/>" class="inline">
                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                    <input type="hidden" name="action" value="mergeOwn">
                    <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                    <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                    <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                    <button type="submit" class="button small"><c:out value="${t['roster.mergeOwnButton']}"/></button>
                </form>
            </c:if>
        </div>
    </c:forEach>
</c:if>

<c:choose>
    <%-- ---------- not started ---------- --%>
    <c:when test="${empty v.day}">
        <%-- Owner's design, 2026-12-04: grey box, page-with-plus icon, title and one line. --%>
        <%-- A shift that is over with no roster (owner, 2026-12-04): "Roster was not made this
             day. Need to confirm if line ran" instead of "Roster not started". --%>
        <div class="flash-box neutral" role="status">
            <span class="flash-icon"><ic:icon name="${v.shiftEnded ? 'file-clock' : 'file-plus'}"/></span>
            <div class="flash-text">
                <strong class="flash-title"><c:out value="${v.shiftEnded ? t['roster.notMadeTitle'] : t['roster.notStartedTitle']}"/></strong>
                <span><c:out value="${v.shiftEnded ? t['roster.notMadeText'] : t['roster.notStartedText']}"/></span>
            </div>
        </div>
        <%@ include file="/WEB-INF/jspf/clock-ins.jspf" %>
        <c:if test="${v.canEdit}">
            <form method="post" action="<c:url value='/roster/line'/>" class="form">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="action" value="start">
                <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                <p class="hint"><c:out value="${empty v.prefillFrom ? t['roster.startsEmpty'] : ui:fmt1(t, 'roster.prefillFrom', v.prefillFrom.workDateText)}"/></p>
                <button type="submit" class="button"><c:out value="${t['roster.start']}"/></button>
            </form>
        </c:if>
    </c:when>

    <%-- ---------- not running that day (Phase 7, owner 2026-12-03) ---------- --%>
    <c:when test="${v.day.notRunning}">
        <%-- Owner's design, 2026-12-04: one card, clipboard-with-pause picture, what to do when
             the line starts, and the button to set the roster then. --%>
        <div class="paused-card" role="status">
            <span class="paused-icon"><ic:icon name="clipboard-pause"/></span>
            <div class="paused-text">
                <strong><c:out value="${t['roster.pausedTitle']}"/></strong>
                <span><c:out value="${t['roster.pausedText']}"/></span>
                <%-- Its people stay on it (owner, 2026-12-10: only Clear roster empties a roster). --%>
                <span><c:out value="${v.headcount > 0 ? ui:fmt1(t, 'roster.pausedKept', v.headcount) : t['roster.pausedCrew']}"/></span>
            </div>
            <c:if test="${v.canSetRunning}">
                <form method="post" action="<c:url value='/roster/line'/>" class="paused-form">
                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                    <input type="hidden" name="action" value="runs">
                    <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                    <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                    <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                    <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
                    <button type="submit" class="button big"><ic:icon name="arrow-right"/><c:out value="${t['roster.runsButton']}"/></button>
                </form>
            </c:if>
        </div>
    </c:when>

    <%-- ---------- the roster ---------- --%>
    <c:otherwise>
        <%-- The alert strip is in the header panel now (jspf/roster-strip.jspf). --%>

        <%-- Overtime (Phase 8, owner 2026-12-03): people of the shift before staying until
             lunch. Reminder 1 hour before they leave, alarm from then until someone else is
             placed on their section. While one is on, the page reloads itself every minute
             (never while someone is typing: js/auto-refresh.js). --%>
        <c:if test="${ot.any or not empty ot.endingRosterId}">
            <div class="ot-strip${ot.alarmCount > 0 ? ' red' : ot.refresh ? ' yellow' : ''}" role="${ot.refresh or ot.alarmCount > 0 ? 'alert' : 'status'}">
                <ic:icon name="clock"/>
                <c:forEach items="${ot.all}" var="f">
                    <c:set var="fSec" value="${v.sectionMap[f.sectionId]}"/>
                    <c:set var="fHref" value="#section-${f.sectionId}"/>
                    <c:if test="${v.shared and not empty fSec and fSec.unitLineId != v.tabLineId}">
                        <c:set var="fHref"><c:out value='${rosterBase}'/>&amp;date=<c:out value='${v.dateText}'/>&amp;tab=<c:out value='${fSec.unitLineId}'/>#section-<c:out value='${f.sectionId}'/></c:set>
                    </c:if>
                    <span class="strip-item${f.alarm or f.needed ? ' red' : f.reminder ? ' yellow' : ''}"><a href="${fHref}"><c:out value="${empty fSec ? '' : fSec.label}"/></a>:
                        <c:choose>
                            <c:when test="${f.alarm}"><c:out value="${ui:fmt2(t, 'overtime.flagAlarm', f.names, ui:ampm(t, f.atText))}"/></c:when>
                            <c:when test="${f.reminder}"><c:out value="${ui:fmt2(t, 'overtime.flagReminder', f.names, ui:ampm(t, f.atText))}"/></c:when>
                            <c:when test="${f.waiting}"><c:out value="${t['overtime.flagWaiting']}"/></c:when>
                            <c:otherwise><c:out value="${t['overtime.flagNeeded']}"/></c:otherwise>
                        </c:choose></span>
                </c:forEach>
                <c:if test="${not empty ot.endingRosterId}">
                    <a class="strip-right" href="<c:url value='/roster/overtime'><c:param name='roster' value='${ot.endingRosterId}'/></c:url>"><c:out value="${ui:fmt1(t, 'overtime.fromShift', ui:local(t, ot.endingShiftName))}"/></a>
                </c:if>
            </div>
            <c:if test="${ot.refresh}"><span hidden data-auto-refresh="60"></span></c:if>
        </c:if>

        <%-- Pop-up after "Add all" (owner, 2026-11-30): the people just added who have no
             certification on their section, ONE PER PAGE, each with the assessment form right
             here (four ratings, level, note). "Save assessment" records it (waits for the
             supervisor) and the pop-up comes back on the next person; "Skip" moves on; the
             pager jumps to anyone; "Close, assess later" ends it (their rows keep an
             "Assess" button). Certifications belong to the person, not the roster: moving or
             removing them later changes nothing. js/cert-popup.js shows one page at a time
             and builds the pager; without it every person is listed one under the other. --%>
        <c:if test="${not empty toCertify and v.canEdit and (user.tl or user.sv)}">
            <%-- One worker: "Skip for now" (closes, assess later); several: "Skip, next worker". --%>
            <c:set var="onlyOne" value="${fn:length(toCertify) == 1}"/>
            <c:set var="skipText" value="${onlyOne ? t['roster.certifySkipOne'] : t['roster.certifySkip']}"/>
            <dialog class="popup" id="certify-popup" open aria-labelledby="certify-title"
                    data-of-text="<c:out value="${t['roster.certifyOf']}"/>"
                    data-prev-text="<c:out value="${t['pager.previous']}"/>" data-next-text="<c:out value="${t['pager.next']}"/>">
                <%-- Owner's pictures (2026-12-07): "Section Certification Form" with a clipboard in a
                     light square, a blue person card, the info lines, then the form. --%>
                <h2 id="certify-title" class="cf-title"><span class="cf-title-icon"><ic:icon name="clipboard-check"/></span><c:out value="${t['certForm.title']}"/></h2>

                <c:forEach items="${toCertify}" var="p" varStatus="ps">
                    <section class="certify-panel cert-form" id="certify-${p.employeeId}-${p.sectionId}" data-done="${p.pending}">
                        <c:set var="cfName" value="${p.name}"/>
                        <c:set var="cfSection" value="${p.sectionName}"/>
                        <c:set var="cfStations" value="${p.stationNames}"/>
                        <c:set var="cfMeta" value=""/>
                        <c:set var="cfPill" value="${p.pending ? t['roster.certifyPending'] : t['certForm.noCert']}"/>
                        <c:set var="cfInfo1" value="${t['certForm.info1']}"/>
                        <c:set var="cfInfo2" value="${t['certForm.info2']}"/>
                        <%@ include file="/WEB-INF/jspf/cert-form-head.jspf" %>
                        <c:choose>
                            <c:when test="${p.pending}">
                                <c:if test="${not onlyOne}"><div class="certify-actions end"><button type="button" class="button slate" data-skip><ic:icon name="step-forward"/><c:out value="${skipText}"/></button></div></c:if>
                            </c:when>
                            <c:otherwise>
                                <form method="post" action="<c:url value='/certs/assess'/>" class="form">
                                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                    <input type="hidden" name="employee" value="<c:out value='${p.employeeId}'/>">
                                    <input type="hidden" name="section" value="<c:out value='${p.sectionId}'/>">
                                    <input type="hidden" name="back" value="<c:out value='${rosterPath}'/>">
                                    <input type="hidden" name="from" value="popup">
                                    <%-- Saving marks the person present on this roster (owner, 2026-12-04). --%>
                                    <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
                                    <%@ include file="/WEB-INF/jspf/rating-fields.jspf" %>
                                    <fieldset>
                                        <legend><c:out value="${t['certs.level']}"/></legend>
                                        <c:forEach items="${levels}" var="l">
                                            <label class="check"><input type="radio" name="level" value="<c:out value='${l.code}'/>" required>
                                                <strong><c:out value="${l.code}"/></strong>&nbsp;&middot;&nbsp;<c:out value="${ui:local(t, l.name)}"/></label>
                                        </c:forEach>
                                    </fieldset>
                                    <label for="certify-note-${ps.index}"><c:out value="${t['certs.note']}"/></label>
                                    <textarea id="certify-note-${ps.index}" name="note" maxlength="1000"></textarea>
                                    <%-- The TL signs (owner, 2026-12-01). One signature for the whole
                                         bundle: after the first worker, "use the signature I drew
                                         earlier" is ticked for the others. --%>
                                    <%-- An SV signs too (owner, 2026-12-03): no TL signature needed then. --%>
                                    <c:set var="sigLabel" value="${user.sv ? t['sign.svAssess'] : t['sign.tl']}"/>
                                    <%@ include file="/WEB-INF/jspf/signature-pad.jspf" %>
                                    <%-- An SV certifying from the roster approves at once (owner, 2026-12-04). --%>
                                    <p class="cf-foot-info"><ic:icon name="info"/><span><c:out value="${user.sv ? t['cert.svApprovesNow'] : t['certs.pendingHint']}"/></span></p>
                                    <%-- Owner's picture (2026-12-07): icons; with ONE person "Skip for
                                         now" = "Close, assess later", so only Close is shown. --%>
                                    <div class="certify-actions end">
                                        <button type="submit" class="button"><ic:icon name="clipboard-check"/><c:out value="${t['roster.certifySave']}"/></button>
                                        <c:if test="${not onlyOne}"><button type="button" class="button slate" data-skip><ic:icon name="step-forward"/><c:out value="${skipText}"/></button></c:if>
                                    </div>
                                </form>
                            </c:otherwise>
                        </c:choose>
                    </section>
                </c:forEach>

                <%-- Pager (built by the script): ‹ 1 2 3 … 10 ›, and "Person 2 of 5". --%>
                <nav class="pager-pills" aria-label="<c:out value="${t['roster.certifyTitle']}"/>" hidden></nav>

                <form method="post" action="<c:url value='/roster/line'/>" class="certify-close">
                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                    <input type="hidden" name="action" value="closeCertify">
                    <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                    <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                    <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                    <button type="submit" class="button slate"><ic:icon name="door-exit"/><c:out value="${t['roster.certifyLater']}"/></button>
                </form>
            </dialog>
            <script src="<c:url value='/js/cert-popup.js'/>" defer></script>
            <script src="<c:url value='/js/signature-pad.js'/>" defer></script>
        </c:if>

        <%-- ---------- shared crew: one tab per line (owner, 2026-12-03) ----------
             The tab of the line the crew is on now shows the real placements (the record).
             Every other tab: each person of the SAME crew gets a place (section) on that line,
             once per tab; "Switch crew to <line>" then moves everyone there in one tap. --%>
        <c:set var="planTab" value="${v.shared and not v.tabRunning}"/>
        <c:if test="${v.shared}">
            <nav class="crew-tabs" aria-label="<c:out value="${t['crew.tabsLabel']}"/>">
                <c:forEach items="${v.bundleLines}" var="bl">
                    <a class="crew-tab ${bl.lineId == v.tabLineId ? 'current' : ''}"
                       ${bl.lineId == v.tabLineId ? 'aria-current="page"' : ''}
                       href="<c:out value='${rosterBase}'/>&amp;date=<c:out value='${v.dateText}'/>&amp;tab=<c:out value='${bl.lineId}'/>">
                        <c:out value="${bl.name}"/>
                        <c:choose>
                            <c:when test="${bl.lineId == v.runningLineId}"><span class="badge green"><c:out value="${t['crew.tabHere']}"/></span></c:when>
                            <c:otherwise><span class="badge grey"><c:out value="${ui:fmt1(t, 'crew.tabPlaced', v.plannedOn(bl.lineId))}"/></span></c:otherwise>
                        </c:choose>
                    </a>
                </c:forEach>
            </nav>
            <c:choose>
                <c:when test="${not planTab}">
                    <p class="hint"><c:out value="${t['crew.tabRunningHint']}"/>
                        <c:if test="${v.canEdit and not v.day.confirmed}"> <c:out value="${t['crew.confirmFirstHint']}"/></c:if></p>
                </c:when>
                <c:otherwise>
                    <p class="hint"><c:out value="${ui:fmt1(t, 'crew.tabPlanHint', v.tabName)}"/></p>
                    <c:if test="${v.canEdit}">
                        <form method="post" action="<c:url value='/roster/line'/>" class="form inline-form crew-switch">
                            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                            <input type="hidden" name="action" value="switchCrew">
                            <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                            <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                            <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                            <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
                            <input type="hidden" name="tab" value="<c:out value='${v.tabLineId}'/>">
                            <c:choose>
                                <%-- Confirmed: switch at a time (default now). Not yet: only where the crew STARTS. --%>
                                <c:when test="${v.day.confirmed}">
                                    <label for="switch-at"><c:out value="${t['crew.at']}"/></label>
                                    <input id="switch-at" name="at" type="time" required value="<c:out value='${v.nowText}'/>">
                                    <button type="submit" class="button"><ic:icon name="arrow-right"/><c:out value="${ui:fmt1(t, 'crew.button', v.tabName)}"/></button>
                                </c:when>
                                <c:otherwise>
                                    <button type="submit" class="button"><ic:icon name="arrow-right"/><c:out value="${ui:fmt1(t, 'crew.startButton', v.tabName)}"/></button>
                                </c:otherwise>
                            </c:choose>
                            <a class="button secondary small" href="<c:url value='/roster/crew'><c:param name='roster' value='${v.day.rosterId}'/><c:param name='to' value='${v.tabLineId}'/></c:url>"><c:out value="${t['crew.adjustFirst']}"/></a>
                            <span class="hint inline"><c:out value="${v.day.confirmed ? t['crew.switchHint'] : t['crew.startHint']}"/></span>
                        </form>
                    </c:if>
                </c:otherwise>
            </c:choose>
        </c:if>

        <%-- ONE add form for every section (owner, 2026-11-30): the boxes below belong to it
             through form="roster-add-form", so "Add all" (or Enter) adds everyone typed in
             every box at once and nothing typed is lost. Boxes that could not be added come
             back filled in (retry). --%>
        <c:if test="${v.canEdit and not planTab}">
            <form method="post" action="<c:url value='/roster/line'/>" id="roster-add-form" data-keep-draft="roster-${v.day.rosterId}">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="action" value="add">
                <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
                <c:if test="${v.shared}"><input type="hidden" name="tab" value="<c:out value='${v.tabLineId}'/>"></c:if>
            </form>
        </c:if>
        <%-- A line's tab (not the one the crew is on): ONE form for every place box on it. --%>
        <c:if test="${v.canEdit and planTab}">
            <form method="post" action="<c:url value='/roster/line'/>" id="roster-plan-form" data-keep-draft="plan-${v.day.rosterId}-${v.tabLineId}">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="action" value="plan">
                <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
                <input type="hidden" name="tab" value="<c:out value='${v.tabLineId}'/>">
            </form>
        </c:if>

        <%-- The lines of this roster (main line, then sublines; shared crews: the tab's
             line), counted once, and whether any has a layout picture. --%>
        <c:set var="partCount" value="${0}"/>
        <c:set var="hasMap" value="${false}"/>
        <c:set var="prevLine" value="${-1}"/>
        <c:forEach items="${v.sections}" var="b">
            <c:if test="${(not v.shared or b.unitLineId == v.tabLineId) and b.section.lineId != prevLine}">
                <c:set var="prevLine" value="${b.section.lineId}"/>
                <c:set var="partCount" value="${partCount + 1}"/>
                <c:if test="${not empty layoutOf[b.section.lineId]}"><c:set var="hasMap" value="${true}"/></c:if>
            </c:if>
        </c:forEach>

        <%-- ONE row (owner, 2026-12-03: more room for the sections): "Staffing" / "Break
             coverage" tabs (js/roster-view.js; without the script both are shown one under
             the other), then one button per line of the family (shows that line's sections
             and picture; lines that do not fit go under "More"; a red dot = that line has a
             section in red). The line buttons belong to Staffing only. --%>
        <c:if test="${not empty v.breaks or partCount > 1}">
          <div class="roster-nav">
            <c:if test="${not empty v.breaks}">
                <div class="view-tabs" role="tablist" data-view-tabs hidden>
                    <button type="button" role="tab" class="view-tab" data-view="staffing" aria-selected="true"><c:out value="${t['roster.tabStaffing']}"/></button>
                    <button type="button" role="tab" class="view-tab" data-view="breaks" aria-selected="false"><c:out value="${t['roster.tabBreaks']}"/></button>
                </div>
            </c:if>
            <c:if test="${partCount > 1}">
              <div class="roster-nav-parts" data-staffing-only>
                <%-- Buttons that do not fit scroll sideways: arrows at both ends, swipe, and a
                     dot per page under the row (owner, 2026-12-03; js/roster-view.js). --%>
                <div class="line-parts" data-line-parts role="group" aria-label="<c:out value="${t['roster.partsLabel']}"/>" hidden>
                    <button type="button" class="parts-arrow prev" data-parts-prev aria-label="<c:out value="${t['roster.partsPrev']}"/>" title="<c:out value="${t['roster.partsPrev']}"/>"></button>
                    <div class="line-parts-chips">
                        <c:set var="prevLine" value="${-1}"/>
                        <c:forEach items="${v.sections}" var="b">
                            <c:if test="${(not v.shared or b.unitLineId == v.tabLineId) and b.section.lineId != prevLine}">
                                <c:set var="prevLine" value="${b.section.lineId}"/>
                                <button type="button" class="line-part" data-part="${b.section.lineId}" aria-pressed="false"><c:out value="${b.lineName}"/></button>
                            </c:if>
                        </c:forEach>
                    </div>
                    <button type="button" class="parts-arrow next" data-parts-next aria-label="<c:out value="${t['roster.partsNext']}"/>" title="<c:out value="${t['roster.partsNext']}"/>"></button>
                </div>
                <div class="parts-dots" data-parts-dots hidden></div>
              </div>
            </c:if>
          </div>
        </c:if>

        <div class="roster-staffing" data-view-panel="staffing">
            <div class="roster-board${hasMap ? ' with-map' : ''}">
                <div class="roster-sections">
                    <%@ include file="/WEB-INF/jspf/roster-drivers.jspf" %>
                    <c:set var="prevLine" value="${-1}"/>
                    <c:forEach items="${v.sections}" var="b">
                      <%-- Shared crews: only the sections of the tab shown. --%>
                      <c:if test="${not v.shared or b.unitLineId == v.tabLineId}">
                        <c:if test="${b.section.lineId != prevLine}">
                            <c:set var="prevLine" value="${b.section.lineId}"/>
                            <%-- Line name (hidden by the script, which shows one line at a time). --%>
                            <c:set var="offBar" value="${v.group and b.section.lineId == b.unitLineId and not empty v.day and not v.day.notRunning}"/>
                            <div class="roster-line-part ${b.subline ? 'subline' : ''}${offBar ? ' has-off-bar' : ''}" id="line-part-${b.section.lineId}" data-part="${b.section.lineId}">
                                <h2 class="roster-line-name"><c:out value="${b.lineName}"/></h2>
                                <%-- Roster groups (owner, 2026-12-21): each main line of the group may be
                                     marked "won't run today" (not checked, takes nobody) and back. --%>
                                <c:if test="${offBar}">
                                    <div class="line-off-bar${b.lineOff ? ' off' : ''}">
                                        <c:if test="${b.lineOff}">
                                            <span class="badge grey not-running"><ic:icon name="circle-pause"/><c:out value="${t['roster.lineOffTag']}"/></span>
                                            <span class="line-off-note"><c:out value="${t['roster.lineOffNote']}"/></span>
                                        </c:if>
                                        <c:if test="${canStop}">
                                            <form method="post" action="<c:url value='/roster/line'/>"
                                                  <c:if test="${not b.lineOff}">data-confirm="<c:out value="${ui:fmt1(t, 'roster.lineOffAsk', b.lineName)}"/>"</c:if>>
                                                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                                <input type="hidden" name="action" value="lineOff">
                                                <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                                                <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                                                <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                                                <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
                                                <input type="hidden" name="partLine" value="<c:out value='${b.section.lineId}'/>">
                                                <input type="hidden" name="value" value="${b.lineOff ? 'Y' : 'N'}">
                                                <button type="submit" class="button secondary small">
                                                    <ic:icon name="${b.lineOff ? 'circle-play' : 'circle-pause'}"/><c:out value="${b.lineOff ? t['roster.lineOnButton'] : t['roster.lineOffButton']}"/>
                                                </button>
                                            </form>
                                        </c:if>
                                    </div>
                                </c:if>
                            </div>
                        </c:if>
                        <%-- Everyone on the section marked present and nothing wrong = the card folds
                             by itself (owner, 2026-12-04; js/section-fold.js). --%>
                        <c:set var="allPresent" value="${not empty b.entries and not b.emptySpot and not b.understaffed}"/>
                        <c:forEach items="${b.entries}" var="e"><c:if test="${not e.present}"><c:set var="allPresent" value="${false}"/></c:if></c:forEach>
                        <%-- An optional section left empty (owner, 2026-12-04) does not hold back
                             the line's green dot, and does not fold (its add box stays in view). --%>
                        <section class="roster-section ${b.understaffed or b.emptySpot ? 'red' : ''}${b.section.optional ? ' optional' : ''}${b.lineOff ? ' line-off' : ''}" id="section-${b.section.sectionId}" data-part="${b.section.lineId}"
                                 ${allPresent ? 'data-all-present' : ''} ${(b.section.optional or b.lineOff) and empty b.entries ? 'data-optional-empty' : ''}>
                            <div class="section-head">
                                <h2>
                                    <c:out value="${b.section.name}"/>
                                    <c:if test="${not empty b.section.stationNames}"><span class="stations">(<c:out value="${b.section.stationNames}"/>)</span></c:if>
                                </h2>
                                <%-- Attendance in the head (owner, 2026-12-04): seen even when folded. With
                                     more than one person the name goes with it. --%>
                                <span class="section-status">
                                    <%-- One badge per person, no names (owner, 2026-12-05); the name is the tooltip. --%>
                                    <c:forEach items="${b.entries}" var="e">
                                        <c:choose>
                                            <c:when test="${e.present}"><span class="badge green" title="<c:out value='${e.name}'/>"><ic:icon name="circle-check"/><c:out value="${t['attendance.PRESENT']}"/></span></c:when>
                                            <%-- Present but working on another line then (owner, 2026-12-10): the place is empty. --%>
                                            <c:when test="${e.missing}"><span class="badge red" title="<c:out value='${e.name}'/>"><c:out value="${t['attendance.MISSING']}"/></span></c:when>
                                            <c:when test="${e.waiting}"><span class="badge yellow" title="<c:out value='${e.name}'/>"><c:out value="${t['attendance.WAITING']}"/></span></c:when>
                                            <c:when test="${e.noClockIn}"><span class="badge red" title="<c:out value='${e.name}'/>"><c:out value="${t['attendance.NO_CLOCK_IN']}"/></span></c:when>
                                            <c:when test="${e.notMarked}"><span class="badge red" title="<c:out value='${e.name}'/>"><c:out value="${t['attendance.NOT_MARKED']}"/></span></c:when>
                                            <c:otherwise><span class="badge red" title="<c:out value='${e.name}'/>"><c:out value="${t['attendance.ABSENT']}"/></span></c:otherwise>
                                        </c:choose>
                                    </c:forEach>
                                </span>
                                <%-- Move / Swap (owner, 2026-12-05: in the section head): opens the pop-up for
                                     this section's person; with two people the pop-up asks who moves first.
                                     The button and the fold arrow stay together (owner, 2026-12-07: no overlap). --%>
                                <span class="head-actions">
                                <c:if test="${v.canEdit and b.editable and not empty b.entries}">
                                    <button type="button" class="button secondary small swap-open" data-swap-open hidden
                                            data-section="${b.section.sectionId}"><ic:icon name="arrow-left-right"/><c:out value="${t['roster.swapButton']}"/></button>
                                </c:if>
                                <%-- Every section folds (owner, 2026-12-04; js/section-fold.js). The "Find
                                     cover" button was removed here (owner, 2026-12-04): Coverage finder menu. --%>
                                <button type="button" class="section-fold" data-section-fold="section-${b.section.sectionId}"
                                        aria-expanded="true" title="<c:out value="${t['roster.foldSection']}"/>"><ic:icon name="chevron-down"/></button>
                                </span>
                            </div>
                            <div class="section-body">
                                <%-- The section's tags in one row (owner, 2026-12-01): Critical (one critical
                                     station is enough), the kinds of work from its stations, Empty, Inactive.
                                     Shown beside the add box at the bottom of the card (owner, 2026-12-04:
                                     saves space); worked out here, written out there. --%>
                                <c:set var="sectionTagsHtml">
                                    <c:if test="${b.emptySpot}"><span class="badge red"><c:out value="${t['roster.emptyAt']}"/></span></c:if>
                                    <%-- Overtime (Phase 8): reminder / alarm when the stayers leave. --%>
                                    <c:forEach items="${ot.bySection[b.section.sectionId]}" var="f">
                                        <c:choose>
                                            <c:when test="${f.alarm}"><span class="badge red"><ic:icon name="clock"/><c:out value="${ui:fmt2(t, 'overtime.flagAlarm', f.names, ui:ampm(t, f.atText))}"/></span></c:when>
                                            <c:when test="${f.reminder}"><span class="badge yellow"><ic:icon name="clock"/><c:out value="${ui:fmt2(t, 'overtime.flagReminder', f.names, ui:ampm(t, f.atText))}"/></span></c:when>
                                            <c:when test="${f.waiting}"><span class="badge blue"><c:out value="${t['overtime.flagWaiting']}"/></span></c:when>
                                            <c:otherwise><span class="badge red"><c:out value="${t['overtime.flagNeeded']}"/></span></c:otherwise>
                                        </c:choose>
                                    </c:forEach>
                                    <c:if test="${b.section.critical}"><span class="badge critical${b.understaffed ? ' short' : ''}"><c:out value="${t['structure.critical']}"/>:
                                        <c:out value="${ui:fmt1(t, 'roster.needsQualified', b.section.needOnRoster)}"/></span></c:if>
                                    <c:set var="tagSection" value="${b.section}"/><c:set var="tagNoCritical" value="${true}"/>
                                    <%@ include file="/WEB-INF/jspf/section-tags.jspf" %>
                                    <c:if test="${not b.section.active}"><span class="badge grey"><c:out value="${t['common.inactive']}"/></span></c:if>
                                </c:set>

                                <c:if test="${not empty b.entries}">
                                    <table class="roster-rows">
                                        <tbody>
                                        <c:forEach items="${b.entries}" var="e">
                                            <tr id="entry-${e.assignmentId}" class="${e.plantAbsent or e.missing ? 'absent' : ''}">
                                                <%-- Attendance (absent unless marked present; clock-ins mark present, the
                                                     TL's mark wins) is shown in the section's head (owner, 2026-12-04). --%>
                                                <td class="who-cell"><a href="<c:url value='/certs/worker'><c:param name='id' value='${e.employeeId}'/></c:url>"><c:out value="${e.name}"/></a>
                                                    <c:if test="${not empty e.clockIn}"><br><span class="hint inline"><c:out value="${ui:fmt1(t, 'roster.clockedInAt', ui:ampm(t, e.clockIn))}"/></span></c:if>
                                                    <c:forEach items="${e.notes}" var="n"><br><span class="hint inline"><c:out value="${ui:fmt1(t, 'roster.coversElsewhere', n)}"/></span></c:forEach>
                                                    <%-- Planned absences (Phase 11): not counted on the section then. --%>
                                                    <c:forEach items="${e.absences}" var="a"><br><span class="badge planned-away"><ic:icon name="calendar-clock"/><%@ include file="/WEB-INF/jspf/absence-text.jspf" %></span></c:forEach>
                                                    <c:if test="${e.overtime}"><br><span class="badge blue"><ic:icon name="clock"/><c:out value="${ui:fmt1(t, 'overtime.entryBadge', ui:ampm(t, e.toText))}"/></span></c:if>
                                                    <c:if test="${e.swap}"><br><span class="badge blue"><c:out value="${ui:fmt1(t, 'overtime.swapBadge', ui:ampm(t, e.toText))}"/></span></c:if>
                                                    <%-- Owner, 2026-12-10: present but working on another line then ("Missing"),
                                                         or waiting to be put to work on this confirmed roster. --%>
                                                    <c:if test="${e.missing}"><br><span class="hint inline missing-note"><ic:icon name="arrow-left-right"/><c:choose>
                                                        <c:when test="${not empty e.missingLine}"><c:out value="${ui:fmt2(t, 'roster.missingOn', e.missingLine, ui:ampm(t, e.missingFrom))}"/></c:when>
                                                        <c:otherwise><c:out value="${t['roster.missingElsewhere']}"/></c:otherwise></c:choose></span></c:if>
                                                    <c:if test="${e.waiting}"><br><span class="hint inline"><c:out value="${t['roster.waitingHint']}"/></span></c:if>
                                                    <c:if test="${v.canEdit and b.editable and (e.missing or e.waiting)}">
                                                        <form method="post" action="<c:url value='/roster/line'/>" class="row-mark">
                                                            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                                            <input type="hidden" name="action" value="workHere">
                                                            <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                                                            <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                                                            <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                                                            <input type="hidden" name="assignment" value="<c:out value='${e.assignmentId}'/>">
                                                            <button type="submit" class="mark-button"><ic:icon name="user-check"/><c:out value="${t['roster.workHere']}"/></button>
                                                        </form>
                                                    </c:if>
                                                    <%-- Under the name (owner, 2026-12-05): "Mark absent", or "Mark present" once
                                                         marked absent. The Present button stays on the right while pending.
                                                         Since 2026-12-10 the mark is the person's ONE mark of the day. --%>
                                                    <c:if test="${v.canEdit and b.editable}">
                                                        <c:set var="markedAbsent" value="${e.plantAbsent}"/>
                                                        <form method="post" action="<c:url value='/roster/line'/>" class="row-mark">
                                                            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                                            <input type="hidden" name="action" value="attendance">
                                                            <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                                                            <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                                                            <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                                                            <input type="hidden" name="assignment" value="<c:out value='${e.assignmentId}'/>">
                                                            <input type="hidden" name="value" value="${markedAbsent ? 'PRESENT' : 'ABSENT'}">
                                                            <button type="submit" class="mark-button"><ic:icon name="${markedAbsent ? 'user-check' : 'user-round-minus'}"/><c:out value="${t[markedAbsent ? 'roster.markPresentShort' : 'roster.markAbsentShort']}"/></button>
                                                        </form>
                                                        <%-- Shortcut (owner, 2026-12-10): take this person off today's roster in one
                                                             tap (asks first; same as "..." > Change > Remove). --%>
                                                        <form method="post" action="<c:url value='/roster/entry'/>" class="row-mark"
                                                              data-confirm="<c:out value="${ui:fmt1(t, 'roster.removeTodayAsk', e.name)}"/>">
                                                            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                                            <input type="hidden" name="action" value="remove">
                                                            <input type="hidden" name="id" value="<c:out value='${e.assignmentId}'/>">
                                                            <button type="submit" class="mark-button"><ic:icon name="user-x"/><c:out value="${t['roster.removeToday']}"/></button>
                                                        </form>
                                                    </c:if></td>
                                                <%-- Times only when not the whole shift ("Whole shift" not written: owner, 2026-12-04). --%>
                                                <td class="slot"><c:if test="${not e.wholeShift}"><c:out value="${ui:ampm(t, e.fromText).concat('–').concat(ui:ampm(t, e.toText))}"/></c:if></td>
                                                <td>
                                                    <%-- Qualified (U/O) shows nothing for now (owner, 2026-12-05: the green "O" was
                                                         taken for attendance); only the warnings below. --%>
                                                    <c:choose>
                                                        <c:when test="${e.qualified}"></c:when>
                                                        <c:when test="${e.needsSupervision}"><span class="badge">L &middot; <c:out value="${t['roster.needsSupervision']}"/></span></c:when>
                                                        <%-- An assessment is waiting (owner, 2026-12-03): say so instead of "Not certified". --%>
                                                        <c:when test="${e.assessmentPending}"><span class="badge pending-approval"><c:out value="${t['roster.certPendingApproval']}"/></span></c:when>
                                                        <c:when test="${e.expired}"><span class="badge"><c:out value="${t['roster.notCertified']}"/> (<c:out value="${t['certs.expired']}"/>)</span></c:when>
                                                        <c:otherwise><span class="badge"><c:out value="${t['roster.notCertified']}"/></span></c:otherwise>
                                                    </c:choose>
                                                </td>
                                                <c:if test="${v.canEdit and b.editable}">
                                                    <td class="roster-actions">
                                                        <%-- Present above Absent (owner, 2026-12-04). --%>
                                                        <div class="att-buttons">
                                                        <c:forEach items="${['PRESENT']}" var="a">
                                                            <c:if test="${empty e.plant and not e.overtime and not e.swap}">
                                                                <form method="post" action="<c:url value='/roster/line'/>" class="inline">
                                                                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                                                    <input type="hidden" name="action" value="attendance">
                                                                    <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                                                                    <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                                                                    <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                                                                    <input type="hidden" name="assignment" value="<c:out value='${e.assignmentId}'/>">
                                                                    <input type="hidden" name="value" value="${a}">
                                                                    <button type="submit" class="button small ${a == 'ABSENT' ? 'secondary' : ''}"><c:out value="${t['roster.mark.'.concat(a)]}"/></button>
                                                                </form>
                                                            </c:if>
                                                        </c:forEach>
                                                        </div>
                                                        <%-- No certification on this section yet: assess later in the day from here. --%>
                                                        <%-- (An assessment waiting: "Cert pending approval" in the level column.) --%>
                                                        <c:if test="${(empty e.levelCode or e.expired) and not e.assessmentPending and (user.tl or user.sv)}">
                                                            <c:url var="assessUrl" value="/certs/assess"><c:param name="employee" value="${e.employeeId}"/><c:param name="section" value="${b.section.sectionId}"/><c:param name="back" value="${rosterPath}"/><c:param name="roster" value="${v.day.rosterId}"/></c:url>
                                                            <a class="button small" href="<c:out value='${assessUrl}'/>"><c:out value="${t['roster.assess']}"/></a>
                                                        </c:if>

                                                        <%-- "..." = Change (section, times, rotate, remove). --%>
                                                        <details class="nav-group menu-right row-menu">
                                                            <summary aria-label="<c:out value="${t['roster.moreActions']}"/>"><ic:icon name="ellipsis"/></summary>
                                                            <div class="nav-menu">
                                                                <a class="menu-item" href="<c:url value='/roster/entry'><c:param name='id' value='${e.assignmentId}'/></c:url>"><c:out value="${t['roster.change']}"/></a>
                                                            </div>
                                                        </details>
                                                    </td>
                                                </c:if>
                                            </tr>
                                        </c:forEach>
                                        </tbody>
                                    </table>
                                </c:if>

                                <c:if test="${not empty b.covers}">
                                    <p class="cover-title"><c:out value="${t['roster.coverTitle']}"/></p>
                                    <table class="roster-rows cover">
                                        <tbody>
                                        <c:forEach items="${b.covers}" var="e">
                                            <tr id="entry-${e.assignmentId}">
                                                <td class="who-cell"><a href="<c:url value='/certs/worker'><c:param name='id' value='${e.employeeId}'/></c:url>"><c:out value="${e.name}"/></a>
                                                    <c:if test="${not empty e.homeLineName}"><br><span class="hint inline"><c:out value="${ui:fmt1(t, 'roster.fromLine', e.homeLineName)}"/></span></c:if></td>
                                                <td class="slot"><c:out value="${ui:ampm(t, e.fromText)}"/>&ndash;<c:out value="${ui:ampm(t, e.toText)}"/></td>
                                                <td>
                                                    <c:choose>
                                                        <c:when test="${e.qualified}"></c:when>
                                                        <c:when test="${e.needsSupervision}"><span class="badge">L &middot; <c:out value="${t['roster.needsSupervision']}"/></span></c:when>
                                                        <c:when test="${e.assessmentPending}"><span class="badge pending-approval"><c:out value="${t['roster.certPendingApproval']}"/></span></c:when>
                                                        <c:otherwise><span class="badge"><c:out value="${t['roster.notCertified']}"/></span></c:otherwise>
                                                    </c:choose>
                                                </td>
                                                <c:if test="${v.canEdit and b.editable}">
                                                    <td class="roster-actions"><a class="button secondary small" href="<c:url value='/roster/entry'><c:param name='id' value='${e.assignmentId}'/></c:url>"><c:out value="${t['roster.change']}"/></a></td>
                                                </c:if>
                                            </tr>
                                        </c:forEach>
                                        </tbody>
                                    </table>
                                </c:if>

                                <%-- Shared crews, a line's tab: the people of the crew placed here for when the
                                     crew works this line (owner, 2026-12-03), and a box to place one more. --%>
                                <c:if test="${planTab}">
                                    <div class="crew-planned">
                                        <p class="cover-title"><c:out value="${t['crew.plannedTitle']}"/></p>
                                        <c:if test="${empty b.planned}"><p class="hint"><c:out value="${t['crew.nobodyPlanned']}"/></p></c:if>
                                        <c:forEach items="${b.planned}" var="pl">
                                            <div class="crew-planned-row">
                                                <a href="<c:url value='/certs/worker'><c:param name='id' value='${pl.employeeId}'/></c:url>"><c:out value="${pl.name}"/></a>
                                                <c:if test="${v.canEdit and b.editable}">
                                                    <form method="post" action="<c:url value='/roster/line'/>" class="inline">
                                                        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                                        <input type="hidden" name="action" value="unplan">
                                                        <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                                                        <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                                                        <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                                                        <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
                                                        <input type="hidden" name="tab" value="<c:out value='${v.tabLineId}'/>">
                                                        <input type="hidden" name="employee" value="<c:out value='${pl.employeeId}'/>">
                                                        <button type="submit" class="button secondary small"><c:out value="${t['crew.unplan']}"/></button>
                                                    </form>
                                                </c:if>
                                            </div>
                                        </c:forEach>
                                        <c:if test="${v.canEdit and b.editable and b.section.active and fn:length(b.planned) < b.section.maxPeople}">
                                            <c:set var="again" value="${retry[b.section.sectionId]}"/>
                                            <c:set var="crit" value="${b.section.critical or b.certifiedFree ge 0}"/>
                                            <c:choose>
                                                <%-- Critical (owner, 2026-12-03): only crew members certified U/O here;
                                                     none in the crew = no box, certify someone first. --%>
                                                <c:when test="${b.noneOfCrewCertified}">
                                                    <p class="notice no-certified" role="alert"><ic:icon name="triangle-alert"/><c:out value="${t['crew.noCertified']}"/></p>
                                                </c:when>
                                                <c:otherwise>
                                                    <div class="inline-form roster-add">
                                                        <input type="hidden" form="roster-plan-form" id="planpick-${b.section.sectionId}" name="planpick_${b.section.sectionId}" value="">
                                                        <label class="visually-hidden" for="plan-${b.section.sectionId}"><c:out value="${t['crew.planBox']}"/></label>
                                                        <input form="roster-plan-form" id="plan-${b.section.sectionId}" name="plan_${b.section.sectionId}" type="text" maxlength="120"
                                                               class="${empty again ? '' : 'retry'}" value="<c:out value='${again.text}'/>"
                                                               placeholder="<c:out value="${crit ? t['roster.addCertified'] : t['crew.planBox']}"/>" autocomplete="off"
                                                               data-hover-section="${b.section.sectionId}"
                                                               data-picker-url="<c:url value='/roster/people'><c:param name='roster' value='${v.day.rosterId}'/><c:param name='crew' value='${v.tabLineId}'/><c:param name='section' value='${b.section.sectionId}'/></c:url>"
                                                               ${crit ? 'data-show-pool' : ''}
                                                               data-pick-field="planpick-${b.section.sectionId}" data-initial-pick="<c:out value='${again.pick}'/>"
                                                               data-empty-text="<c:out value="${crit ? t['roster.noMatchCertified'] : t['roster.noMatch']}"/>"
                                                               data-picked-text="<c:out value="${t['roster.pickPickedHere']}"/>">
                                                    </div>
                                                </c:otherwise>
                                            </c:choose>
                                            <%@ include file="/WEB-INF/jspf/certify-tm.jspf" %>
                                        </c:if>
                                    </div>
                                </c:if>

                                <%-- This section's box, part of the one add form above (form="roster-add-form").
                                     The list never offers someone already picked in another box on the page
                                     (js/person-picker.js). --%>
                                <%-- One person per section (owner, 2026-12-03; two where ADMIN added a
                                     second person): once the place is taken the box goes. Marking the
                                     person absent frees it for a replacement. --%>
                                <%-- Bottom row (owner, 2026-12-04): the add box (or "has its person"), then the tags. --%>
                                <c:set var="showAdd" value="${v.canEdit and b.editable and b.section.active and not v.poolLocked and not planTab and not b.lineOff}"/>
                                <div class="section-foot">

                                <c:if test="${showAdd and not b.full}">
                                    <c:set var="again" value="${retry[b.section.sectionId]}"/>
                                    <c:set var="crit" value="${b.section.critical or b.certifiedFree ge 0}"/>
                                    <c:choose>
                                        <%-- Critical section with nobody certified (U/O) free (owner, 2026-12-03):
                                             no box; certify someone first. --%>
                                        <c:when test="${b.noneCertified}">
                                            <p class="notice no-certified" role="alert"><ic:icon name="triangle-alert"/><c:out value="${t['roster.noCertified']}"/></p>
                                        </c:when>
                                        <c:otherwise>
                                            <div class="inline-form roster-add">
                                                <input type="hidden" form="roster-add-form" id="pick-${b.section.sectionId}" name="pick_${b.section.sectionId}" value="">
                                                <label class="visually-hidden" for="add-${b.section.sectionId}"><c:out value="${t['roster.addId']}"/></label>
                                                <%-- Critical: only people certified U/O here are listed, all of them
                                                     as soon as the box is tapped (data-show-pool). --%>
                                                <input form="roster-add-form" id="add-${b.section.sectionId}" name="employee_${b.section.sectionId}" type="text" maxlength="120"
                                                       class="${empty again ? '' : 'retry'}" value="<c:out value='${again.text}'/>"
                                                       placeholder="<c:out value="${crit ? t['roster.addCertified'] : t['roster.addId']}"/>" autocomplete="off"
                                                       data-hover-section="${b.section.sectionId}"
                                                       data-picker-url="<c:url value='/roster/people'><c:param name='roster' value='${v.day.rosterId}'/><c:param name='section' value='${b.section.sectionId}'/></c:url>"
                                                       ${crit ? 'data-show-pool' : ''}
                                                       data-pick-field="pick-${b.section.sectionId}" data-initial-pick="<c:out value='${again.pick}'/>"
                                                       data-empty-text="<c:out value="${crit ? t['roster.noMatchCertified'] : t['roster.noMatch']}"/>"
                                                       data-picked-text="<c:out value="${t['roster.pickPickedHere']}"/>">
                                            </div>
                                        </c:otherwise>
                                    </c:choose>
                                </c:if>
                                <%-- Already escaped when worked out above. --%>
                                <c:if test="${not empty fn:trim(sectionTagsHtml)}"><p class="section-tags">${sectionTagsHtml}</p></c:if>
                                </div>
                                <c:if test="${showAdd and not b.full}">
                                    <%@ include file="/WEB-INF/jspf/certify-tm.jspf" %>
                                </c:if>
                            </div>
                        </section>
                      </c:if>
                    </c:forEach>
                </div>

                <%-- The layout picture of the line shown (owner, 2026-12-01; on the right since
                     2026-12-03): point at or tap a station for its card (who is on it); "Show on
                     layout" on a section lights up its stations. A line without a picture of its
                     own may be on another line's (shared picture); else a short note. --%>
                <c:if test="${hasMap}">
                    <c:set var="layRoster" value="${v.sectionMap}"/>
                    <c:set var="layEdit" value="${false}"/>
                    <section class="map-panel" data-map-panel data-map-external>
                        <div class="map-panel-head">
                            <ic:icon name="map"/>
                            <strong class="map-title" data-map-title-slot></strong>
                            <span class="map-subtitle">&middot; <c:out value="${t['layout.title']}"/></span>
                            <div class="map-zoom">
                                <button type="button" class="map-zoom-button" data-zoom="fit"><c:out value="${t['map.fit']}"/></button>
                                <button type="button" class="map-zoom-button" data-zoom="out" aria-label="<c:out value="${t['map.zoomOut']}"/>"><ic:icon name="zoom-out"/></button>
                                <output class="map-zoom-value" aria-live="polite">100%</output>
                                <button type="button" class="map-zoom-button" data-zoom="in" aria-label="<c:out value="${t['map.zoomIn']}"/>"><ic:icon name="zoom-in"/></button>
                            </div>
                        </div>
                        <%-- Part produced (owner, 2026-12-10: "on top of the layout, not too invasive", 1.5x): a
                             card in the panel's top right corner with the part of the line whose picture is on
                             screen (RosterServlet partMedia: line id -> its own video / picture, else its main
                             line's). One figure per picture page (data-part-for); js/part-video.js shows the one
                             for the page shown. A video is still until pointed at (mouse) or tapped (iPad), then
                             loops, muted, no controls ("#t=0.1" shows the first frame on iPads); a picture just
                             shows. The minus button shrinks it to a chip, remembered in the browser tab. --%>
                        <c:if test="${not empty partMedia}">
                            <div class="part-video" data-part-video>
                                <button type="button" class="part-video-chip" data-part-open hidden>
                                    <ic:icon name="box"/><c:out value="${t['roster.partProduced']}"/></button>
                                <c:forEach items="${partMedia}" var="pm">
                                    <c:url var="pmUrl" value="/parts/video"><c:param name="line" value="${pm.value.lineId}"/><c:param name="v" value="${pm.value.version}"/></c:url>
                                    <figure class="part-video-card" data-part-card data-part-for="${pm.key}" hidden>
                                        <c:choose>
                                            <c:when test="${pm.value.video}">
                                                <video src="${pmUrl}#t=0.1" muted loop playsinline preload="metadata"
                                                       aria-label="<c:out value="${t['roster.partProduced']}"/>"></video>
                                            </c:when>
                                            <c:otherwise><img src="${pmUrl}" alt="<c:out value="${t['roster.partProduced']}"/>"></c:otherwise>
                                        </c:choose>
                                        <figcaption><ic:icon name="box"/><span><c:out value="${t['roster.partProduced']}"/></span>
                                            <button type="button" class="part-video-min" data-part-close
                                                    aria-label="<c:out value="${t['roster.partHide']}"/>" title="<c:out value="${t['roster.partHide']}"/>"><ic:icon name="minus"/></button>
                                        </figcaption>
                                    </figure>
                                </c:forEach>
                            </div>
                            <script src="<c:url value='/js/part-video.js'/>" defer></script>
                        </c:if>
                        <c:set var="prevLine" value="${-1}"/>
                        <c:forEach items="${v.sections}" var="b">
                            <c:if test="${(not v.shared or b.unitLineId == v.tabLineId) and b.section.lineId != prevLine}">
                                <c:set var="prevLine" value="${b.section.lineId}"/>
                                <c:set var="lay" value="${layoutOf[b.section.lineId]}"/>
                                <c:if test="${not empty lay}">
                                    <div class="map-scroll" data-map-page="${b.section.lineId}" data-map-title="<c:out value='${b.lineName}'/>">
                                        <%@ include file="/WEB-INF/jspf/layout-map.jspf" %>
                                    </div>
                                </c:if>
                            </c:if>
                        </c:forEach>
                        <div class="map-scroll map-none" data-map-page="none" hidden>
                            <p class="hint"><c:out value="${t['roster.noLayout']}"/></p>
                        </div>
                    </section>
                </c:if>
            </div>
        </div>

        <%-- ---------- Move / Swap pop-up (owner, 2026-12-05) ----------
             Opened by a person's "Move / Swap" button (js/roster-swap.js fills in who). Lists every
             section of this roster the user may change, grouped by line (main line, then sublines),
             with the people on it: tap a section's "Move here" to move them, or a person to trade
             places. "From now" keeps where they were before now on record; "Whole shift" fixes a
             placement mistake. RosterService.swap checks everything again. --%>
        <c:if test="${v.canEdit and not empty v.day}">
            <dialog class="popup swap-popup" id="roster-swap" aria-labelledby="roster-swap-title">
                <form method="post" action="<c:url value='/roster/line'/>" class="form">
                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                    <input type="hidden" name="action" value="swap">
                    <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                    <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                    <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                    <input type="hidden" name="assignment" value="" data-swap-assignment>
                    <div class="swap-head">
                        <h2 id="roster-swap-title"><ic:icon name="arrow-left-right"/><span data-swap-title data-text="<c:out value="${t['roster.swapTitle']}"/>"></span></h2>
                        <button type="submit" class="icon-button" formmethod="dialog" formnovalidate aria-label="<c:out value="${t['common.cancel']}"/>"><ic:icon name="x"/></button>
                    </div>
                    <p class="hint"><c:out value="${t['roster.swapHint']}"/></p>
                    <%-- Two people on the section: pick who moves (js/roster-swap.js). --%>
                    <div class="swap-who" data-swap-who hidden>
                        <strong><c:out value="${t['roster.swapWho']}"/></strong>
                        <div class="swap-who-list" data-swap-who-list></div>
                    </div>
                    <fieldset class="swap-when">
                        <legend><c:out value="${t['roster.swapWhen']}"/></legend>
                        <c:if test="${not v.shiftEnded}">
                            <label class="check"><input type="radio" name="from" value="now"${v.shiftStarted ? ' checked' : ''}> <c:out value="${ui:fmt1(t, 'roster.swapFromNow', ui:ampm(t, v.stopNowText))}"/></label>
                        </c:if>
                        <label class="check"><input type="radio" name="from" value="whole"${v.shiftStarted and not v.shiftEnded ? '' : ' checked'}> <c:out value="${t['roster.swapWhole']}"/></label>
                    </fieldset>
                    <div class="swap-list">
                        <c:set var="prevLine" value="${-1}"/>
                        <c:forEach items="${v.sections}" var="b">
                            <c:if test="${b.editable and b.section.active}">
                                <c:if test="${b.section.lineId != prevLine}">
                                    <c:set var="prevLine" value="${b.section.lineId}"/>
                                    <h3 class="swap-line"><c:out value="${b.lineName}"/><c:if test="${b.subline}"> <span class="hint">&middot; <c:out value="${t['roster.swapSubline']}"/></span></c:if></h3>
                                </c:if>
                                <div class="swap-row" data-swap-section="${b.section.sectionId}">
                                    <div class="swap-sec">
                                        <strong><c:out value="${b.section.name}"/></strong>
                                        <c:if test="${b.section.critical}"><span class="badge critical"><c:out value="${t['structure.critical']}"/></span></c:if>
                                        <c:if test="${not empty b.section.stationNames}"><span class="hint"><c:out value="${b.section.stationNames}"/></span></c:if>
                                        <span class="swap-here" data-swap-here hidden><c:out value="${t['roster.swapNowHere']}"/></span>
                                    </div>
                                    <div class="swap-people">
                                        <c:forEach items="${b.entries}" var="e">
                                            <button type="submit" name="target" value="${b.section.sectionId}-${e.assignmentId}" class="swap-person"
                                                    data-swap-employee="${e.employeeId}" data-swap-assignment-id="${e.assignmentId}" data-swap-name="<c:out value='${e.name}'/>">
                                                <ic:icon name="arrow-left-right"/><span><c:out value="${e.name}"/><c:if test="${not e.wholeShift}"> <span class="hint"><c:out value="${ui:ampm(t, e.fromText).concat('–').concat(ui:ampm(t, e.toText))}"/></span></c:if></span>
                                                <em><c:out value="${t['roster.swapWith']}"/></em>
                                            </button>
                                        </c:forEach>
                                        <c:if test="${not b.full}">
                                            <button type="submit" name="target" value="${b.section.sectionId}" class="swap-move">
                                                <ic:icon name="arrow-right"/><c:out value="${empty b.entries ? t['roster.swapMoveEmpty'] : t['roster.swapMove']}"/>
                                            </button>
                                        </c:if>
                                    </div>
                                </div>
                            </c:if>
                        </c:forEach>
                    </div>
                </form>
            </dialog>
            <script src="<c:url value='/js/roster-swap.js'/>" defer></script>
        </c:if>

        <%-- ---------- Break coverage: each break window (lunch) stops or runs with cover ---------- --%>
        <c:if test="${not empty v.breaks}">
            <div class="roster-breaks-panel" data-view-panel="breaks" id="breaks">
                <div class="roster-breaks">
                    <c:forEach items="${v.breaks}" var="bv">
                        <div class="roster-break">
                            <strong><c:out value="${ui:local(t, bv.window.name)}"/></strong>
                            <c:out value="${ui:ampm(t, bv.window.startTime)}"/>&ndash;<c:out value="${ui:ampm(t, bv.window.endTime)}"/>:
                            <c:choose>
                                <c:when test="${bv.running}"><span class="badge blue"><c:out value="${ui:fmt1(t, 'roster.breakRuns', bv.coverCount)}"/></span></c:when>
                                <c:otherwise><span class="badge grey"><c:out value="${t['roster.breakStops']}"/></span></c:otherwise>
                            </c:choose>
                            <c:if test="${v.canEdit}">
                                <a class="button small" href="<c:url value='/roster/cover'><c:param name='roster' value='${v.day.rosterId}'/><c:param name='break' value='${bv.window.breakId}'/></c:url>"><c:out value="${t['cover.plan']}"/></a>
                                <c:if test="${bv.running}">
                                    <form method="post" action="<c:url value='/roster/line'/>" class="inline">
                                        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                        <input type="hidden" name="action" value="running">
                                        <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                                        <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                                        <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                                        <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
                                        <input type="hidden" name="break" value="<c:out value='${bv.window.breakId}'/>">
                                        <input type="hidden" name="value" value="N">
                                        <button type="submit" class="button secondary small"><c:out value="${t['roster.breakStopButton']}"/></button>
                                    </form>
                                </c:if>
                            </c:if>
                        </div>
                    </c:forEach>
                </div>
            </div>
        </c:if>

        <%-- Bar at the bottom of the screen (owner's design, 2026-12-03): ONE "Add all" for
             the whole roster (greyed out until a name is entered; js/person-picker.js), and
             "Confirm roster · Start line" (back on 2026-12-10, owner: attendance is one mark per
             person per day; confirming puts the people present on this roster to work here). --%>
        <c:set var="barAdd" value="${v.canEdit and not v.poolLocked and not planTab}"/>
        <c:set var="barPlan" value="${v.canEdit and planTab}"/>
        <c:set var="barConfirm" value="${v.canEdit and not empty v.day and not v.day.confirmed and not v.day.notRunning}"/>
        <c:if test="${barAdd or barPlan or barConfirm}">
            <div class="add-all-bar roster-bar">
                <%-- Add all / Save places belong to the Staffing view only (owner, 2026-12-03):
                     hidden on Break coverage (js/roster-view.js). --%>
                <c:if test="${barAdd}">
                    <span class="bar-group" data-staffing-only>
                    <button type="submit" form="roster-add-form" class="button" data-add-all title="<c:out value="${t['roster.addAllHint']}"/>"><ic:icon name="user-plus"/><c:out value="${t['roster.addAll']}"/></button>
                    <span class="bar-hint" data-add-all-hint hidden><ic:icon name="info"/><c:out value="${ui:fmt1(t, 'roster.addAllEnable', t['roster.addAll'])}"/></span>
                    </span>
                </c:if>
                <c:if test="${barPlan}">
                    <span class="bar-group" data-staffing-only>
                    <button type="submit" form="roster-plan-form" class="button" data-add-all><ic:icon name="users"/><c:out value="${t['crew.planSave']}"/></button>
                    <span class="bar-hint" data-add-all-hint hidden><ic:icon name="info"/><c:out value="${ui:fmt1(t, 'roster.addAllEnable', t['crew.planSave'])}"/></span>
                    </span>
                </c:if>
                <c:if test="${barConfirm}">
                    <form method="post" action="<c:url value='/roster/line'/>" class="bar-confirm">
                        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                        <input type="hidden" name="action" value="confirm">
                        <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                        <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                        <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                        <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
                        <%-- Owner, 2026-12-10: greyed out with the reason only below the minimum
                             coverage (ROSTER_MIN_START_PERCENT); with empty / absent / pending spots
                             above it, the button opens a pop-up listing them and asking if it is OK
                             to start. The server checks again (RosterService.coverage). --%>
                        <c:set var="cv" value="${v.coverage}"/>
                        <c:if test="${not empty cv}"><span class="bar-coverage"><c:out value="${ui:fmt3(t, 'roster.coverageShort', cv.percent, cv.covered, cv.spots)}"/></span></c:if>
                        <c:choose>
                            <c:when test="${not empty v.confirmBlockKey}">
                                <c:set var="ba" value="${v.confirmBlockArgs}"/>
                                <c:set var="whyNot" value="${ui:fmt3(t, v.confirmBlockKey, ba[0], fn:length(ba) > 1 ? ba[1] : '', fn:length(ba) > 2 ? ba[2] : '')}"/>
                                <span class="bar-error" title="<c:out value='${whyNot}'/>"><c:out value="${whyNot}"/></span>
                                <button type="submit" class="button" disabled><ic:icon name="circle-play"/><c:out value="${t['roster.confirmStart']}"/></button>
                            </c:when>
                            <c:when test="${not empty cv and cv.gaps}">
                                <button type="button" class="button" data-open-dialog="roster-start-gaps"
                                        title="<c:out value="${t['roster.confirmStartHint']}"/>"><ic:icon name="circle-play"/><c:out value="${t['roster.confirmStart']}"/></button>
                            </c:when>
                            <c:otherwise>
                                <button type="submit" class="button" title="<c:out value="${t['roster.confirmStartHint']}"/>"><ic:icon name="circle-play"/><c:out value="${t['roster.confirmStart']}"/></button>
                            </c:otherwise>
                        </c:choose>
                    </form>
                    <%-- Start with gaps? (owner, 2026-12-10): the spots not covered, then OK / Cancel. --%>
                    <c:if test="${empty v.confirmBlockKey and not empty cv and cv.gaps}">
                        <dialog class="popup" id="roster-start-gaps" aria-labelledby="roster-start-gaps-title">
                            <h2 id="roster-start-gaps-title"><ic:icon name="triangle-alert"/><c:out value="${t['roster.gapsTitle']}"/></h2>
                            <p><c:out value="${ui:fmt3(t, 'roster.gapsText', cv.percent, cv.covered, cv.spots)}"/></p>
                            <ul class="gap-list">
                                <c:forEach items="${cv.gapList}" var="g">
                                    <li><strong><c:out value="${g[0]}"/></strong> &middot; <c:out value="${t['roster.gap.'.concat(g[1])]}"/></li>
                                </c:forEach>
                            </ul>
                            <p class="hint"><c:out value="${t['roster.gapsAsk']}"/></p>
                            <form method="post" action="<c:url value='/roster/line'/>" class="certify-actions">
                                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                <input type="hidden" name="action" value="confirm">
                                <input type="hidden" name="accept" value="1">
                                <input type="hidden" name="line" value="<c:out value='${v.line.lineId}'/>">
                                <input type="hidden" name="date" value="<c:out value='${v.dateText}'/>">
                                <input type="hidden" name="shift" value="<c:out value='${v.shift}'/>">
                                <input type="hidden" name="roster" value="<c:out value='${v.day.rosterId}'/>">
                                <button type="submit" class="button"><ic:icon name="circle-play"/><c:out value="${t['roster.gapsOk']}"/></button>
                                <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
                            </form>
                        </dialog>
                    </c:if>
                </c:if>
            </div>
        </c:if>
    </c:otherwise>
</c:choose>

<c:if test="${hasMap}"><script src="<c:url value='/js/layout-map.js'/>" defer></script>
    <script src="<c:url value='/js/map-panel.js'/>" defer></script></c:if>
<script src="<c:url value='/js/roster-view.js'/>" defer></script>
<script src="<c:url value='/js/section-fold.js'/>" defer></script>
<script src="<c:url value='/js/auto-submit.js'/>" defer></script>
<script src="<c:url value='/js/confirm-submit.js'/>" defer></script>
<c:if test="${ot.refresh}"><script src="<c:url value='/js/auto-refresh.js'/>" defer></script></c:if>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
