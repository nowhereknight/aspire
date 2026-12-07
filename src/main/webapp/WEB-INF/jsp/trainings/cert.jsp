<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One training certificate (owner, 2026-12-05): details and signatures; the approver approves
     (signs) or rejects (note); the Training Manager or QUALITY voids an active one (note). Printable. --%>
<c:set var="pageTitle" value="${t['training.certOne']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p class="no-print"><a class="back-link" href="<c:url value='/trainings/training'><c:param name='id' value='${tr.trainingId}'/></c:url>"><ic:icon name="arrow-left"/><c:out value="${ui:local(t, tr.name)}"/></a></p>
<div class="page-head">
    <div>
        <h1><ic:icon name="graduation-cap"/><c:out value="${t['training.certOne']}"/>
            <%@ include file="/WEB-INF/jspf/training-status.jspf" %></h1>
        <p class="hint"><c:out value="${ui:local(t, tr.name)}"/> &middot; <c:out value="${c.name}"/> &middot; <c:out value="${c.associateId}"/></p>
    </div>
    <div class="page-head-actions no-print">
        <button type="button" class="button secondary" data-print><ic:icon name="printer"/><c:out value="${t['record.print']}"/></button>
    </div>
</div>

<div class="warning-cards">
    <section class="line-card">
        <div class="line-card-head"><h2><ic:icon name="file-pen"/><c:out value="${t['warning.details']}"/></h2></div>
        <dl class="details">
            <dt><c:out value="${t['warning.employee']}"/></dt>
            <dd><a href="<c:url value='/certs/worker'><c:param name='id' value='${c.employeeId}'/></c:url>"><c:out value="${c.name}"/></a> <span class="chip"><c:out value="${c.associateId}"/></span></dd>
            <dt><c:out value="${t['training.one']}"/></dt><dd><c:out value="${ui:local(t, tr.name)}"/></dd>
            <dt><c:out value="${t['training.trainedOn']}"/></dt><dd><c:out value="${c.trainedOnText}"/></dd>
            <dt><c:out value="${t['training.score']}"/></dt>
            <dd><c:out value="${empty c.scoreText ? t['training.passFail'] : c.scoreText.concat('%')}"/>
                <c:if test="${tr.scored}"> <span class="hint inline"><c:out value="${ui:fmt1(t, 'training.passingIs', tr.passingScoreText)}"/></span></c:if></dd>
            <dt><c:out value="${t['training.expires']}"/></dt><dd><c:out value="${empty c.expiresOnText ? t['training.never'] : c.expiresOnText}"/></dd>
            <c:if test="${not empty c.trainerName}"><dt><c:out value="${t['training.trainer']}"/></dt><dd><c:out value="${c.trainerName}"/></dd></c:if>
            <dt><c:out value="${t['training.recordedBy']}"/></dt><dd><c:out value="${c.recordedByName}"/> &middot; <c:out value="${ui:ampm(t, c.recordedAt)}"/></dd>
            <c:if test="${not empty c.decidedByName}"><dt><c:out value="${t['training.decidedBy']}"/></dt><dd><c:out value="${c.decidedByName}"/> &middot; <c:out value="${ui:ampm(t, c.decidedAt)}"/></dd></c:if>
        </dl>
        <c:if test="${not empty c.note}"><h3><c:out value="${t['training.note']}"/></h3><p class="warning-text"><c:out value="${c.note}"/></p></c:if>
        <c:if test="${not empty c.decisionNote}"><h3><c:out value="${t['training.decisionNote']}"/></h3><p class="warning-text"><c:out value="${c.decisionNote}"/></p></c:if>
        <c:if test="${not empty c.voidedByName}">
            <p class="notice"><c:out value="${ui:fmt2(t, 'training.voidedBy', c.voidedByName, ui:ampm(t, c.voidedAt))}"/><br><c:out value="${c.voidNote}"/></p>
        </c:if>
    </section>
    <section class="line-card">
        <div class="line-card-head"><h2><ic:icon name="clipboard-check"/><c:out value="${t['warning.signatures']}"/></h2></div>
        <div class="sig-columns">
            <div class="sig-box">
                <h3><c:out value="${t['training.recorderSignature']}"/></h3>
                <img class="signature-img" alt="<c:out value="${t['sign.title']}"/>"
                     src="<c:url value='/certs/signature'><c:param name='id' value='${c.recorderSignatureId}'/></c:url>">
                <p class="hint"><c:out value="${c.recordedByName}"/></p>
            </div>
            <c:if test="${tr.needsApproval or not empty c.approverSignatureId}">
                <div class="sig-box">
                    <h3><c:out value="${t['training.approverSignature']}"/></h3>
                    <c:choose>
                        <c:when test="${not empty c.approverSignatureId}">
                            <img class="signature-img" alt="<c:out value="${t['sign.title']}"/>"
                                 src="<c:url value='/certs/signature'><c:param name='id' value='${c.approverSignatureId}'/></c:url>">
                            <p class="hint"><c:out value="${c.decidedByName}"/></p>
                        </c:when>
                        <c:otherwise><p class="hint"><c:out value="${c.pending ? ui:fmt1(t, 'training.awaiting', t['training.approver.'.concat(tr.approverRole)]) : '—'}"/></p></c:otherwise>
                    </c:choose>
                </div>
            </c:if>
        </div>
    </section>
</div>

<c:if test="${c.canDecide}">
    <section class="line-card no-print">
        <div class="line-card-head"><h2><ic:icon name="clipboard-check"/><c:out value="${t['training.decide']}"/></h2></div>
        <form method="post" action="<c:url value='/trainings'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="<c:out value='${c.certId}'/>">
            <label for="decide-note"><c:out value="${t['training.decisionNote']}"/></label>
            <textarea id="decide-note" name="note" rows="3" maxlength="1000"></textarea>
            <p class="hint"><c:out value="${t['training.rejectHint']}"/></p>
            <c:set var="sigLabel" value="${t['training.yourSignature']}"/>
            <%@ include file="/WEB-INF/jspf/signature-pad.jspf" %>
            <div class="certify-actions">
                <button type="submit" class="button" name="action" value="approve"><c:out value="${t['training.approve']}"/></button>
                <button type="submit" class="button secondary" name="action" value="reject" data-no-signature><c:out value="${t['training.reject']}"/></button>
            </div>
        </form>
    </section>
    <script src="<c:url value='/js/signature-pad.js'/>" defer></script>
</c:if>

<c:if test="${c.canVoid}">
    <section class="line-card no-print">
        <div class="line-card-head"><h2><ic:icon name="shield-alert"/><c:out value="${t['training.void']}"/></h2></div>
        <form method="post" action="<c:url value='/trainings'/>" class="form narrow" data-confirm="<c:out value="${t['training.voidConfirm']}"/>">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="<c:out value='${c.certId}'/>">
            <input type="hidden" name="action" value="void">
            <label for="void-note"><c:out value="${t['training.voidWhy']}"/></label>
            <textarea id="void-note" name="note" rows="3" maxlength="1000" required></textarea>
            <button type="submit" class="button secondary"><c:out value="${t['training.void']}"/></button>
        </form>
    </section>
    <script src="<c:url value='/js/confirm-submit.js'/>" defer></script>
</c:if>
<script src="<c:url value='/js/print-button.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
