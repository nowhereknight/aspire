<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- The SV issues a disciplinary or negligence warning (owner, 2026-12-05). Picking the person
     opens this page for them (data-go-on-pick): their warnings and the next step show. The level
     is fixed (next step of the ladder), worked out by the server when saving. --%>
<c:set var="pageTitle" value="${t['warning.issue']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/warnings'/>"><ic:icon name="arrow-left"/><c:out value="${t['warning.title']}"/></a></p>
<h1><ic:icon name="file-warning"/><c:out value="${t['warning.issue']}"/></h1>

<div class="warning-form-grid">
<section class="line-card">
    <form method="post" action="<c:url value='/warnings/new'/>" class="form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="pick" id="warning-pick" value="<c:out value='${person.employeeId}'/>">
        <label for="warning-who"><c:out value="${t['warning.employee']}"/></label>
        <input id="warning-who" name="who" type="text" maxlength="120" autocomplete="off" required
               value="<c:out value="${empty person ? '' : person.associateId.concat(' · ').concat(person.lastName).concat(', ').concat(person.firstName)}"/>"
               placeholder="<c:out value="${t['roster.addId']}"/>" data-standalone
               data-picker-url="<c:url value='/roster/people'/>"
               data-pick-field="warning-pick"
               data-initial-pick="<c:out value='${person.employeeId}'/>"
               data-go-on-pick="<c:url value='/warnings/new'/>?employee="
               data-empty-text="<c:out value="${t['roster.noMatch']}"/>">
        <p class="hint"><c:out value="${t['warning.pickHint']}"/></p>
        <%-- The person still has a warning to serve (owner, 2026-12-07): say so; no new one can be saved
             (button disabled; the server refuses too) until it is served, cancelled or deleted. --%>
        <c:remove var="prevToServe"/>
        <c:forEach items="${history}" var="hw"><c:if test="${hw.toServe}"><c:set var="prevToServe" value="${hw}"/></c:if></c:forEach>
        <c:if test="${not empty prevToServe}">
            <p class="notice warn"><ic:icon name="triangle-alert"/>
                <c:out value="${t['warning.previousToServeNew']}"/>
                <a href="<c:url value='/warnings/warning'><c:param name='id' value='${prevToServe.warningId}'/></c:url>"><c:out value="${t['warning.openPrevious']}"/></a>
            </p>
        </c:if>

        <label for="warning-kind"><c:out value="${t['warning.kind']}"/></label>
        <select id="warning-kind" name="kind" required>
            <option value=""><c:out value="${t['warning.pickKindOption']}"/></option>
            <c:forEach items="${kinds}" var="k">
                <option value="${k}" ${param.kind == k ? 'selected' : ''}><c:out value="${t['warning.kind.'.concat(k)]}"/></option>
            </c:forEach>
        </select>

        <c:if test="${not empty person}">
            <p class="warning-next">
                <c:out value="${t['warning.nextStep']}"/>
                <span class="badge warning-level ${fn:toLowerCase(nextConduct)}"><c:out value="${t['warning.level.'.concat(nextConduct)]}"/></span>
                <span class="hint inline"><c:out value="${ui:fmt1(t, 'warning.ladderHint', months)}"/></span>
            </p>
        </c:if>

        <label for="warning-date"><c:out value="${t['warning.incidentDate']}"/></label>
        <input id="warning-date" name="incidentDate" type="date" required max="<c:out value='${today}'/>"
               value="<c:out value='${empty param.incidentDate ? today : param.incidentDate}'/>">

        <label for="warning-reason"><c:out value="${t['warning.reason']}"/></label>
        <textarea id="warning-reason" name="reason" rows="5" maxlength="2000" required
                  placeholder="<c:out value="${t['warning.reasonHint']}"/>"><c:out value="${param.reason}"/></textarea>

        <label for="warning-plan"><c:out value="${t['warning.plan']}"/></label>
        <textarea id="warning-plan" name="plan" rows="4" maxlength="2000" required
                  placeholder="<c:out value="${t['warning.planHint']}"/>"><c:out value="${param.plan}"/></textarea>

        <p class="hint"><c:out value="${t['warning.saveHint']}"/></p>
        <div class="certify-actions">
            <button type="submit" class="button" ${empty prevToServe ? '' : 'disabled'}><c:out value="${t['warning.saveAndServe']}"/></button>
            <a class="button secondary" href="<c:url value='/warnings'/>"><c:out value="${t['common.cancel']}"/></a>
        </div>
    </form>
</section>

<c:if test="${not empty person}">
    <section class="line-card">
        <div class="line-card-head"><h2><ic:icon name="history"/><c:out value="${t['warning.history']}"/></h2></div>
        <c:set var="hist" value="${history}"/>
        <%@ include file="/WEB-INF/jspf/warning-history.jspf" %>
    </section>
</c:if>
</div>
<script src="<c:url value='/js/person-picker.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
