<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Record an assessment, step 2: the four ratings, level (I, L, U, O) and a note, for the whole section
     (its stations are listed after its name; no per-station checks).
     Saved as PENDING until an SV of the worker's line and shift approves it. --%>
<c:set var="pageTitle" value="${t['certs.recordAssessment']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<c:choose>
    <%-- Started from the roster pop-up: back to the roster (owner, 2026-11-30). --%>
    <c:when test="${not empty back}"><c:url var="backUrl" value="${back}"/><p><a class="back-link" href="<c:out value='${backUrl}'/>"><ic:icon name="arrow-left"/><c:out value="${t['nav.roster']}"/></a></p></c:when>
    <c:otherwise><p><a class="back-link" href="<c:url value='/certs/assess'><c:param name='employee' value='${worker.employeeId}'/></c:url>"><ic:icon name="arrow-left"/><c:out value="${t['certs.otherSection']}"/></a></p></c:otherwise>
</c:choose>
<h1><ic:icon name="clipboard-pen"/><c:out value="${t['certs.recordAssessment']}"/></h1>
<dl class="facts">
    <dt><c:out value="${t['certs.worker']}"/></dt><dd><c:out value="${worker.associateId}"/> &middot; <c:out value="${worker.lastName}"/>, <c:out value="${worker.firstName}"/></dd>
    <dt><c:out value="${t['structure.col.name']}"/></dt><dd><c:out value="${line.name}"/></dd>
    <dt><c:out value="${t['certs.section']}"/></dt><dd><c:out value="${section.name}"/><c:if test="${not empty section.stationNames}"> <span class="stations">(<c:out value="${section.stationNames}"/>)</span></c:if></dd>
</dl>

<form method="post" action="<c:url value='/certs/assess'/>" class="form narrow">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <input type="hidden" name="employee" value="<c:out value='${worker.employeeId}'/>">
    <input type="hidden" name="section" value="<c:out value='${section.sectionId}'/>">
    <c:if test="${not empty back}"><input type="hidden" name="back" value="<c:out value='${back}'/>"></c:if>
    <%-- From a roster row's "Assess" (owner, 2026-12-04): saving marks the person present there. --%>
    <c:if test="${not empty back and not empty param.roster}"><input type="hidden" name="roster" value="<c:out value='${param.roster}'/>"></c:if>

    <%-- Quality, Safety, Cycle time, Standard work: required on every assessment (owner, 2026-11-30). --%>
    <%@ include file="/WEB-INF/jspf/rating-fields.jspf" %>

    <fieldset>
        <legend><c:out value="${t['certs.level']}"/></legend>
        <c:forEach items="${levels}" var="l">
            <label class="check"><input type="radio" name="level" value="<c:out value='${l.code}'/>" required>
                <strong><c:out value="${l.code}"/></strong>&nbsp;&middot;&nbsp;<c:out value="${ui:local(t, l.name)}"/></label>
        </c:forEach>
    </fieldset>

    <label for="note"><c:out value="${t['certs.note']}"/></label>
    <textarea id="note" name="note" maxlength="1000"></textarea>
    <%-- An SV certifying from the roster approves at once (owner, 2026-12-04). --%>
    <p class="hint"><c:out value="${user.sv and not empty back and not empty param.roster ? t['cert.svApprovesNow'] : t['certs.pendingHint']}"/></p>

    <%-- Whoever records the assessment signs it (owner, 2026-12-01): the team leader, or the
         supervisor (owner, 2026-12-03: then no team leader signature is needed). --%>
    <c:set var="sigLabel" value="${user.sv ? t['sign.svAssess'] : t['sign.tl']}"/>
    <%@ include file="/WEB-INF/jspf/signature-pad.jspf" %>

    <button type="submit" class="button"><ic:icon name="badge-check"/><c:out value="${t['certs.saveAssessment']}"/></button>
</form>
<script src="<c:url value='/js/signature-pad.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
