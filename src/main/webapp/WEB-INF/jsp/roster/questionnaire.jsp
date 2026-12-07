<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One end-of-shift questionnaire for a new employee on one section.
       FIRST    : how did they do (4 items: good / OK / needs work), ILUO grade, comment.
       FOLLOWUP : the same 4 items; current level; move up to the next level, or stay? comment.
     A grade or "move up" is recorded as an assessment waiting for the SV's approval
     (for the whole section: no per-station checks).
     Owner's picture (2026-12-07): one white card "Section Certification Form" (clipboard in a light
     square), a blue person card (name, section, stations; the kind of questionnaire as a grey pill),
     the info lines, then "How does this person perform on this job?" under a rule. --%>
<c:set var="pageTitle" value="${t['certForm.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>
<c:set var="shiftName" value="${day.shiftCode}"/>
<c:forEach items="${shifts}" var="s"><c:if test="${s.code == day.shiftCode}"><c:set var="shiftName" value="${ui:local(t, s.name)}"/></c:if></c:forEach>

<p><a class="plain-back" href="<c:url value='${back}'/>"><ic:icon name="arrow-left"/><c:out value="${t['eval.title']}"/></a></p>

<section class="cert-form cert-form-page">
    <h1 class="cf-title"><span class="cf-title-icon"><ic:icon name="clipboard-check"/></span><c:out value="${t['certForm.title']}"/></h1>
    <c:set var="cfName" value="${q.name}"/>
    <c:set var="cfSection" value="${q.section.name}"/>
    <c:set var="cfStations" value="${q.section.stationNames}"/>
    <c:set var="cfMeta" value="${q.associateId} · ${ui:datePattern(t, day.workDateText, 'plan.cal.shortYear')} · ${shiftName}"/>
    <c:set var="cfPill" value="${q.first ? t['eval.kind.FIRST'] : ui:fmt1(t, 'eval.kind.FOLLOWUP', q.currentLevel)}"/>
    <c:set var="cfInfo1" value="${q.first ? t['certForm.qFirst'] : t['certForm.qFollow']}"/>
    <c:set var="cfInfo2" value="${empty q.pendingLevel ? t['certForm.qApproval'] : ui:fmt1(t, 'eval.pendingNote', q.pendingLevel)}"/>
    <%@ include file="/WEB-INF/jspf/cert-form-head.jspf" %>

    <c:choose>
        <c:when test="${q.answered}">
            <p class="notice"><c:out value="${t['eval.alreadyAnswered']}"/></p>
        </c:when>
        <c:otherwise>
            <form method="post" action="<c:url value='/roster/questionnaire'/>" class="form">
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

                <div class="certify-actions end">
                    <button type="submit" class="button"><ic:icon name="clipboard-check"/><c:out value="${t['eval.save']}"/></button>
                    <a class="button slate" href="<c:url value='${back}'/>"><ic:icon name="door-exit"/><c:out value="${t['common.cancel']}"/></a>
                </div>
            </form>
        </c:otherwise>
    </c:choose>
</section>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
