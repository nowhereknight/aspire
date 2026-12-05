<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- End-of-shift questionnaires of one roster: each new employee on each section they
     worked (hired recently and not yet U/O there). Answered or still open; the roster
     cannot be confirmed while any is open. --%>
<c:set var="pageTitle" value="${t['eval.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='${back}'/>"><ic:icon name="arrow-left"/><c:out value="${v.line.name}"/> &middot; <c:out value="${v.dateText}"/></a></p>
<h1><c:out value="${t['eval.title']}"/></h1>
<p class="lead"><c:out value="${v.line.name}"/> &middot; <c:out value="${v.dateText}"/> &middot; <c:out value="${v.shift}"/></p>
<p class="hint"><c:out value="${t['eval.intro']}"/></p>

<c:choose>
    <c:when test="${empty list}">
        <p class="notice"><c:out value="${t['eval.none']}"/></p>
    </c:when>
    <c:otherwise>
        <p><c:out value="${ui:fmt2(t, 'eval.answeredOf', v.questionnaires - v.questionnairesOpen, v.questionnaires)}"/></p>
        <div class="table-wrap">
        <table class="data">
            <thead>
            <tr>
                <th><c:out value="${t['certs.worker']}"/></th>
                <th><c:out value="${t['certs.section']}"/></th>
                <th><c:out value="${t['eval.type']}"/></th>
                <th><c:out value="${t['common.status']}"/></th>
                <th></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${list}" var="q">
                <tr>
                    <td><c:out value="${q.associateId}"/> &middot; <c:out value="${q.name}"/></td>
                    <td><c:out value="${q.section.name}"/><c:if test="${not empty q.section.stationNames}"> <span class="stations">(<c:out value="${q.section.stationNames}"/>)</span></c:if></td>
                    <td><c:out value="${q.first ? t['eval.kind.FIRST'] : ui:fmt1(t, 'eval.kind.FOLLOWUP', q.currentLevel)}"/></td>
                    <td>
                        <c:choose>
                            <c:when test="${not q.answered}"><span class="badge"><c:out value="${t['eval.open']}"/></span></c:when>
                            <c:when test="${q.first}"><span class="badge green"><c:out value="${ui:fmt1(t, 'eval.graded', q.answeredLevel)}"/></span></c:when>
                            <c:when test="${q.decision == 'MOVE_UP'}"><span class="badge green"><c:out value="${ui:fmt1(t, 'eval.movedUp', q.answeredLevel)}"/></span></c:when>
                            <c:otherwise><span class="badge grey"><c:out value="${ui:fmt1(t, 'eval.stayed', q.answeredLevel)}"/></span></c:otherwise>
                        </c:choose>
                    </td>
                    <td>
                        <c:if test="${not q.answered and v.canEdit and (user.tl or user.sv)}">
                            <a class="button small" href="<c:url value='/roster/questionnaire'><c:param name='roster' value='${q.rosterId}'/><c:param name='employee' value='${q.employeeId}'/><c:param name='section' value='${q.section.sectionId}'/></c:url>"><c:out value="${t['eval.answer']}"/></a>
                        </c:if>
                    </td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        </div>
    </c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
