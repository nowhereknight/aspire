<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- "Move crew" on a shared-crew roster (owner, 2026-12-03): the crew mostly moves together
     and each person usually goes to the same section there. ASPIRE lists everyone on the
     other lines at that time with a suggested section on the target line (where they worked
     there before); untick anyone who stays, change a section if needed, Save once. --%>
<%-- Before the roster is confirmed it only chooses where the crew STARTS ("Start on X", at
     the shift start); after confirming, that crew moves between the lines (owner, 2026-12-03). --%>
<c:set var="titleKey" value="${move.starting ? 'crew.startTitle' : 'crew.title'}"/>
<c:set var="pageTitle" value="${ui:fmt1(t, titleKey, move.target.name)}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>
<c:set var="r" value="${move.roster}"/>

<p><a class="back-link" href="<c:url value='${back}'/>"><ic:icon name="arrow-left"/><c:out value="${r.line.name}"/> &middot; <c:out value="${r.dateText}"/></a></p>
<h1><ic:icon name="users"/><c:out value="${ui:fmt1(t, titleKey, move.target.name)}"/></h1>
<p class="hint"><c:out value="${move.starting ? t['crew.startIntro'] : t['crew.intro']}"/></p>
<c:if test="${not empty timeProblem}"><p class="error" role="alert"><c:out value="${ui:msg(t, timeProblem)}"/></p></c:if>

<%-- The time: changing it shows who is on the other lines at that time. --%>
<c:if test="${not move.starting}">
<form method="get" action="<c:url value='/roster/crew'/>" class="form inline-form">
    <input type="hidden" name="roster" value="<c:out value='${r.day.rosterId}'/>">
    <input type="hidden" name="to" value="<c:out value='${move.target.lineId}'/>">
    <label for="crew-at"><c:out value="${t['crew.at']}"/></label>
    <input id="crew-at" name="at" type="time" required value="<c:out value='${move.atText}'/>">
    <button type="submit" class="button secondary small"><c:out value="${t['crew.showAt']}"/></button>
</form>
</c:if>

<c:choose>
    <c:when test="${empty move.rows}">
        <p class="notice"><c:out value="${ui:fmt1(t, 'crew.nobody', ui:ampm(t, move.atText))}"/></p>
    </c:when>
    <c:when test="${empty move.targetSections}">
        <p class="notice"><c:out value="${t['crew.noSections']}"/></p>
    </c:when>
    <c:otherwise>
        <form method="post" action="<c:url value='/roster/crew'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="roster" value="<c:out value='${r.day.rosterId}'/>">
            <input type="hidden" name="to" value="<c:out value='${move.target.lineId}'/>">
            <input type="hidden" name="at" value="<c:out value='${move.atText}'/>">
            <p><strong><c:out value="${ui:fmt2(t, 'crew.from', ui:ampm(t, move.atText), fn:length(move.rows))}"/></strong></p>
            <div class="table-wrap">
            <table class="data">
                <thead>
                <tr>
                    <th><c:out value="${t['cover.person']}"/></th>
                    <th><c:out value="${t['crew.now']}"/></th>
                    <th><c:out value="${ui:fmt1(t, 'crew.goesTo', move.target.name)}"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${move.rows}" var="row">
                    <c:set var="aid" value="${row.entry.assignmentId}"/>
                    <tr>
                        <td><label class="check"><input type="checkbox" name="move" value="${aid}" checked>
                            <c:out value="${row.entry.associateId}"/> &middot; <c:out value="${row.entry.name}"/></label>
                            <c:if test="${row.entry.absent}"><br><span class="hint inline"><c:out value="${row.entry.notMarked ? t['attendance.NOT_MARKED'] : t['attendance.ABSENT']}"/></span></c:if></td>
                        <td><c:out value="${row.fromSection}"/><br><span class="hint inline"><c:out value="${row.fromLine}"/></span></td>
                        <td>
                            <select name="section_${aid}" aria-label="<c:out value="${ui:fmt1(t, 'crew.goesTo', move.target.name)}"/>">
                                <c:forEach items="${move.targetSections}" var="s">
                                    <option value="${s.section.sectionId}" ${s.section.sectionId == row.suggestedSectionId ? 'selected' : ''}>
                                        <c:if test="${s.subline}"><c:out value="${s.lineName}"/>: </c:if><c:out value="${s.section.name}"/><c:if test="${not empty s.section.stationNames}"> (<c:out value="${s.section.stationNames}"/>)</c:if>
                                    </option>
                                </c:forEach>
                            </select>
                            <c:if test="${row.fromHistory}"><br><span class="hint inline"><c:out value="${t['crew.workedThere']}"/></span></c:if>
                        </td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
            </div>
            <p class="hint"><c:out value="${t['crew.saveHint']}"/></p>
            <button type="submit" class="button"><c:out value="${ui:fmt1(t, move.starting ? 'crew.startSave' : 'crew.save', move.target.name)}"/></button>
        </form>
    </c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
