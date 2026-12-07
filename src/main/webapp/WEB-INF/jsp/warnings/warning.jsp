<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One warning (owner, 2026-12-05). Printable. SV: serve it here on the tablet (the team member
     signs and says whether they agree with the statements, or refuses to sign and the reason is
     written down; then the SV signs). HR / ADMIN: cancel with a note. --%>
<c:set var="pageTitle" value="${t['warning.one']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p class="no-print"><a class="back-link" href="<c:url value='/warnings'/>"><ic:icon name="arrow-left"/><c:out value="${t['warning.title']}"/></a></p>
<div class="page-head">
    <div>
        <h1><ic:icon name="file-warning"/><c:out value="${t['warning.one']}"/>
            <span class="badge ${w.toServe ? 'pending-approval' : w.served ? 'green' : 'grey'}"><c:out value="${t['warning.status.'.concat(w.status)]}"/></span></h1>
        <p class="hint"><c:out value="${w.name}"/> &middot; <c:out value="${w.associateId}"/><c:if test="${not empty w.department}"> &middot; <c:out value="${w.department}"/></c:if></p>
    </div>
    <div class="page-head-actions no-print">
        <button type="button" class="button secondary" data-print><ic:icon name="printer"/><c:out value="${t['record.print']}"/></button>
        <%-- Not served yet (owner, 2026-12-07): edit or delete. --%>
        <c:if test="${w.canChange}">
            <button type="button" class="button outline" data-open-dialog="edit-dialog"><ic:icon name="pencil"/><c:out value="${t['warning.edit']}"/></button>
            <button type="button" class="button outline danger-text" data-open-dialog="delete-dialog"><ic:icon name="trash-2"/><c:out value="${t['warning.delete']}"/></button>
        </c:if>
        <c:if test="${w.canCancel}">
            <button type="button" class="button secondary" data-open-dialog="cancel-dialog"><c:out value="${t['warning.cancel']}"/></button>
        </c:if>
    </div>
</div>

<div class="warning-cards">
    <section class="line-card">
        <div class="line-card-head"><h2><ic:icon name="file-pen"/><c:out value="${t['warning.details']}"/></h2></div>
        <dl class="details">
            <dt><c:out value="${t['warning.employee']}"/></dt><dd><c:out value="${w.name}"/> <span class="chip"><c:out value="${w.associateId}"/></span></dd>
            <dt><c:out value="${t['warning.kind']}"/></dt><dd><c:out value="${t['warning.kind.'.concat(w.kind)]}"/><c:if test="${w.fromHr}"> <span class="hint inline">(<c:out value="${t['warning.fromHr']}"/>)</span></c:if></dd>
            <dt><c:out value="${t['warning.level']}"/></dt><dd><span class="badge warning-level ${fn:toLowerCase(w.levelCode)}"><c:out value="${t['warning.level.'.concat(w.levelCode)]}"/></span></dd>
            <dt><c:out value="${t['warning.incidentDate']}"/></dt><dd><c:out value="${w.incidentDateText}"/></dd>
            <dt><c:out value="${t['warning.issuedBy']}"/></dt><dd><c:out value="${w.fromHr ? t['warning.hrImport'] : w.createdByName}"/> &middot; <c:out value="${ui:ampm(t, w.createdAt)}"/></dd>
        </dl>
        <h3><c:out value="${t['warning.reason']}"/></h3>
        <p class="warning-text"><c:out value="${w.reason}"/></p>
        <c:if test="${not empty w.improvementPlan}">
            <h3><c:out value="${t['warning.plan']}"/></h3>
            <p class="warning-text"><c:out value="${w.improvementPlan}"/></p>
        </c:if>
        <c:if test="${w.cancelled}">
            <p class="notice"><c:out value="${ui:fmt2(t, 'warning.cancelledBy', w.cancelledByName, ui:ampm(t, w.cancelledAt))}"/><br><c:out value="${w.cancelNote}"/></p>
        </c:if>
    </section>

    <c:if test="${w.served}">
        <section class="line-card">
            <div class="line-card-head"><h2><ic:icon name="clipboard-check"/><c:out value="${t['warning.signatures']}"/></h2></div>
            <div class="sig-columns">
                <div class="sig-box">
                    <h3><c:out value="${t['warning.workerSide']}"/></h3>
                    <c:choose>
                        <c:when test="${w.workerRefused}">
                            <p><strong><c:out value="${t['warning.refusedToSign']}"/></strong></p>
                            <p class="warning-text"><c:out value="${w.refusalReason}"/></p>
                        </c:when>
                        <c:otherwise>
                            <p><strong><c:out value="${w.workerAgrees == 'Y' ? t['warning.agrees'] : t['warning.disagrees']}"/></strong></p>
                            <img class="signature-img" alt="<c:out value="${t['warning.workerSignature']}"/>"
                                 src="<c:url value='/warnings/signature'><c:param name='id' value='${w.warningId}'/></c:url>">
                            <p class="hint"><c:out value="${w.name}"/></p>
                        </c:otherwise>
                    </c:choose>
                    <c:if test="${not empty w.workerComment}"><p class="warning-text"><c:out value="${w.workerComment}"/></p></c:if>
                </div>
                <div class="sig-box">
                    <h3><c:out value="${t['warning.svSide']}"/></h3>
                    <img class="signature-img" alt="<c:out value="${t['sign.title']}"/>"
                         src="<c:url value='/certs/signature'><c:param name='id' value='${w.svSignatureId}'/></c:url>">
                    <p class="hint"><c:out value="${w.servedByName}"/> &middot; <c:out value="${ui:ampm(t, w.servedAt)}"/></p>
                </div>
            </div>
        </section>
    </c:if>
</div>

<%-- Served in order (owner, 2026-12-07): an earlier warning of the person still to serve comes first;
     no serve form here until it is served, cancelled or deleted. --%>
<c:if test="${w.toServe and not empty w.olderToServeId}">
    <p class="notice warn no-print"><ic:icon name="triangle-alert"/>
        <c:out value="${t['warning.previousToServe']}"/>
        <a href="<c:url value='/warnings/warning'><c:param name='id' value='${w.olderToServeId}'/></c:url>"><c:out value="${t['warning.openPrevious']}"/></a>
    </p>
</c:if>

<%-- Serve (SV of the person's shift): plan, the team member's answer and signature, the SV's signature. --%>
<c:if test="${w.canServe}">
    <section class="line-card no-print">
        <div class="line-card-head"><h2><ic:icon name="clipboard-pen"/><c:out value="${t['warning.serveTitle']}"/></h2></div>
        <p class="hint"><c:out value="${t['warning.serveHelp']}"/></p>
        <form method="post" action="<c:url value='/warnings/warning'/>" class="form" data-warning-serve>
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="<c:out value='${w.warningId}'/>">
            <input type="hidden" name="action" value="serve">
            <label for="serve-plan"><c:out value="${t['warning.plan']}"/></label>
            <textarea id="serve-plan" name="plan" rows="4" maxlength="2000" required
                      placeholder="<c:out value="${t['warning.planHint']}"/>"><c:out value="${w.improvementPlan}"/></textarea>

            <h3><c:out value="${t['warning.workerSide']}"/></h3>
            <label class="check"><input type="checkbox" name="refused" value="Y" data-refused>
                <c:out value="${t['warning.refuses']}"/></label>
            <div data-refusal hidden>
                <label for="serve-refusal"><c:out value="${t['warning.refusalReason']}"/></label>
                <textarea id="serve-refusal" name="refusalReason" rows="3" maxlength="1000"></textarea>
            </div>
            <div data-worker-block>
                <fieldset class="radio-row">
                    <legend><c:out value="${t['warning.agreeQuestion']}"/></legend>
                    <label class="check"><input type="radio" name="agrees" value="Y" required> <c:out value="${t['warning.agreeYes']}"/></label>
                    <label class="check"><input type="radio" name="agrees" value="N"> <c:out value="${t['warning.agreeNo']}"/></label>
                </fieldset>
                <label for="serve-comment"><c:out value="${t['warning.workerComment']}"/></label>
                <textarea id="serve-comment" name="comment" rows="3" maxlength="1000"></textarea>
                <c:set var="sigLabel" value="${t['warning.workerSignature']}"/>
                <c:set var="sigField" value="workerSignature"/>
                <c:set var="sigNoReuse" value="${true}"/>
                <%@ include file="/WEB-INF/jspf/signature-pad.jspf" %>
            </div>

            <h3><c:out value="${t['warning.svSide']}"/></h3>
            <c:remove var="sigField"/>
            <c:remove var="sigNoReuse"/>
            <c:set var="sigLabel" value="${t['warning.svSignature']}"/>
            <%@ include file="/WEB-INF/jspf/signature-pad.jspf" %>
            <div class="certify-actions">
                <button type="submit" class="button"><c:out value="${t['warning.serveButton']}"/></button>
            </div>
        </form>
    </section>
    <script src="<c:url value='/js/signature-pad.js'/>" defer></script>
    <script src="<c:url value='/js/warning-serve.js'/>" defer></script>
</c:if>

<c:if test="${not empty others}">
    <section class="line-card">
        <div class="line-card-head"><h2><ic:icon name="history"/><c:out value="${t['warning.history']}"/></h2></div>
        <c:set var="hist" value="${others}"/>
        <%@ include file="/WEB-INF/jspf/warning-history.jspf" %>
    </section>
</c:if>

<c:if test="${w.canChange}">
    <dialog class="popup" id="edit-dialog" aria-labelledby="edit-title">
        <h2 id="edit-title"><c:out value="${t['warning.edit']}"/></h2>
        <form method="post" action="<c:url value='/warnings/warning'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="<c:out value='${w.warningId}'/>">
            <input type="hidden" name="action" value="update">
            <c:if test="${not w.fromHr}">
                <label for="edit-kind"><c:out value="${t['warning.kind']}"/></label>
                <select id="edit-kind" name="kind" required>
                    <c:forEach items="${kinds}" var="k">
                        <option value="${k}" ${w.kind == k ? 'selected' : ''}><c:out value="${t['warning.kind.'.concat(k)]}"/></option>
                    </c:forEach>
                </select>
            </c:if>
            <label for="edit-date"><c:out value="${t['warning.incidentDate']}"/></label>
            <input id="edit-date" name="incidentDate" type="date" required max="<c:out value='${today}'/>" value="<c:out value='${w.incidentDateText}'/>">
            <label for="edit-reason"><c:out value="${t['warning.reason']}"/></label>
            <textarea id="edit-reason" name="reason" rows="5" maxlength="2000" required><c:out value="${w.reason}"/></textarea>
            <label for="edit-plan"><c:out value="${t['warning.plan']}"/></label>
            <textarea id="edit-plan" name="plan" rows="4" maxlength="2000" ${w.fromHr ? '' : 'required'}><c:out value="${w.improvementPlan}"/></textarea>
            <p class="hint"><c:out value="${t['warning.editHint']}"/></p>
            <div class="certify-actions">
                <button type="submit" class="button"><c:out value="${t['warning.saveChanges']}"/></button>
                <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
            </div>
        </form>
    </dialog>
    <dialog class="popup popup-small" id="delete-dialog" aria-labelledby="delete-title">
        <h2 id="delete-title"><c:out value="${t['warning.deleteTitle']}"/></h2>
        <p><c:out value="${ui:fmt1(t, 'warning.deleteText', w.name)}"/></p>
        <form method="post" action="<c:url value='/warnings/warning'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="<c:out value='${w.warningId}'/>">
            <input type="hidden" name="action" value="delete">
            <div class="certify-actions">
                <button type="submit" class="button danger"><ic:icon name="trash-2"/><c:out value="${t['warning.delete']}"/></button>
                <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
            </div>
        </form>
    </dialog>
</c:if>
<c:if test="${w.canChange and not w.canCancel}"><script src="<c:url value='/js/open-dialog.js'/>" defer></script></c:if>
<c:if test="${w.canCancel}">
    <dialog class="popup popup-small" id="cancel-dialog" aria-labelledby="cancel-title">
        <h2 id="cancel-title"><c:out value="${t['warning.cancel']}"/></h2>
        <form method="post" action="<c:url value='/warnings/warning'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="<c:out value='${w.warningId}'/>">
            <input type="hidden" name="action" value="cancel">
            <label for="cancel-note"><c:out value="${t['warning.cancelWhy']}"/></label>
            <textarea id="cancel-note" name="note" rows="3" maxlength="1000" required></textarea>
            <div class="certify-actions">
                <button type="submit" class="button"><c:out value="${t['warning.cancel']}"/></button>
                <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
            </div>
        </form>
    </dialog>
    <script src="<c:url value='/js/open-dialog.js'/>" defer></script>
</c:if>
<script src="<c:url value='/js/print-button.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
