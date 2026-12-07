<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One worker's certifications (every role): current (active, expired, pending) and history.
     "Record assessment" only for a TL/SV who may assess this worker.
     Owner's design (2026-12-05): person icon + name + "Employee active" pill, "Employee ID ·
     department · Shift" under it, "Record assessment" and "Print record" on the right; a
     "Current certifications" card with the table; then "Certification history" and "Work
     experience" side by side. --%>
<c:set var="pageTitle" value="${worker.lastName}, ${worker.firstName}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/certs'/>"><ic:icon name="arrow-left"/><c:out value="${t['certs.title']}"/></a></p>

<div class="cert-head worker-head">
    <div class="worker-who">
        <span class="worker-icon"><ic:icon name="user"/></span>
        <div>
            <div class="cert-title">
                <h1><c:out value="${worker.lastName}"/>, <c:out value="${worker.firstName}"/></h1>
                <span class="cert-pill ${worker.status == 'ACTIVE' ? 'active' : 'ended'}"><c:out value="${t['worker.status.'.concat(worker.status)]}"/></span>
            </div>
            <p class="cert-sub worker-sub"><c:out value="${ui:fmt1(t, 'worker.employeeId', worker.associateId)}"/>
                &middot; <c:out value="${empty worker.department ? '—' : worker.department}"/>
                &middot; <c:out value="${ui:fmt1(t, 'worker.shift', empty worker.shiftCode ? '—' : worker.shiftCode)}"/></p>
        </div>
    </div>
    <div class="worker-actions">
        <c:if test="${canAssess}">
            <a class="button worker-assess" href="<c:url value='/certs/assess'><c:param name='employee' value='${worker.employeeId}'/></c:url>"><ic:icon name="clipboard-pen"/><c:out value="${t['certs.recordAssessment']}"/></a>
        </c:if>
        <%-- Printable record with the TL and SV signatures (owner, 2026-12-01). --%>
        <a class="button secondary cert-print" href="<c:url value='/certs/record'><c:param name='worker' value='${worker.employeeId}'/></c:url>"><ic:icon name="printer"/><c:out value="${t['record.print']}"/></a>
    </div>
</div>

<section class="cert-card">
    <h2 class="cert-card-head"><ic:icon name="award"/><c:out value="${t['certs.current']}"/></h2>
    <c:choose>
        <c:when test="${empty current}">
            <p class="hint cert-card-text"><c:out value="${t['certs.noCurrent']}"/></p>
        </c:when>
        <c:otherwise>
            <div class="table-wrap worker-table">
            <table class="data">
                <thead>
                <tr>
                    <th><c:out value="${t['structure.col.name']}"/></th>
                    <th><c:out value="${t['certs.section']}"/></th>
                    <th><c:out value="${t['worker.qualification']}"/></th>
                    <th><c:out value="${t['common.status']}"/></th>
                    <th><c:out value="${t['worker.approved']}"/></th>
                    <th><c:out value="${t['worker.expires']}"/></th>
                    <th></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${current}" var="c">
                    <tr>
                        <td><c:out value="${c.lineName}"/></td>
                        <td><c:out value="${c.sectionName}"/><c:if test="${not empty c.sectionStations}"><span class="worker-stations"><c:out value="${c.sectionStations}"/></span></c:if></td>
                        <td><strong><c:out value="${c.levelCode}"/></strong> &middot; <c:out value="${ui:local(t, c.levelName)}"/></td>
                        <td><%@ include file="/WEB-INF/jspf/cert-status.jspf" %></td>
                        <td><c:out value="${empty c.approvedOnText ? '—' : c.approvedOnText}"/></td>
                        <td><c:out value="${empty c.expiresOnText ? '—' : c.expiresOnText}"/></td>
                        <td class="worker-open"><a class="text-link" href="<c:url value='/certs/cert'><c:param name='id' value='${c.certId}'/></c:url>"><c:out value="${t['worker.viewRecord']}"/><ic:icon name="chevron-right"/></a></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
            </div>
        </c:otherwise>
    </c:choose>
</section>

<%-- Training certificates (owner, 2026-12-05): forklift, CO2 welding, ... --%>
<section class="cert-card">
    <h2 class="cert-card-head"><ic:icon name="graduation-cap"/><c:out value="${t['training.workerCard']}"/></h2>
    <c:choose>
        <c:when test="${empty trainingCerts}">
            <p class="hint cert-card-text"><c:out value="${t['training.workerNone']}"/></p>
        </c:when>
        <c:otherwise>
            <div class="table-wrap worker-table">
            <table class="data">
                <thead><tr>
                    <th><c:out value="${t['training.one']}"/></th>
                    <th><c:out value="${t['training.trainedOn']}"/></th>
                    <th><c:out value="${t['training.score']}"/></th>
                    <th><c:out value="${t['common.status']}"/></th>
                    <th><c:out value="${t['worker.expires']}"/></th>
                    <th></th>
                </tr></thead>
                <tbody>
                <c:forEach items="${trainingCerts}" var="c">
                    <tr class="${c.active or c.pending ? '' : 'inactive'}">
                        <td><c:out value="${ui:local(t, c.trainingName)}"/></td>
                        <td><c:out value="${c.trainedOnText}"/></td>
                        <td><c:out value="${empty c.scoreText ? '—' : c.scoreText.concat('%')}"/></td>
                        <td><%@ include file="/WEB-INF/jspf/training-status.jspf" %></td>
                        <td><c:out value="${empty c.expiresOnText ? '—' : c.expiresOnText}"/></td>
                        <td class="worker-open"><a class="text-link" href="<c:url value='/trainings/cert'><c:param name='id' value='${c.certId}'/></c:url>"><c:out value="${t['worker.view']}"/><ic:icon name="chevron-right"/></a></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
            </div>
        </c:otherwise>
    </c:choose>
</section>

<div class="cert-grid worker-grid">
    <section class="cert-card">
        <h2 class="cert-card-head"><ic:icon name="history"/><c:out value="${t['worker.history']}"/></h2>
        <c:choose>
            <c:when test="${empty history}">
                <p class="hint cert-card-text"><c:out value="${t['worker.noHistory']}"/></p>
            </c:when>
            <c:otherwise>
                <div class="table-wrap worker-table">
                <table class="data">
                    <thead>
                    <tr>
                        <th><c:out value="${t['certs.section']}"/></th>
                        <th><c:out value="${t['certs.level']}"/></th>
                        <th><c:out value="${t['common.status']}"/></th>
                        <th><c:out value="${t['certs.assessedOn']}"/></th>
                        <th></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach items="${history}" var="c">
                        <tr>
                            <td><c:out value="${c.lineName}"/>: <c:out value="${c.sectionName}"/></td>
                            <td><strong><c:out value="${c.levelCode}"/></strong></td>
                            <td><%@ include file="/WEB-INF/jspf/cert-status.jspf" %></td>
                            <td><c:out value="${ui:ampm(t, c.assessedAtText)}"/></td>
                            <td class="worker-open"><a class="text-link" href="<c:url value='/certs/cert'><c:param name='id' value='${c.certId}'/></c:url>"><c:out value="${t['worker.view']}"/><ic:icon name="chevron-right"/></a></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
                </div>
            </c:otherwise>
        </c:choose>
    </section>
    <%-- Days worked per section, last 12 months (complete rosters, marked present). --%>
    <section class="cert-card">
        <h2 class="cert-card-head"><ic:icon name="calendar-days"/><c:out value="${t['worker.experience']}"/></h2>
        <c:choose>
            <c:when test="${empty daysWorked}"><p class="hint cert-card-text"><c:out value="${t['worker.noExperience']}"/></p></c:when>
            <c:otherwise>
                <div class="worker-table">
                    <c:set var="dwNoHeading" value="${true}"/>
                    <%@ include file="/WEB-INF/jspf/days-worked.jspf" %>
                </div>
            </c:otherwise>
        </c:choose>
    </section>
</div>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
