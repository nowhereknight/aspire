<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Team members sign a quality defect on the TL / SV's tablet (owner, 2026-12-11). The defect (what
     happened, pictures) on top so the team member sees it, then everyone working NOW on the defect's lines
     this TL / SV leads: still to sign first (big "Sign" buttons), then those who signed. "Sign" opens one
     pop-up with the person's name and a signature box (js/quality-signoff.js). --%>
<c:set var="d" value="${so.defect}"/>
<c:set var="o" value="${so.occurrence}"/>
<c:set var="pageTitle" value="${t['quality.signoffTitle']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/quality/defect'><c:param name='id' value='${d.defectId}'/></c:url>#occ-${o.occurrenceId}"><ic:icon name="arrow-left"/><c:out value="${d.general ? d.title : t['quality.type.'.concat(d.typeCode)]}"/></a></p>
<div class="page-head">
    <div>
        <h1><ic:icon name="users"/><c:out value="${t['quality.signoffTitle']}"/></h1>
        <p class="hint"><c:out value="${d.linesText}"/> &middot; <c:out value="${ui:local(t, shiftNames[moment.shiftCode])}"/> &middot; <c:out value="${moment.workDateText}"/></p>
    </div>
</div>

<section class="line-card quality-brief">
    <div class="line-card-head">
        <h2><ic:icon name="${d.general ? 'hard-hat' : 'clipboard-x'}"/><c:out value="${d.general ? d.title : t['quality.type.'.concat(d.typeCode)]}"/></h2>
        <c:choose>
            <c:when test="${o.number > 1}"><span class="badge recur"><ic:icon name="repeat"/><c:out value="${ui:fmt1(t, 'quality.recurrenceN', o.number - 1)}"/></span></c:when>
            <c:otherwise><span class="badge grey"><c:out value="${t['quality.firstTime']}"/></span></c:otherwise>
        </c:choose>
    </div>
    <p class="hint"><c:out value="${o.occurredOnText}"/><c:if test="${not empty o.foundAt}"> &middot; <c:out value="${t['quality.found.'.concat(o.foundAt)]}"/></c:if></p>
    <dl class="quality-facts">
        <dt><c:out value="${t['quality.description']}"/></dt><dd><c:out value="${o.description}"/></dd>
        <c:if test="${not d.general}"><dt><c:out value="${t['quality.rootCause']}"/></dt><dd><c:out value="${o.rootCause}"/></dd></c:if>
    </dl>
    <c:if test="${not empty o.pictureIds}">
        <div class="quality-pics big">
            <c:forEach items="${o.pictureIds}" var="pid">
                <a href="<c:url value='/quality/picture'><c:param name='id' value='${pid}'/></c:url>" target="_blank" rel="noopener">
                    <img src="<c:url value='/quality/picture'><c:param name='id' value='${pid}'/></c:url>" alt="<c:out value="${t['quality.picture']}"/>">
                </a>
            </c:forEach>
        </div>
    </c:if>
</section>

<section class="line-card">
    <div class="line-card-head">
        <h2><ic:icon name="pencil"/><c:out value="${t['quality.workingNow']}"/></h2>
        <span class="badge ${so.nowToSign == 0 ? 'green' : 'pending-approval'}"><c:out value="${ui:fmt1(t, 'quality.nToSign', so.nowToSign)}"/></span>
    </div>
    <c:choose>
        <c:when test="${empty so.now}"><p class="hint"><c:out value="${t['quality.nobodyWorkingNow']}"/></p></c:when>
        <c:otherwise>
            <ul class="quality-signoff-list">
                <c:forEach items="${so.now}" var="p">
                    <li class="${p.signed ? 'done' : ''}">
                        <div class="who">
                            <strong><c:out value="${p.name}"/></strong>
                            <span class="hint inline"><c:out value="${p.lineName}"/> &middot; <c:out value="${p.sectionName}"/><c:if test="${not p.expected and not p.signed}"> &middot; <c:out value="${t['quality.notRequired']}"/></c:if></span>
                        </div>
                        <c:choose>
                            <c:when test="${p.signed}"><span class="badge green"><ic:icon name="circle-check"/><c:out value="${t['quality.signedBadge']}"/></span></c:when>
                            <c:otherwise>
                                <button type="button" class="button big" data-sign-worker="${p.employeeId}"
                                        data-sign-name="<c:out value='${p.name}'/>"><ic:icon name="pencil"/><c:out value="${t['quality.signWorker']}"/></button>
                            </c:otherwise>
                        </c:choose>
                    </li>
                </c:forEach>
            </ul>
        </c:otherwise>
    </c:choose>
</section>

<dialog class="popup" id="worker-sign" aria-labelledby="worker-sign-title">
    <h2 id="worker-sign-title"><ic:icon name="pencil"/><span data-sign-title></span></h2>
    <p class="quality-statement"><c:out value="${t['quality.statement']}"/></p>
    <form method="post" action="<c:url value='/quality/signoff'/>" class="form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="occurrence" value="${o.occurrenceId}">
        <input type="hidden" name="employee" value="" data-sign-employee>
        <c:set var="sigLabel" value="${t['quality.workerSignature']}"/>
        <c:set var="sigField" value="workerSignature"/>
        <c:set var="sigNoReuse" value="${true}"/>
        <%@ include file="/WEB-INF/jspf/signature-pad.jspf" %>
        <div class="certify-actions">
            <button type="submit" class="button"><ic:icon name="check"/><c:out value="${t['quality.saveWorkerSign']}"/></button>
            <button type="button" class="button secondary" data-sign-cancel><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>
<script src="<c:url value='/js/signature-pad.js'/>" defer></script>
<script src="<c:url value='/js/quality-signoff.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
