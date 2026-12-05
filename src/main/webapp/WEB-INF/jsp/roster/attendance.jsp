<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Attendance list (owner, 2026-12-05; no ADP API for now): for the shift running now, the
     people on the rosters of the lines this TL/SV runs (ADMIN: every line), then the shift's
     operators on no roster yet. One tap = present / absent, saved at once (big buttons for
     floor tablets); "Mark all present" per roster. Then manpower is shuffled on the rosters. --%>
<c:set var="pageTitle" value="${t['attendance.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>
<script src="<c:url value='/js/attendance.js'/>" defer></script>

<p><a class="back-link" href="<c:url value='/roster'/>"><ic:icon name="arrow-left"/><c:out value="${t['nav.roster']}"/></a></p>
<h1><c:out value="${t['attendance.title']}"/></h1>

<c:choose>
    <c:when test="${not att.shiftRunning}">
        <p class="notice"><c:out value="${t['attendance.noShift']}"/></p>
    </c:when>
    <c:otherwise>
        <p class="hint"><c:out value="${ui:fmt2(t, 'attendance.intro', ui:local(t, att.moment.shift.name), ui:longDate(t, att.moment.workDateText))}"/></p>

        <div class="att-summary">
            <span class="att-chip"><ic:icon name="user-check"/><c:out value="${ui:fmt2(t, 'attendance.marked', att.marked, att.total)}"/></span>
            <span class="att-chip present"><c:out value="${ui:fmt1(t, 'attendance.presentCount', att.present)}"/></span>
            <c:if test="${att.unplacedPresent > 0}">
                <a class="att-chip free" href="#att-free"><c:out value="${ui:fmt1(t, 'attendance.freePresent', att.unplacedPresent)}"/></a>
            </c:if>
            <span class="search-box att-filter"><ic:icon name="search"/><input type="search" data-att-filter
                    placeholder="<c:out value="${t['attendance.filter']}"/>" aria-label="<c:out value="${t['attendance.filter']}"/>"></span>
        </div>

        <c:if test="${empty att.lines}">
            <p class="notice"><c:out value="${t['attendance.noLines']}"/></p>
        </c:if>

        <c:forEach items="${att.lines}" var="l">
            <section class="att-line" id="att-line-${l.lineId}">
                <div class="att-line-head">
                    <div>
                        <h2><c:out value="${l.lineName}"/></h2>
                        <c:if test="${not empty l.crewNames}"><span class="hint inline"><c:out value="${ui:fmt1(t, 'roster.crewAlso', l.crewNames)}"/></span></c:if>
                    </div>
                    <c:if test="${l.started and not l.notRunning and not empty l.people}">
                        <span class="att-counts">
                            <span class="badge confirmed"><c:out value="${ui:fmt1(t, 'attendance.presentCount', l.presentCount)}"/></span>
                            <c:if test="${l.absentCount > 0}"><span class="badge red"><c:out value="${ui:fmt1(t, 'attendance.absentCount', l.absentCount)}"/></span></c:if>
                            <c:if test="${l.pendingCount > 0}"><span class="badge grey"><c:out value="${ui:fmt1(t, 'attendance.pendingCount', l.pendingCount)}"/></span></c:if>
                        </span>
                    </c:if>
                    <span class="att-line-actions">
                        <c:if test="${l.canMarkAll}">
                            <form method="post" action="<c:url value='/roster/attendance'/>" class="inline">
                                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                <input type="hidden" name="action" value="allPresent">
                                <input type="hidden" name="roster" value="<c:out value='${l.rosterId}'/>">
                                <input type="hidden" name="line" value="<c:out value='${l.lineId}'/>">
                                <button type="submit" class="button"><ic:icon name="check"/><c:out value="${t['attendance.markAll']}"/></button>
                            </form>
                        </c:if>
                        <a class="button secondary" href="<c:url value='/roster/line'><c:param name='line' value='${l.lineId}'/></c:url>"><c:out value="${t['attendance.openRoster']}"/></a>
                    </span>
                </div>
                <c:choose>
                    <c:when test="${not l.started}"><p class="hint"><c:out value="${t['attendance.notStarted']}"/></p></c:when>
                    <c:when test="${l.notRunning}"><p class="hint"><c:out value="${t['attendance.notRunning']}"/></p></c:when>
                    <c:when test="${empty l.people}"><p class="hint"><c:out value="${t['attendance.nobody']}"/></p></c:when>
                    <c:otherwise>
                        <ul class="att-people">
                            <c:forEach items="${l.people}" var="p">
                                <li class="att-person ${p.present ? 'is-present' : p.absent ? 'is-absent' : 'is-pending'}" data-att-name="<c:out value='${p.name}'/>">
                                    <div class="att-who">
                                        <strong><c:out value="${p.name}"/></strong>
                                        <span class="hint inline"><c:out value="${p.sectionsText}"/></span>
                                        <c:if test="${not empty p.clockIn}"><span class="hint inline"><ic:icon name="clock"/><c:out value="${ui:fmt1(t, 'attendance.clockIn', ui:ampm(t, p.clockIn))}"/></span></c:if>
                                    </div>
                                    <span class="att-status">
                                        <c:choose>
                                            <c:when test="${p.present}"><span class="badge confirmed"><ic:icon name="circle-check"/><c:out value="${t['attendance.statusPresent']}"/></span></c:when>
                                            <c:when test="${p.absent}"><span class="badge red"><c:out value="${t['attendance.statusAbsent']}"/></span></c:when>
                                            <c:otherwise><span class="badge grey"><c:out value="${t['attendance.statusPending']}"/></span></c:otherwise>
                                        </c:choose>
                                    </span>
                                    <c:if test="${p.editable}">
                                        <div class="att-tap">
                                            <c:forEach items="${['PRESENT', 'ABSENT']}" var="a">
                                                <c:if test="${(a == 'PRESENT' and not p.present) or (a == 'ABSENT' and not p.absent)}">
                                                    <form method="post" action="<c:url value='/roster/attendance'/>" class="inline">
                                                        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                                        <input type="hidden" name="action" value="mark">
                                                        <input type="hidden" name="assignment" value="<c:out value='${p.assignmentId}'/>">
                                                        <input type="hidden" name="line" value="<c:out value='${l.lineId}'/>">
                                                        <input type="hidden" name="value" value="${a}">
                                                        <button type="submit" class="button ${a == 'ABSENT' ? 'secondary' : ''}"><c:out value="${t['roster.mark.'.concat(a)]}"/></button>
                                                    </form>
                                                </c:if>
                                            </c:forEach>
                                        </div>
                                    </c:if>
                                </li>
                            </c:forEach>
                        </ul>
                    </c:otherwise>
                </c:choose>
            </section>
        </c:forEach>

        <%-- The shift's operators on no roster yet: marked here, the mark goes with them when placed. --%>
        <section class="att-line att-free" id="att-free">
            <div class="att-line-head">
                <div>
                    <h2><c:out value="${ui:fmt1(t, 'attendance.free', fn:length(att.unplaced))}"/></h2>
                    <span class="hint inline"><c:out value="${t['attendance.freeHelp']}"/></span>
                </div>
            </div>
            <c:choose>
                <c:when test="${empty att.unplaced}"><p class="hint"><c:out value="${t['attendance.freeNone']}"/></p></c:when>
                <c:otherwise>
                    <ul class="att-people">
                        <c:forEach items="${att.unplaced}" var="u">
                            <li class="att-person ${u.present ? 'is-present' : u.absent ? 'is-absent' : 'is-pending'}" data-att-name="<c:out value='${u.name}'/>">
                                <div class="att-who">
                                    <strong><c:out value="${u.name}"/></strong>
                                    <c:if test="${not empty u.department}"><span class="hint inline"><c:out value="${u.department}"/></span></c:if>
                                    <c:if test="${not empty u.clockIn}"><span class="hint inline"><ic:icon name="clock"/><c:out value="${ui:fmt1(t, 'attendance.clockIn', ui:ampm(t, u.clockIn))}"/></span></c:if>
                                </div>
                                <span class="att-status">
                                    <c:choose>
                                        <c:when test="${u.present}"><span class="badge confirmed"><ic:icon name="circle-check"/><c:out value="${t['attendance.statusPresentFree']}"/></span></c:when>
                                        <c:when test="${u.absent}"><span class="badge red"><c:out value="${t['attendance.statusAbsent']}"/></span></c:when>
                                        <c:otherwise><span class="badge grey"><c:out value="${t['attendance.statusPending']}"/></span></c:otherwise>
                                    </c:choose>
                                </span>
                                <div class="att-tap">
                                    <c:forEach items="${['PRESENT', 'ABSENT']}" var="a">
                                        <c:if test="${(a == 'PRESENT' and not u.present) or (a == 'ABSENT' and not u.absent)}">
                                            <form method="post" action="<c:url value='/roster/attendance'/>" class="inline">
                                                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                                <input type="hidden" name="action" value="markFree">
                                                <input type="hidden" name="employee" value="<c:out value='${u.employeeId}'/>">
                                                <input type="hidden" name="value" value="${a}">
                                                <button type="submit" class="button ${a == 'ABSENT' ? 'secondary' : ''}"><c:out value="${t['roster.mark.'.concat(a)]}"/></button>
                                            </form>
                                        </c:if>
                                    </c:forEach>
                                </div>
                            </li>
                        </c:forEach>
                    </ul>
                </c:otherwise>
            </c:choose>
        </section>
        <p class="hint att-nomatch" data-att-nomatch hidden><c:out value="${t['attendance.noMatch']}"/></p>
    </c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
