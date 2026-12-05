<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One end-of-shift questionnaire for a new employee on one section.
       FIRST    : how did they do (4 items: good / OK / needs work), ILUO grade, comment.
       FOLLOWUP : the same 4 items; current level; move up to the next level, or stay? comment.
     A grade or "move up" is recorded as an assessment waiting for the SV's approval
     (for the whole section: no per-station checks). --%>
<c:set var="pageTitle" value="${t['eval.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='${back}'/>"><ic:icon name="arrow-left"/><c:out value="${t['eval.title']}"/></a></p>
<h1><c:out value="${q.associateId}"/> &middot; <c:out value="${q.name}"/></h1>
<dl class="facts">
    <dt><c:out value="${t['certs.section']}"/></dt>
    <dd><c:out value="${q.section.name}"/><c:if test="${not empty q.section.stationNames}"> <span class="stations">(<c:out value="${q.section.stationNames}"/>)</span></c:if></dd>
    <dt><c:out value="${t['roster.date']}"/></dt><dd><c:out value="${day.workDateText}"/> &middot; <c:out value="${day.shiftCode}"/></dd>
    <c:if test="${not q.first}">
        <dt><c:out value="${t['eval.currentLevel']}"/></dt><dd><strong><c:out value="${q.currentLevel}"/></strong></dd>
    </c:if>
    <c:if test="${not empty q.pendingLevel}">
        <dt><c:out value="${t['certStatus.PENDING']}"/></dt><dd><c:out value="${ui:fmt1(t, 'eval.pendingNote', q.pendingLevel)}"/></dd>
    </c:if>
</dl>

<c:choose>
    <c:when test="${q.answered}">
        <p class="notice"><c:out value="${t['eval.alreadyAnswered']}"/></p>
    </c:when>
    <c:otherwise>
        <form method="post" action="<c:url value='/roster/questionnaire'/>" class="form narrow">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="roster" value="<c:out value='${q.rosterId}'/>">
            <input type="hidden" name="employee" value="<c:out value='${q.employeeId}'/>">
            <input type="hidden" name="section" value="<c:out value='${q.section.sectionId}'/>">
            <input type="hidden" name="kind" value="<c:out value='${q.kind}'/>">

            <%-- Both kinds rate the four items (owner, 2026-11-30). --%>
            <%@ include file="/WEB-INF/jspf/rating-fields.jspf" %>

            <c:choose>
                <%-- ---------- first time on this section ---------- --%>
                <c:when test="${q.first}">
                    <fieldset>
                        <legend><c:out value="${t['eval.grade']}"/></legend>
                        <c:forEach items="${levels}" var="l">
                            <label class="check"><input type="radio" name="level" value="<c:out value='${l.code}'/>" required>
                                <strong><c:out value="${l.code}"/></strong>&nbsp;&middot;&nbsp;<c:out value="${ui:local(t, l.name)}"/></label>
                        </c:forEach>
                        <c:if test="${not empty q.pendingLevel}"><p class="hint"><c:out value="${t['eval.gradeNoAssessment']}"/></p></c:if>
                    </fieldset>
                </c:when>
                <%-- ---------- later shifts: move up or stay ---------- --%>
                <c:otherwise>
                    <fieldset>
                        <legend><c:out value="${t['eval.decideTitle']}"/></legend>
                        <c:if test="${not empty q.nextLevel}">
                            <label class="check"><input type="radio" name="decision" value="MOVE_UP" required ${empty q.pendingLevel ? '' : 'disabled'}>
                                <c:out value="${ui:fmt2(t, 'eval.moveUp', q.currentLevel, q.nextLevel)}"/></label>
                        </c:if>
                        <label class="check"><input type="radio" name="decision" value="STAY" required>
                            <c:out value="${ui:fmt1(t, 'eval.stay', q.currentLevel)}"/></label>
                    </fieldset>
                </c:otherwise>
            </c:choose>

            <label for="comment"><c:out value="${t['eval.comment']}"/></label>
            <textarea id="comment" name="comment" maxlength="1000"></textarea>

            <button type="submit" class="button"><c:out value="${t['eval.save']}"/></button>
        </form>
    </c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
