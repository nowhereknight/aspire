<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Weekend plan (owner, 2026-12-05, Phase 11): on a day off (the shift's weekend: days = Sat + Sun,
     nights = Fri + Sat; or a holiday / shutdown) lines do not run unless ticked here. SV = the
     lines of their areas on their shift; ADMIN = every line. At the shift start the others start
     as "Line won’t start now" (no alarms).
     Calendar (owner's pictures, 2026-12-05): Month / Week / Day views, Today and arrows; each day
     shows per shift a blue "Normal Production Day" when most lines run, an orange list of the
     running lines (LQ2 > NX4a > MQ4a Dash > CVa > MVa, then A-Z) when some run, nothing when none.
     Tapping a day opens its Day view, where the lines are ticked. --%>
<c:set var="pageTitle" value="${t['nav.weekendPlan']}"/>
<c:set var="bodyClass" value="wide"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<c:set var="multiShift" value="${shift == 'all'}"/>

<div class="cal-toolbar">
    <a class="button secondary cal-today" href="<c:url value='/roster/weekend'><c:param name='view' value='${view}'/><c:param name='date' value='${today}'/><c:param name='shift' value='${shift}'/></c:url>"><c:out value="${t['plan.cal.today']}"/></a>
    <a class="cal-arrow" href="<c:url value='/roster/weekend'><c:param name='view' value='${view}'/><c:param name='date' value='${cal.prevText}'/><c:param name='shift' value='${shift}'/></c:url>"
       title="<c:out value="${t['plan.cal.prev']}"/>" aria-label="<c:out value="${t['plan.cal.prev']}"/>"><ic:icon name="chevron-left"/></a>
    <a class="cal-arrow" href="<c:url value='/roster/weekend'><c:param name='view' value='${view}'/><c:param name='date' value='${cal.nextText}'/><c:param name='shift' value='${shift}'/></c:url>"
       title="<c:out value="${t['plan.cal.next']}"/>" aria-label="<c:out value="${t['plan.cal.next']}"/>"><ic:icon name="chevron-right"/></a>
    <h1 class="cal-title"><ic:icon name="calendar-check"/>
        <c:choose>
            <c:when test="${view == 'month'}"><c:out value="${ui:datePattern(t, cal.monthText, 'plan.cal.monthTitle')}"/></c:when>
            <c:when test="${view == 'week'}"><c:out value="${ui:datePattern(t, cal.firstText, 'plan.cal.short')}"/> &ndash; <c:out value="${ui:datePattern(t, cal.lastText, 'plan.cal.shortYear')}"/></c:when>
            <c:otherwise><c:out value="${ui:longDate(t, cal.anchorText)}"/>
                <%-- Day view (owner, 2026-12-07): is this day over, the running work date, or ahead? --%>
                <c:set var="theDayTag" value="${cal.weeks[0][0]}"/>
                <span class="day-tag ${theDayTag.past ? 'past' : (theDayTag.current ? 'current' : 'future')}"><c:out value="${t[theDayTag.past ? 'plan.dayTag.past' : (theDayTag.current ? 'plan.dayTag.current' : 'plan.dayTag.future')]}"/></span></c:otherwise>
        </c:choose>
    </h1>
    <div class="cal-tools">
        <form method="get" action="<c:url value='/roster/weekend'/>" data-auto-submit class="cal-shift">
            <input type="hidden" name="view" value="<c:out value='${view}'/>">
            <input type="hidden" name="date" value="<c:out value='${cal.anchorText}'/>">
            <label for="cal-shift" class="visually-hidden"><c:out value="${t['plan.shift']}"/></label>
            <select id="cal-shift" name="shift">
                <option value="all" ${multiShift ? 'selected' : ''}><c:out value="${t['plan.cal.allShifts']}"/></option>
                <c:forEach items="${shifts}" var="s">
                    <option value="<c:out value='${s.code}'/>" ${s.code == shift ? 'selected' : ''}><c:out value="${ui:local(t, s.name)}"/></option>
                </c:forEach>
            </select>
            <noscript><button type="submit" class="button secondary"><c:out value="${t['plan.show']}"/></button></noscript>
        </form>
        <div class="cal-views" role="group" aria-label="<c:out value="${t['plan.cal.viewLabel']}"/>">
            <c:forEach items="${['month', 'week', 'day']}" var="vw">
                <a class="${vw == view ? 'on' : ''}" ${vw == view ? 'aria-current="page"' : ''}
                   href="<c:url value='/roster/weekend'><c:param name='view' value='${vw}'/><c:param name='date' value='${cal.anchorText}'/><c:param name='shift' value='${shift}'/></c:url>"><c:out value="${t['plan.cal.'.concat(vw)]}"/></a>
            </c:forEach>
        </div>
        <c:if test="${user.admin}">
            <a class="button secondary" href="<c:url value='/admin/calendar'/>"><ic:icon name="calendar-days"/><c:out value="${t['nav.calendar']}"/></a>
        </c:if>
    </div>
</div>

<c:choose>
    <%-- Month and week: a grid of days, Sunday first. --%>
    <c:when test="${view != 'day'}">
        <div class="cal-grid ${view}">
            <div class="cal-head">
                <c:forEach items="${cal.weeks[0]}" var="d">
                    <div class="cal-dow">
                        <span><c:out value="${ui:datePattern(t, d.dateText, 'plan.cal.dow')}"/></span>
                        <c:if test="${view == 'week'}">
                            <a class="cal-bignum ${d.today ? 'today' : ''}" href="<c:url value='/roster/weekend'><c:param name='view' value='day'/><c:param name='date' value='${d.dateText}'/><c:param name='shift' value='${shift}'/></c:url>"><c:out value="${d.day}"/></a>
                        </c:if>
                    </div>
                </c:forEach>
            </div>
            <c:forEach items="${cal.weeks}" var="w">
                <div class="cal-week">
                    <c:forEach items="${w}" var="d">
                        <c:url var="dayUrl" value="/roster/weekend"><c:param name="view" value="day"/><c:param name="date" value="${d.dateText}"/><c:param name="shift" value="${shift}"/></c:url>
                        <div class="cal-cell ${d.inMonth ? '' : 'out'}">
                            <c:if test="${view == 'month'}">
                                <a class="cal-num ${d.today ? 'today' : ''}" href="${dayUrl}"
                                   aria-label="<c:out value="${ui:longDate(t, d.dateText)}"/>"><c:out value="${d.day == 1 ? ui:datePattern(t, d.dateText, 'plan.cal.short') : d.day}"/></a>
                            </c:if>
                            <%-- Plant calendar (holiday, shutdown, cancelled production): one tag when every
                                 shift shown is off for the same reason, else one per shift with its sun / moon. --%>
                            <c:choose>
                                <c:when test="${d.allOffAlike}">
                                    <c:set var="o" value="${d.offs[0]}"/>
                                    <span class="cal-holiday" title="<c:out value='${o.reason}'/>"><ic:icon name="calendar-x"/><c:out value="${t['plan.off.'.concat(o.reasonCode)]}"/></span>
                                </c:when>
                                <c:otherwise>
                                    <c:forEach items="${d.offs}" var="o">
                                        <span class="cal-holiday" title="<c:out value='${o.reason}'/>"><ic:icon name="${cal.night[o.shiftCode] ? 'moon' : 'sun'}"/><c:out value="${t['plan.off.'.concat(o.reasonCode)]}"/></span>
                                    </c:forEach>
                                </c:otherwise>
                            </c:choose>
                            <c:forEach items="${d.entries}" var="e">
                                <%-- All shifts shown: a sun (day) or moon (night) before the text; the name is for screen readers and the tooltip. --%>
                                <c:set var="shiftLabel"><c:if test="${multiShift}"><span class="cal-shift-icon" title="<c:out value='${ui:local(t, e.shift.name)}'/>"><ic:icon name="${e.night ? 'moon' : 'sun'}"/><span class="visually-hidden"><c:out value="${ui:local(t, e.shift.name)}"/>: </span></span></c:if></c:set>
                                <c:choose>
                                    <c:when test="${e.normal}">
                                        <a class="cal-chip normal ${d.past ? 'past' : ''}" href="${dayUrl}">${shiftLabel}<c:out value="${t['plan.cal.normal']}"/></a>
                                    </c:when>
                                    <c:when test="${view == 'month'}">
                                        <a class="cal-chip running ${d.past ? 'past' : ''}" href="${dayUrl}" title="<c:out value='${e.summary}'/>">${shiftLabel}<c:out value="${e.summary}"/></a>
                                    </c:when>
                                    <c:otherwise>
                                        <a class="cal-block running ${d.past ? 'past' : ''}" href="${dayUrl}">
                                            <strong>${shiftLabel}<c:out value="${ui:fmt1(t, e.runningCount == 1 ? 'plan.cal.runningOne' : 'plan.cal.runningMany', e.runningCount)}"/></strong>
                                            <c:forEach items="${e.lines}" var="ln"><span><c:out value="${ln}"/></span></c:forEach>
                                        </a>
                                    </c:otherwise>
                                </c:choose>
                            </c:forEach>
                        </div>
                    </c:forEach>
                </div>
            </c:forEach>
        </div>
        <%-- Legend (owner's picture, 2026-12-07): what the colours mean, which shifts make the weekend. --%>
        <section class="cal-legend" aria-label="<c:out value="${t['plan.legend.title']}"/>">
            <div class="cal-legend-row">
                <strong class="cal-legend-head"><c:out value="${t['plan.legend.schedule']}"/></strong>
                <span class="cal-legend-item"><span class="cal-swatch normal"></span><c:out value="${t['plan.legend.most']}"/></span>
                <span class="cal-legend-item"><span class="cal-swatch running"></span><c:out value="${t['plan.legend.listed']}"/></span>
                <span class="cal-legend-item"><span class="cal-swatch none"></span><c:out value="${t['plan.legend.none']}"/></span>
                <span class="cal-legend-item"><span class="cal-swatch past"></span><c:out value="${t['plan.legend.past']}"/></span>
            </div>
            <div class="cal-legend-row">
                <strong class="cal-legend-head"><c:out value="${t['plan.legend.weekend']}"/></strong>
                <c:forEach items="${shifts}" var="s">
                    <c:if test="${not empty cal.night[s.code]}">
                        <span class="cal-legend-item"><ic:icon name="${cal.night[s.code] ? 'moon' : 'sun'}"/><c:out value="${ui:local(t, s.name)}"/> &middot; <c:out value="${t[cal.night[s.code] ? 'plan.legend.nightWeekend' : 'plan.legend.dayWeekend']}"/></span>
                    </c:if>
                </c:forEach>
            </div>
            <p class="hint cal-legend-foot"><c:out value="${t['plan.cal.hint']}"/></p>
        </section>
    </c:when>

    <%-- Day: one card per shift (owner's picture, 2026-12-07). A working day: sun / moon, the shift,
         "All lines run as usual" and a blue "Normal production" pill (blue band); ADMIN can cancel
         production (holiday, shutdown, severe weather, outage, other) for this or both shifts. A day
         off: its tag (Weekend, or the reason), "n of m lines planned to run" (live), search + filter,
         the lines in pages of 10 with Runs boxes, Save; ADMIN can go back to normal production. --%>
    <c:otherwise>
        <c:set var="theDay" value="${cal.weeks[0][0]}"/>
        <c:forEach items="${plans}" var="plan">
            <c:set var="entry" value="${null}"/>
            <c:forEach items="${theDay.entries}" var="e"><c:if test="${e.shiftCode == plan.shift}"><c:set var="entry" value="${e}"/></c:if></c:forEach>
            <c:set var="shiftName"><c:forEach items="${shifts}" var="s"><c:if test="${s.code == plan.shift}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach></c:set>
            <section class="line-card plan-card ${plan.dayOff ? 'off' : 'working'}" id="plan-${plan.shift}">
                <div class="plan-card-head">
                    <span class="plan-shift-icon"><ic:icon name="${plan.night ? 'moon' : 'sun'}"/></span>
                    <h2>${shiftName}</h2>
                    <c:choose>
                        <c:when test="${not plan.dayOff}">
                            <span class="plan-divider" aria-hidden="true"></span>
                            <span class="plan-status">
                                <c:choose>
                                    <c:when test="${empty entry}"><c:out value="${t['plan.cal.noneRunning']}"/></c:when>
                                    <c:when test="${entry.normal}"><c:out value="${t['plan.allRun']}"/></c:when>
                                    <c:otherwise><c:out value="${ui:fmt2(t, 'plan.someRun', entry.runningCount, entry.total)}"/></c:otherwise>
                                </c:choose>
                            </span>
                            <span class="plan-head-end"><span class="plan-pill normal"><c:out value="${t['plan.normalProduction']}"/></span></span>
                        </c:when>
                        <c:otherwise>
                            <c:choose>
                                <c:when test="${not empty plan.off}">
                                    <span class="plan-tag reason"><ic:icon name="calendar-x"/><c:out value="${t['plan.off.'.concat(plan.off.reasonCode)]}"/><c:if test="${not empty plan.off.reason}">: <c:out value="${plan.off.reason}"/></c:if></span>
                                </c:when>
                                <c:otherwise><span class="plan-tag"><c:out value="${t['plan.weekend']}"/></span></c:otherwise>
                            </c:choose>
                            <span class="plan-head-end" data-plan-count="plan-${plan.shift}" data-template="<c:out value="${t['plan.plannedCount']}"/>"><c:out value="${ui:fmt2(t, 'plan.plannedCount', plan.runningCount, fn:length(plan.lines))}"/></span>
                        </c:otherwise>
                    </c:choose>
                </div>

                <c:choose>
                    <%-- A working day. --%>
                    <c:when test="${not plan.dayOff}">
                        <div class="plan-card-foot">
                            <p class="hint"><c:out value="${t['plan.workingDay']}"/></p>
                            <c:if test="${user.admin and not plan.past}">
                                <button type="button" class="button secondary small" data-open-dialog="cancel-${plan.shift}"><ic:icon name="calendar-x"/><c:out value="${t['plan.cancelProduction']}"/></button>
                            </c:if>
                        </div>
                        <c:if test="${user.admin and not plan.past}">
                            <dialog class="popup" id="cancel-${plan.shift}" aria-labelledby="cancel-title-${plan.shift}">
                                <h2 id="cancel-title-${plan.shift}"><c:out value="${t['plan.cancelProduction']}"/></h2>
                                <p class="hint"><c:out value="${ui:longDate(t, plan.dateText)}"/></p>
                                <form method="post" action="<c:url value='/roster/weekend'/>" class="form">
                                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                    <input type="hidden" name="action" value="cancelProduction">
                                    <input type="hidden" name="date" value="<c:out value='${plan.dateText}'/>">
                                    <input type="hidden" name="filter" value="<c:out value='${shift}'/>">
                                    <fieldset class="radio-row plan-reasons">
                                        <legend><c:out value="${t['plan.reason']}"/></legend>
                                        <c:forEach items="${reasons}" var="r">
                                            <label class="check"><input type="radio" name="reasonCode" value="${r}" required> <c:out value="${t['plan.off.'.concat(r)]}"/></label>
                                        </c:forEach>
                                    </fieldset>
                                    <label for="cancel-note-${plan.shift}"><c:out value="${t['plan.offNote']}"/></label>
                                    <input id="cancel-note-${plan.shift}" name="reason" type="text" maxlength="100" placeholder="<c:out value="${t['plan.offNoteHint']}"/>">
                                    <fieldset class="radio-row">
                                        <legend><c:out value="${t['plan.whichShifts']}"/></legend>
                                        <c:forEach items="${shifts}" var="s">
                                            <label class="check"><input type="checkbox" name="shift" value="<c:out value='${s.code}'/>" ${s.code == plan.shift ? 'checked' : ''}> <c:out value="${ui:local(t, s.name)}"/></label>
                                        </c:forEach>
                                    </fieldset>
                                    <p class="notice warn"><ic:icon name="triangle-alert"/><c:out value="${t['plan.cancelHint']}"/></p>
                                    <div class="certify-actions">
                                        <button type="submit" class="button danger"><c:out value="${t['plan.cancelProduction']}"/></button>
                                        <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['plan.keepProduction']}"/></button>
                                    </div>
                                </form>
                            </dialog>
                        </c:if>
                    </c:when>
                    <c:when test="${empty plan.lines}">
                        <p class="hint"><c:out value="${t['plan.noLines']}"/></p>
                    </c:when>
                    <%-- A day off: pick the lines that run. --%>
                    <c:otherwise>
                        <div class="plan-intro">
                            <p><c:out value="${t['plan.selectLines']}"/></p>
                            <c:if test="${user.admin and not plan.past and not empty plan.off}">
                                <form method="post" action="<c:url value='/roster/weekend'/>" class="inline"
                                      data-confirm="<c:out value="${t['plan.restoreConfirm']}"/>">
                                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                    <input type="hidden" name="action" value="restore">
                                    <input type="hidden" name="date" value="<c:out value='${plan.dateText}'/>">
                                    <input type="hidden" name="shift" value="<c:out value='${plan.shift}'/>">
                                    <input type="hidden" name="filter" value="<c:out value='${shift}'/>">
                                    <button type="submit" class="button secondary small"><ic:icon name="rotate-ccw"/><c:out value="${t['plan.restore']}"/></button>
                                </form>
                            </c:if>
                        </div>
                        <form method="post" action="<c:url value='/roster/weekend'/>" class="form plan-form" data-plan-form="plan-${plan.shift}" data-page-size="10">
                            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                            <input type="hidden" name="date" value="<c:out value='${plan.dateText}'/>">
                            <input type="hidden" name="shift" value="<c:out value='${plan.shift}'/>">
                            <input type="hidden" name="filter" value="<c:out value='${shift}'/>">
                            <div class="plan-tools">
                                <label class="plan-search">
                                    <ic:icon name="search"/>
                                    <span class="visually-hidden"><c:out value="${t['plan.searchLines']}"/></span>
                                    <input type="search" data-plan-search placeholder="<c:out value="${t['plan.searchLines']}"/>">
                                </label>
                                <label class="visually-hidden" for="plan-filter-${plan.shift}"><c:out value="${t['hire.show']}"/></label>
                                <select id="plan-filter-${plan.shift}" data-plan-filter>
                                    <option value=""><c:out value="${t['plan.filter.all']}"/></option>
                                    <option value="on"><c:out value="${t['plan.filter.on']}"/></option>
                                    <option value="off"><c:out value="${t['plan.filter.off']}"/></option>
                                </select>
                            </div>
                            <table class="data plan-table">
                                <thead><tr>
                                    <th class="plan-tick"><label class="check"><input type="checkbox" data-plan-all ${plan.past ? 'disabled' : ''}>
                                        <c:out value="${t['plan.runs']}"/></label></th>
                                    <th><c:out value="${t['attendance.line']}"/></th>
                                    <th><c:out value="${t['plan.roster']}"/></th>
                                </tr></thead>
                                <tbody>
                                <c:forEach items="${plan.lines}" var="l">
                                    <tr data-plan-row data-name="<c:out value='${fn:toLowerCase(l.name)}'/>">
                                        <td class="plan-tick"><input type="checkbox" name="run" value="<c:out value='${l.lineId}'/>" data-plan-box
                                                   aria-label="<c:out value='${l.name}'/>" ${l.runs ? 'checked' : ''} ${plan.past ? 'disabled' : ''}></td>
                                        <td><c:out value="${l.name}"/></td>
                                        <td class="plan-roster">
                                            <c:choose>
                                                <c:when test="${empty l.rosterStatus}"><c:out value="${l.runs ? t['plan.startsRunning'] : t['plan.startsPaused']}"/></c:when>
                                                <c:otherwise><c:out value="${t['rosterStatus.'.concat(l.rosterStatus)]}"/></c:otherwise>
                                            </c:choose>
                                        </td>
                                    </tr>
                                </c:forEach>
                                <tr class="plan-empty" data-plan-empty hidden><td colspan="3" class="hint"><c:out value="${t['plan.noMatch']}"/></td></tr>
                                </tbody>
                            </table>
                            <div class="plan-foot">
                                <span class="hint" data-plan-showing data-template="<c:out value="${t['plan.showing']}"/>"><c:out value="${ui:fmt2(t, 'plan.showing', fn:length(plan.lines), fn:length(plan.lines))}"/></span>
                                <div class="plan-foot-buttons">
                                    <button type="button" class="button secondary" data-plan-prev><c:out value="${t['plan.prev']}"/></button>
                                    <button type="button" class="button secondary" data-plan-next><c:out value="${t['plan.next']}"/></button>
                                    <c:choose>
                                        <c:when test="${plan.past}"><span class="hint"><c:out value="${t['plan.pastHint']}"/></span></c:when>
                                        <c:otherwise><button type="submit" class="button"><c:out value="${t['common.save']}"/></button></c:otherwise>
                                    </c:choose>
                                </div>
                            </div>
                        </form>
                    </c:otherwise>
                </c:choose>
            </section>
        </c:forEach>
        <script src="<c:url value='/js/plan-table.js'/>" defer></script>
        <script src="<c:url value='/js/open-dialog.js'/>" defer></script>
        <script src="<c:url value='/js/confirm-submit.js'/>" defer></script>
    </c:otherwise>
</c:choose>
<script src="<c:url value='/js/auto-submit.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
