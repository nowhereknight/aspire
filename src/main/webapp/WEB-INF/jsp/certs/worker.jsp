<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One worker's certifications (every role): current (active, expired, pending) and history.
     "Record assessment" only for a TL/SV who may assess this worker. --%>
<c:set var="pageTitle" value="${worker.lastName}, ${worker.firstName}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/certs'/>"><ic:icon name="arrow-left"/><c:out value="${t['certs.title']}"/></a></p>
<h1><c:out value="${worker.lastName}"/>, <c:out value="${worker.firstName}"/></h1>
<dl class="facts">
    <dt><c:out value="${t['common.employeeId']}"/></dt><dd><c:out value="${worker.associateId}"/></dd>
    <dt><c:out value="${t['users.col.dept']}"/></dt><dd><c:out value="${empty worker.department ? '-' : worker.department}"/></dd>
    <dt><c:out value="${t['users.col.shift']}"/></dt><dd><c:out value="${empty worker.shiftCode ? '-' : worker.shiftCode}"/></dd>
    <dt><c:out value="${t['common.status']}"/></dt><dd><c:out value="${t['status.'.concat(worker.status)]}"/></dd>
</dl>

<p class="button-row">
    <c:if test="${canAssess}">
        <a class="button" href="<c:url value='/certs/assess'><c:param name='employee' value='${worker.employeeId}'/></c:url>"><ic:icon name="badge-check"/><c:out value="${t['certs.recordAssessment']}"/></a>
    </c:if>
    <%-- Printable record with the TL and SV signatures (owner, 2026-12-01). --%>
    <a class="button secondary" href="<c:url value='/certs/record'><c:param name='worker' value='${worker.employeeId}'/></c:url>"><ic:icon name="clipboard-check"/><c:out value="${t['record.print']}"/></a>
</p>

<h2><c:out value="${t['certs.current']}"/></h2>
<c:choose>
    <c:when test="${empty current}">
        <p><c:out value="${t['certs.noCurrent']}"/></p>
    </c:when>
    <c:otherwise>
        <div class="table-wrap">
        <table class="data">
            <thead>
            <tr>
                <th><c:out value="${t['structure.col.name']}"/></th>
                <th><c:out value="${t['certs.section']}"/></th>
                <th><c:out value="${t['certs.level']}"/></th>
                <th><c:out value="${t['common.status']}"/></th>
                <th><c:out value="${t['certs.approvedOn']}"/></th>
                <th><c:out value="${t['certs.expiresOn']}"/></th>
                <th></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${current}" var="c">
                <tr>
                    <td><c:out value="${c.lineName}"/></td>
                    <td><c:out value="${c.sectionName}"/><c:if test="${not empty c.sectionStations}"> <span class="stations">(<c:out value="${c.sectionStations}"/>)</span></c:if></td>
                    <td><strong><c:out value="${c.levelCode}"/></strong> &middot; <c:out value="${ui:local(t, c.levelName)}"/></td>
                    <td><%@ include file="/WEB-INF/jspf/cert-status.jspf" %></td>
                    <td><c:out value="${c.approvedOnText}"/></td>
                    <td><c:out value="${c.expiresOnText}"/></td>
                    <td><a class="button secondary small" href="<c:url value='/certs/cert'><c:param name='id' value='${c.certId}'/></c:url>"><c:out value="${t['certs.open']}"/></a></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        </div>
    </c:otherwise>
</c:choose>

<h2><c:out value="${t['certs.history']}"/></h2>
<c:choose>
    <c:when test="${empty history}">
        <p><c:out value="${t['certs.noHistory']}"/></p>
    </c:when>
    <c:otherwise>
        <div class="table-wrap">
        <table class="data">
            <thead>
            <tr>
                <th><c:out value="${t['structure.col.name']}"/></th>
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
                    <td><c:out value="${c.lineName}"/></td>
                    <td><c:out value="${c.sectionName}"/><c:if test="${not empty c.sectionStations}"> <span class="stations">(<c:out value="${c.sectionStations}"/>)</span></c:if></td>
                    <td><strong><c:out value="${c.levelCode}"/></strong> &middot; <c:out value="${ui:local(t, c.levelName)}"/></td>
                    <td><%@ include file="/WEB-INF/jspf/cert-status.jspf" %></td>
                    <td><c:out value="${ui:ampm(t, c.assessedAtText)}"/></td>
                    <td><a class="button secondary small" href="<c:url value='/certs/cert'><c:param name='id' value='${c.certId}'/></c:url>"><c:out value="${t['certs.open']}"/></a></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        </div>
    </c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/days-worked.jspf" %>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
