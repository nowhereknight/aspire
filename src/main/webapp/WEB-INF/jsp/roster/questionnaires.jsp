<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- End-of-shift questionnaires of one roster: each new employee on each section they
     worked (hired recently and not yet U/O there). Answered or still open.
     Owner's picture (2026-12-07): "Back to roster", title with icon, "Line · date · shift";
     a white "Questionnaires" card with "n of m answered" on the right and a table Team member
     (name, ID under) | Section (stations under) | Questionnaire | Status (To answer = amber pill)
     | blue "Answer questionnaire ->"; then an info box "When a questionnaire is needed". --%>
<c:set var="pageTitle" value="${t['eval.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>
<c:set var="shiftName" value="${v.shift}"/>
<c:forEach items="${shifts}" var="s"><c:if test="${s.code == v.shift}"><c:set var="shiftName" value="${ui:local(t, s.name)}"/></c:if></c:forEach>

<p><a class="plain-back" href="<c:url value='${back}'/>"><ic:icon name="arrow-left"/><c:out value="${t['eval.backToRoster']}"/></a></p>
<h1><ic:icon name="clipboard-check"/><c:out value="${t['eval.title']}"/></h1>
<p class="lead"><c:out value="${v.line.name}"/> &middot; <c:out value="${ui:datePattern(t, v.dateText, 'plan.cal.shortYear')}"/> &middot; <c:out value="${shiftName}"/></p>

<section class="area-card eval-card">
    <div class="card-title-row">
        <h2><c:out value="${t['eval.cardTitle']}"/></h2>
        <c:if test="${not empty list}">
            <span class="card-count"><c:out value="${ui:fmt2(t, 'eval.answeredCount', v.questionnaires - v.questionnairesOpen, v.questionnaires)}"/></span>
        </c:if>
    </div>
    <c:choose>
        <c:when test="${empty list}">
            <p class="notice"><c:out value="${t['eval.none']}"/></p>
        </c:when>
        <c:otherwise>
            <div class="table-wrap">
            <table class="data eval-table">
                <thead>
                <tr>
                    <th><c:out value="${t['eval.col.member']}"/></th>
                    <th><c:out value="${t['certs.section']}"/></th>
                    <th><c:out value="${t['eval.type']}"/></th>
                    <th><c:out value="${t['common.status']}"/></th>
                    <th><span class="visually-hidden"><c:out value="${t['eval.answerLong']}"/></span></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${list}" var="q">
                    <tr>
                        <td><strong class="eval-name"><c:out value="${q.name}"/></strong>
                            <span class="hint eval-sub"><c:out value="${q.associateId}"/></span></td>
                        <td><strong class="eval-name"><c:out value="${q.section.name}"/></strong>
                            <c:if test="${not empty q.section.stationNames}"><span class="hint eval-sub"><c:out value="${q.section.stationNames}"/></span></c:if></td>
                        <td><c:out value="${q.first ? t['eval.kind.FIRST'] : ui:fmt1(t, 'eval.kind.FOLLOWUP', q.currentLevel)}"/></td>
                        <td>
                            <c:choose>
                                <c:when test="${not q.answered}"><span class="badge eval-open"><c:out value="${t['eval.open']}"/></span></c:when>
                                <c:when test="${q.first}"><span class="badge green"><c:out value="${ui:fmt1(t, 'eval.graded', q.answeredLevel)}"/></span></c:when>
                                <c:when test="${q.decision == 'MOVE_UP'}"><span class="badge green"><c:out value="${ui:fmt1(t, 'eval.movedUp', q.answeredLevel)}"/></span></c:when>
                                <c:otherwise><span class="badge grey"><c:out value="${ui:fmt1(t, 'eval.stayed', q.answeredLevel)}"/></span></c:otherwise>
                            </c:choose>
                        </td>
                        <td class="right">
                            <c:if test="${not q.answered and v.canEdit and (user.tl or user.sv)}">
                                <a class="button eval-answer" href="<c:url value='/roster/questionnaire'><c:param name='roster' value='${q.rosterId}'/><c:param name='employee' value='${q.employeeId}'/><c:param name='section' value='${q.section.sectionId}'/></c:url>"><c:out value="${t['eval.answerLong']}"/><ic:icon name="arrow-right"/></a>
                            </c:if>
                        </td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
            </div>
        </c:otherwise>
    </c:choose>
</section>

<div class="info-box eval-info"><ic:icon name="info"/><div><strong><c:out value="${t['eval.whenTitle']}"/></strong>
    <p><c:out value="${t['eval.when1']}"/></p><p><c:out value="${t['eval.when2']}"/></p></div></div>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
