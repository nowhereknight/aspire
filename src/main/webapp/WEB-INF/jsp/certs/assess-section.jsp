<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Record an assessment, step 1: pick the section (large buttons for floor tablets).
     Only lines this TL/SV leads on the worker's shift (and their sublines). --%>
<c:set var="pageTitle" value="${t['certs.recordAssessment']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/certs/worker'><c:param name='id' value='${worker.employeeId}'/></c:url>"><ic:icon name="arrow-left"/><c:out value="${worker.lastName}"/>, <c:out value="${worker.firstName}"/></a></p>
<h1><ic:icon name="clipboard-pen"/><c:out value="${t['certs.recordAssessment']}"/></h1>
<p class="lead"><c:out value="${ui:fmt2(t, 'certs.chooseSection', worker.associateId, worker.lastName.concat(', ').concat(worker.firstName))}"/></p>

<c:forEach items="${choices}" var="ls">
    <h2><c:out value="${ls.line.name}"/></h2>
    <div class="choices">
        <c:forEach items="${ls.sections}" var="s">
            <a class="button secondary" href="<c:url value='/certs/assess'><c:param name='employee' value='${worker.employeeId}'/><c:param name='section' value='${s.sectionId}'/></c:url>"><c:out value="${s.name}"/><c:if test="${not empty s.stationNames}"> <span class="stations">(<c:out value="${s.stationNames}"/>)</span></c:if></a>
        </c:forEach>
    </div>
</c:forEach>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
