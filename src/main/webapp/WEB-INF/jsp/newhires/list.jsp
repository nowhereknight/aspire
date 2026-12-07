<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- New hires (owner, 2026-12-05): people hired in the last 90 days, their 30 / 60 / 90-day
     follow-ups and whether they had their initial training. TL / SV: their shift; Training
     Manager, HR, ADMIN: everyone. --%>
<c:set var="pageTitle" value="${t['hire.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="page-head">
    <h1><ic:icon name="user-plus"/><c:out value="${t['hire.title']}"/></h1>
    <div class="page-head-actions">
        <%-- Report (owner, 2026-12-07): the people shown, in the order shown, printable / save as PDF. --%>
        <a class="button secondary" href="<c:url value='/newhires/report'><c:param name='q' value='${q}'/><c:param name='shift' value='${shift}'/><c:param name='show' value='${show}'/><c:param name='sort' value='${sort}'/><c:param name='dir' value='${asc ? "asc" : "desc"}'/></c:url>"><ic:icon name="printer"/><c:out value="${t['hire.report']}"/></a>
        <a class="button ${canRecord ? 'secondary' : ''}" href="<c:url value='/newhires/trainings'/>"><ic:icon name="graduation-cap"/><c:out value="${t['hire.sessions']}"/></a>
        <c:if test="${canRecord}">
            <a class="button" href="<c:url value='/newhires/trainings'><c:param name='new' value='1'/></c:url>">+ <c:out value="${t['hire.newSession']}"/></a>
        </c:if>
    </div>
</div>
<p class="lead"><c:out value="${t['hire.intro']}"/></p>
<c:if test="${dueCount > 0}">
    <p class="notice warn"><ic:icon name="triangle-alert"/><c:out value="${ui:fmt1(t, 'hire.dueCount', dueCount)}"/></p>
</c:if>

<%-- Graphs of the people shown (owner, 2026-12-07): folded section, OPEN at first (owner, 2026-12-07),
     opened / closed by a tap, remembered in the browser tab (js/details-remember.js). Same graphs as the report. --%>
<c:if test="${not empty rows}">
    <details class="hire-graphs-fold" open data-remember="newhires-graphs">
        <summary><ic:icon name="chart-column"/><c:out value="${t['hire.graph.heading']}"/>
            <span class="fold-hint"><c:out value="${ui:fmt1(t, 'hire.reportCount', fn:length(rows))}"/></span>
            <span class="fold-chevron"><ic:icon name="chevron-down"/></span></summary>
        <c:set var="graphsInFold" value="${true}"/>
        <%@ include file="/WEB-INF/jspf/hire-report-graphs.jspf" %>
    </details>
    <script src="<c:url value='/js/details-remember.js'/>" defer></script>
</c:if>

<section class="line-card">
    <form method="get" action="<c:url value='/newhires'/>" class="form filters approvals-filters" data-auto-submit>
        <div>
            <label for="f-q"><c:out value="${t['common.search']}"/></label>
            <input id="f-q" name="q" type="search" value="<c:out value='${q}'/>" placeholder="<c:out value="${t['hire.searchHint']}"/>">
        </div>
        <div>
            <label for="f-shift"><c:out value="${t['plan.shift']}"/></label>
            <select id="f-shift" name="shift">
                <option value=""><c:out value="${t['plan.cal.allShifts']}"/></option>
                <c:forEach items="${shifts}" var="s">
                    <option value="<c:out value='${s.code}'/>" ${s.code == shift ? 'selected' : ''}><c:out value="${ui:local(t, s.name)}"/></option>
                </c:forEach>
                <option value="none" ${shift == 'none' ? 'selected' : ''}><c:out value="${t['hire.noShift']}"/></option>
            </select>
        </div>
        <div>
            <label for="f-show"><c:out value="${t['hire.show']}"/></label>
            <select id="f-show" name="show">
                <option value=""><c:out value="${t['hire.show.all']}"/></option>
                <option value="due" ${show == 'due' ? 'selected' : ''}><c:out value="${t['hire.show.due']}"/></option>
                <option value="notrained" ${show == 'notrained' ? 'selected' : ''}><c:out value="${t['hire.show.notrained']}"/></option>
            </select>
        </div>
        <input type="hidden" name="sort" value="<c:out value='${sort}'/>">
        <input type="hidden" name="dir" value="${asc ? 'asc' : 'desc'}">
        <button type="submit" class="button"><c:out value="${t['structure.apply']}"/></button>
        <c:if test="${not empty q or not empty shift or not empty show}">
            <a class="button secondary" href="<c:url value='/newhires'/>"><c:out value="${t['approvals.clear']}"/></a>
        </c:if>
    </form>
    <script src="<c:url value='/js/auto-submit.js'/>" defer></script>

    <c:choose>
        <c:when test="${empty rows}"><p class="hint"><c:out value="${t['hire.none']}"/></p></c:when>
        <c:otherwise>
            <table class="data">
                <thead><tr>
                    <%-- Sortable headings (owner, 2026-12-07): tap again to reverse. Follow-up columns put the
                         most urgent first (overdue, due, upcoming, done). --%>
                    <c:forEach items="${['name:warning.employee', 'hired:hire.hired', 'shift:plan.shift', 'f30:hire.followup.30', 'f60:hire.followup.60', 'f90:hire.followup.90', 'training:hire.initialTraining']}" var="col">
                        <c:set var="key" value="${fn:substringBefore(col, ':')}"/>
                        <c:set var="nextDir" value="${sort == key ? (asc ? 'desc' : 'asc') : (key == 'hired' ? 'desc' : 'asc')}"/>
                        <th aria-sort="${sort == key ? (asc ? 'ascending' : 'descending') : 'none'}">
                            <a class="sort-link" href="<c:url value='/newhires'><c:param name='q' value='${q}'/><c:param name='shift' value='${shift}'/><c:param name='show' value='${show}'/><c:param name='sort' value='${key}'/><c:param name='dir' value='${nextDir}'/></c:url>"><c:out value="${t[fn:substringAfter(col, ':')]}"/></a>
                        </th>
                    </c:forEach>
                    <th></th>
                </tr></thead>
                <tbody>
                <c:forEach items="${rows}" var="h">
                    <tr>
                        <td><c:out value="${h.name}"/> <span class="hint inline"><c:out value="${h.associateId}"/></span>
                            <c:if test="${not empty h.department}"><br><span class="hint inline"><c:out value="${h.department}"/></span></c:if></td>
                        <td class="nowrap"><c:out value="${h.hireDateText}"/><br><span class="hint inline"><c:out value="${ui:fmt1(t, 'hire.daysAgo', h.daysSince)}"/></span></td>
                        <td><c:forEach items="${shifts}" var="s"><c:if test="${s.code == h.shiftCode}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach>
                            <c:if test="${empty h.shiftCode}"><span class="hint inline">-</span></c:if></td>
                        <c:forEach items="${h.followups}" var="f">
                            <td><%@ include file="/WEB-INF/jspf/hire-followup-state.jspf" %></td>
                        </c:forEach>
                        <td>
                            <c:choose>
                                <c:when test="${h.sessions > 0}"><span class="badge green"><ic:icon name="check"/><c:out value="${ui:fmt1(t, 'hire.sessionCount', h.sessions)}"/></span></c:when>
                                <c:otherwise><span class="badge pending-approval"><c:out value="${t['hire.noTraining']}"/></span></c:otherwise>
                            </c:choose>
                        </td>
                        <td><a class="button small" href="<c:url value='/newhires/hire'><c:param name='id' value='${h.employeeId}'/></c:url>"><c:out value="${t['warning.open']}"/></a></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>
</section>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
