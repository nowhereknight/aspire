<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Lunch cover planner for one line and one break window (TL/SV of the receiving line).
       1. Which lines lend people: lines that stop during the break, with how many are present.
       2. Suggestions: one person per place (critical sections first), certified U/O first,
          then L ("with supervision"), most recent experience on that section first.
       3. Accept the ticked ones: the line runs during the break with those people. --%>
<c:set var="pageTitle" value="${t['cover.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>
<c:set var="r" value="${plan.roster}"/>

<p><a class="back-link" href="<c:url value='${back}'/>#breaks"><ic:icon name="arrow-left"/><c:out value="${r.line.name}"/> &middot; <c:out value="${r.dateText}"/></a></p>
<h1><ic:icon name="users"/><c:out value="${t['cover.title']}"/>: <c:out value="${r.line.name}"/></h1>
<p class="lead">
    <strong><c:out value="${ui:local(t, plan.window.name)}"/></strong>
    <c:out value="${ui:ampm(t, plan.window.startTime)}"/>&ndash;<c:out value="${ui:ampm(t, plan.window.endTime)}"/> &middot; <c:out value="${r.dateText}"/>
    &middot;
    <c:choose>
        <c:when test="${plan.running}"><span class="badge blue"><c:out value="${t['cover.lineRuns']}"/></span></c:when>
        <c:otherwise><span class="badge grey"><c:out value="${t['roster.breakStops']}"/></span></c:otherwise>
    </c:choose>
</p>
<p class="hint"><c:out value="${t['cover.intro']}"/></p>

<%-- ---------- 1. lending lines ---------- --%>
<h2><c:out value="${t['cover.lenders']}"/></h2>
<c:choose>
    <c:when test="${empty plan.lenders}">
        <p class="notice"><c:out value="${t['cover.noLenders']}"/></p>
    </c:when>
    <c:otherwise>
        <form method="get" action="<c:url value='/roster/cover'/>" class="form">
            <input type="hidden" name="roster" value="<c:out value='${r.day.rosterId}'/>">
            <input type="hidden" name="break" value="<c:out value='${plan.window.breakId}'/>">
            <input type="hidden" name="chosen" value="Y">
            <c:forEach items="${plan.lenders}" var="l">
                <label class="check"><input type="checkbox" name="lend" value="<c:out value='${l.rosterId}'/>" ${l.chosen ? 'checked' : ''}>
                    <c:out value="${l.lineName}"/> &middot; <c:out value="${ui:fmt1(t, 'cover.present', l.present)}"/>
                    <c:if test="${l.chosen and l.used > 0}">&middot; <strong><c:out value="${ui:fmt1(t, 'cover.used', l.used)}"/></strong></c:if>
                </label>
            </c:forEach>
            <button type="submit" class="button secondary"><c:out value="${t['cover.suggest']}"/></button>
        </form>
    </c:otherwise>
</c:choose>

<%-- ---------- 2. suggestions ---------- --%>
<h2><c:out value="${t['cover.suggestions']}"/></h2>
<c:choose>
    <c:when test="${empty plan.suggestions}">
        <p class="notice"><c:out value="${t['cover.nothingToFill']}"/></p>
    </c:when>
    <c:otherwise>
        <p><c:out value="${ui:fmt2(t, 'cover.filled', plan.filled, fn:length(plan.suggestions))}"/></p>
        <form method="post" action="<c:url value='/roster/cover'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="roster" value="<c:out value='${r.day.rosterId}'/>">
            <input type="hidden" name="break" value="<c:out value='${plan.window.breakId}'/>">
            <div class="table-wrap">
            <table class="data">
                <thead>
                <tr>
                    <th><c:out value="${t['certs.section']}"/></th>
                    <th><c:out value="${t['cover.person']}"/></th>
                    <th><c:out value="${t['cover.fromLine']}"/></th>
                    <th><c:out value="${t['certs.level']}"/></th>
                    <th><c:out value="${t['cover.experience']}"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${plan.suggestions}" var="s">
                    <tr class="${empty s.employeeId ? 'unfilled' : ''}">
                        <td><c:out value="${s.section.name}"/>
                            <c:if test="${not empty s.section.stationNames}"><span class="stations">(<c:out value="${s.section.stationNames}"/>)</span></c:if>
                            <c:if test="${s.sectionLineName != r.line.name}"><br><span class="hint inline"><c:out value="${s.sectionLineName}"/></span></c:if>
                            <c:if test="${s.critical}"> <span class="badge critical"><c:out value="${t['structure.critical']}"/></span></c:if></td>
                        <c:choose>
                            <c:when test="${empty s.employeeId}">
                                <td colspan="4"><span class="badge red"><c:out value="${t['cover.nobody']}"/></span></td>
                            </c:when>
                            <c:otherwise>
                                <td><label class="check"><input type="checkbox" name="pick" value="${s.section.sectionId}:${s.employeeId}" checked>
                                    <c:out value="${s.associateId}"/> &middot; <c:out value="${s.name}"/></label></td>
                                <td><c:out value="${s.fromLine}"/></td>
                                <td><c:choose>
                                    <c:when test="${s.needsSupervision}"><span class="badge">L &middot; <c:out value="${t['roster.needsSupervision']}"/></span></c:when>
                                    <c:otherwise><span class="badge green"><c:out value="${s.levelCode}"/></span></c:otherwise>
                                </c:choose></td>
                                <td><c:out value="${empty s.lastDay ? t['cover.never'] : ui:fmt2(t, 'cover.daysLast', s.days, s.lastDay)}"/></td>
                            </c:otherwise>
                        </c:choose>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
            </div>
            <p class="hint"><c:out value="${t['cover.acceptHint']}"/></p>
            <button type="submit" class="button"><c:out value="${t['cover.accept']}"/></button>
        </form>
    </c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
