<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One training (owner, 2026-12-05): its rules, the stations that need it, every certificate.
     Training Manager: "Record certificate" (pop-up, signed); Training Manager / ADMIN: "Edit training". --%>
<c:set var="pageTitle" value="${ui:local(t, tr.name)}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/trainings'/>"><ic:icon name="arrow-left"/><c:out value="${t['training.title']}"/></a></p>
<div class="page-head">
    <div>
        <h1><ic:icon name="${tr.icon}"/><c:out value="${ui:local(t, tr.name)}"/>
            <span class="badge ${tr.active ? 'green' : 'grey'}"><c:out value="${tr.active ? t['common.active'] : t['common.inactive']}"/></span></h1>
        <c:if test="${not empty tr.description}"><p class="hint"><c:out value="${tr.description}"/></p></c:if>
    </div>
    <div class="page-head-actions">
        <c:if test="${canManage}">
            <button type="button" class="button secondary" data-open-dialog="training-dialog"><ic:icon name="pencil"/><c:out value="${t['training.edit']}"/></button>
        </c:if>
        <c:if test="${canRecord and tr.active}">
            <button type="button" class="button" data-open-dialog="record-dialog"><ic:icon name="clipboard-pen"/><c:out value="${t['training.record']}"/></button>
        </c:if>
    </div>
</div>

<div class="warning-cards">
    <section class="line-card">
        <div class="line-card-head"><h2><ic:icon name="file-pen"/><c:out value="${t['training.rules']}"/></h2></div>
        <dl class="details">
            <dt><c:out value="${t['training.validity']}"/></dt>
            <dd><c:out value="${empty tr.validityMonths ? t['training.never'] : ui:fmt1(t, 'training.months', tr.validityMonths)}"/></dd>
            <dt><c:out value="${t['training.passing']}"/></dt>
            <dd><c:out value="${tr.scored ? tr.passingScoreText.concat('%') : t['training.passFail']}"/></dd>
            <dt><c:out value="${t['training.approver']}"/></dt>
            <dd><c:out value="${t['training.approver.'.concat(tr.approverRole)]}"/></dd>
            <c:if test="${tr.driver}"><dt><ic:icon name="truck"/></dt><dd><c:out value="${t['training.forDrivers']}"/></dd></c:if>
        </dl>
    </section>
    <section class="line-card">
        <div class="line-card-head"><h2><ic:icon name="network"/><c:out value="${t['training.neededAt']}"/></h2></div>
        <c:choose>
            <c:when test="${empty stations}"><p class="hint"><c:out value="${t['training.noStations']}"/></p></c:when>
            <c:otherwise>
                <ul class="plain">
                    <c:forEach items="${stations}" var="s"><li><c:out value="${s}"/></li></c:forEach>
                </ul>
            </c:otherwise>
        </c:choose>
        <p class="hint"><c:out value="${t['training.stationsHint']}"/></p>
    </section>
</div>

<section class="line-card">
    <div class="line-card-head"><h2><ic:icon name="award"/><c:out value="${t['training.certs']}"/></h2></div>
    <c:choose>
        <c:when test="${empty certs}"><p class="hint"><c:out value="${t['training.noCerts']}"/></p></c:when>
        <c:otherwise>
            <%-- Quick search over the rows (js/table-tools.js). --%>
            <table class="data" data-table-tools>
                <thead><tr>
                    <th><c:out value="${t['warning.employee']}"/></th>
                    <th><c:out value="${t['training.trainedOn']}"/></th>
                    <th><c:out value="${t['training.score']}"/></th>
                    <th><c:out value="${t['common.status']}"/></th>
                    <th><c:out value="${t['training.expires']}"/></th>
                    <th></th>
                </tr></thead>
                <tbody>
                <c:forEach items="${certs}" var="c">
                    <tr class="${c.active or c.pending ? '' : 'inactive'}">
                        <td><a href="<c:url value='/certs/worker'><c:param name='id' value='${c.employeeId}'/></c:url>"><c:out value="${c.name}"/></a> <span class="hint inline"><c:out value="${c.associateId}"/></span></td>
                        <td><c:out value="${c.trainedOnText}"/></td>
                        <td><c:out value="${empty c.scoreText ? '-' : c.scoreText.concat('%')}"/></td>
                        <td><%@ include file="/WEB-INF/jspf/training-status.jspf" %></td>
                        <td><c:out value="${empty c.expiresOnText ? t['training.never'] : c.expiresOnText}"/></td>
                        <td><a class="button small" href="<c:url value='/trainings/cert'><c:param name='id' value='${c.certId}'/></c:url>"><c:out value="${c.canDecide ? t['training.review'] : t['warning.open']}"/></a></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>
</section>

<c:if test="${canManage}">
    <dialog class="popup popup-small" id="training-dialog" aria-labelledby="training-dialog-title">
        <h2 id="training-dialog-title"><c:out value="${t['training.edit']}"/></h2>
        <c:set var="tf" value="${tr}"/>
        <%@ include file="/WEB-INF/jspf/training-form.jspf" %>
    </dialog>
</c:if>

<c:if test="${canRecord and tr.active}">
    <dialog class="popup" id="record-dialog" aria-labelledby="record-title">
        <h2 id="record-title"><c:out value="${t['training.record']}"/></h2>
        <p class="hint"><c:out value="${ui:local(t, tr.name)}"/></p>
        <form method="post" action="<c:url value='/trainings'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="action" value="record">
            <input type="hidden" name="training" value="<c:out value='${tr.trainingId}'/>">
            <input type="hidden" name="pick" id="record-pick" value="">
            <label for="record-who"><c:out value="${t['warning.employee']}"/></label>
            <input id="record-who" name="who" type="text" maxlength="120" autocomplete="off" required
                   placeholder="<c:out value="${t['roster.addId']}"/>" data-standalone
                   data-picker-url="<c:url value='/roster/people'/>" data-pick-field="record-pick"
                   data-empty-text="<c:out value="${t['roster.noMatch']}"/>">
            <label for="record-date"><c:out value="${t['training.trainedOn']}"/></label>
            <input id="record-date" name="trainedOn" type="date" required max="<c:out value='${today}'/>" value="<c:out value='${today}'/>">
            <c:choose>
                <c:when test="${tr.scored}">
                    <label for="record-score"><c:out value="${t['training.score']}"/></label>
                    <%-- Owner's picture (2026-12-07): box with a "%" end; a score under the passing
                         score turns the box light red with a warning as it is typed (some people type
                         10 meaning 100 %; js/score-check.js). The server rules are unchanged. --%>
                    <span class="score-field" data-score-field data-passing="<c:out value='${tr.passingScoreText}'/>">
                        <input id="record-score" name="score" type="number" min="0" max="100" step="0.5" inputmode="decimal" required
                               placeholder="<c:out value="${t['training.scorePlaceholder']}"/>" aria-describedby="record-score-hint record-score-low">
                        <span class="score-unit" aria-hidden="true">%</span>
                    </span>
                    <p class="score-hint" id="record-score-hint"><ic:icon name="info"/><span><c:out value="${ui:fmt1(t, 'training.scoreHint', tr.passingScoreText)}"/></span></p>
                    <p class="score-low" id="record-score-low" data-score-low hidden aria-live="polite"><ic:icon name="triangle-alert"/><span><c:out value="${ui:fmt1(t, 'training.scoreBelow', tr.passingScoreText)}"/></span></p>
                </c:when>
                <c:otherwise>
                    <label class="check"><input type="checkbox" name="passed" value="Y" checked> <c:out value="${t['training.passedBox']}"/></label>
                </c:otherwise>
            </c:choose>
            <label for="record-trainer"><c:out value="${t['training.trainer']}"/></label>
            <input id="record-trainer" name="trainer" type="text" maxlength="100">
            <label for="record-note"><c:out value="${t['training.note']}"/></label>
            <textarea id="record-note" name="note" rows="3" maxlength="1000"></textarea>
            <p class="hint"><c:out value="${tr.needsApproval ? ui:fmt1(t, 'training.willWait', t['training.approver.'.concat(tr.approverRole)]) : t['training.validAtOnce']}"/></p>
            <c:set var="sigLabel" value="${t['training.yourSignature']}"/>
            <%@ include file="/WEB-INF/jspf/signature-pad.jspf" %>
            <div class="certify-actions">
                <button type="submit" class="button"><c:out value="${t['training.saveCert']}"/></button>
                <button type="submit" class="button secondary" formmethod="dialog" formnovalidate data-no-signature><c:out value="${t['common.cancel']}"/></button>
            </div>
        </form>
    </dialog>
    <script src="<c:url value='/js/person-picker.js'/>" defer></script>
    <script src="<c:url value='/js/signature-pad.js'/>" defer></script>
    <script src="<c:url value='/js/score-check.js'/>" defer></script>
</c:if>
<script src="<c:url value='/js/open-dialog.js'/>" defer></script>
<script src="<c:url value='/js/table-tools.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
