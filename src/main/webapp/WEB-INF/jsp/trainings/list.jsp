<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Trainings (owner, 2026-12-05): every training type with its rules and how many people hold it;
     certificates waiting for my approval; "New training" for the Training Manager / ADMIN. --%>
<c:set var="pageTitle" value="${t['training.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="page-head">
    <h1><ic:icon name="graduation-cap"/><c:out value="${t['training.title']}"/></h1>
    <c:if test="${canManage}">
        <div class="page-head-actions">
            <button type="button" class="button" data-open-dialog="training-dialog">+ <c:out value="${t['training.new']}"/></button>
        </div>
    </c:if>
</div>
<p class="lead"><c:out value="${t['training.intro']}"/></p>

<c:if test="${not empty waiting}">
    <section class="line-card">
        <div class="line-card-head"><h2><ic:icon name="clipboard-check"/><c:out value="${ui:fmt1(t, 'training.waitingForYou', fn:length(waiting))}"/></h2></div>
        <table class="data">
            <thead><tr>
                <th><c:out value="${t['warning.employee']}"/></th>
                <th><c:out value="${t['training.one']}"/></th>
                <th><c:out value="${t['training.trainedOn']}"/></th>
                <th><c:out value="${t['training.score']}"/></th>
                <th><c:out value="${t['training.recordedBy']}"/></th>
                <th></th>
            </tr></thead>
            <tbody>
            <c:forEach items="${waiting}" var="c">
                <tr>
                    <td><c:out value="${c.name}"/> <span class="hint inline"><c:out value="${c.associateId}"/></span></td>
                    <td><c:out value="${ui:local(t, c.trainingName)}"/></td>
                    <td><c:out value="${c.trainedOnText}"/></td>
                    <td><c:out value="${empty c.scoreText ? '-' : c.scoreText.concat('%')}"/></td>
                    <td><c:out value="${c.recordedByName}"/></td>
                    <td><a class="button small" href="<c:url value='/trainings/cert'><c:param name='id' value='${c.certId}'/></c:url>"><c:out value="${t['training.review']}"/></a></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
    </section>
</c:if>

<section class="line-card">
    <c:choose>
        <c:when test="${empty trainings}"><p class="hint"><c:out value="${t['training.none']}"/></p></c:when>
        <c:otherwise>
            <table class="data">
                <thead><tr>
                    <th><c:out value="${t['training.one']}"/></th>
                    <th><c:out value="${t['training.validity']}"/></th>
                    <th><c:out value="${t['training.passing']}"/></th>
                    <th><c:out value="${t['training.approver']}"/></th>
                    <th class="num"><c:out value="${t['training.holders']}"/></th>
                    <th class="num"><c:out value="${t['training.pending']}"/></th>
                    <th><c:out value="${t['common.status']}"/></th>
                    <th></th>
                </tr></thead>
                <tbody>
                <c:forEach items="${trainings}" var="tr">
                    <tr class="${tr.active ? '' : 'inactive'}">
                        <td><strong class="training-name"><ic:icon name="${tr.icon}"/><c:out value="${ui:local(t, tr.name)}"/></strong>
                            <c:if test="${tr.driver}"><br><span class="hint inline"><ic:icon name="truck"/><c:out value="${t['training.driverTag']}"/></span></c:if></td>
                        <td><c:out value="${empty tr.validityMonths ? t['training.never'] : ui:fmt1(t, 'training.months', tr.validityMonths)}"/></td>
                        <td><c:out value="${tr.scored ? tr.passingScoreText.concat('%') : t['training.passFail']}"/></td>
                        <td><c:out value="${t['training.approver.'.concat(tr.approverRole)]}"/></td>
                        <td class="num"><c:out value="${tr.activeCount}"/></td>
                        <td class="num"><c:out value="${tr.pendingCount}"/></td>
                        <td><span class="badge ${tr.active ? 'green' : 'grey'}"><c:out value="${tr.active ? t['common.active'] : t['common.inactive']}"/></span></td>
                        <td class="row-actions"><a class="button small" href="<c:url value='/trainings/training'><c:param name='id' value='${tr.trainingId}'/></c:url>"><c:out value="${t['warning.open']}"/></a>
                            <c:if test="${canManage}"><button type="button" class="button secondary small" data-open-dialog="training-edit-${tr.trainingId}"><ic:icon name="pencil"/><c:out value="${t['common.edit']}"/></button></c:if></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>
</section>

<c:if test="${canManage}">
    <%-- One "Edit" pop-up per training (owner, 2026-12-05: edit from the list too). --%>
    <c:forEach items="${trainings}" var="tf">
        <dialog class="popup popup-small" id="training-edit-${tf.trainingId}" aria-labelledby="training-edit-title-${tf.trainingId}">
            <h2 id="training-edit-title-${tf.trainingId}"><c:out value="${t['training.edit']}"/>: <c:out value="${ui:local(t, tf.name)}"/></h2>
            <c:set var="tfp" value="e${tf.trainingId}-"/>
            <%@ include file="/WEB-INF/jspf/training-form.jspf" %>
        </dialog>
    </c:forEach>
    <c:remove var="tf"/>
    <c:set var="tfp" value=""/>
    <dialog class="popup popup-small" id="training-dialog" aria-labelledby="training-dialog-title">
        <h2 id="training-dialog-title"><c:out value="${t['training.new']}"/></h2>
        <%@ include file="/WEB-INF/jspf/training-form.jspf" %>
    </dialog>
    <script src="<c:url value='/js/open-dialog.js'/>" defer></script>
</c:if>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
