<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Record a quality defect (owner, 2026-12-11; QUALITY / ADMIN): category and type, the lines, an optional
     section and station, the date it happened, where it was found, a description, the possible root cause
     and pictures. Then the TL and SV of each line on each shift sign, and they have the team members
     working on those lines sign on the tablet. --%>
<%-- Floor trainings (owner, 2026-12-11): ?kind=GENERAL = a general training (title, lines, date, description,
     pictures; no category / type, where found, root cause). --%>
<c:set var="qGeneral" value="${kind == 'GENERAL'}"/>
<c:set var="pageTitle" value="${qGeneral ? t['floor.generalNew'] : t['quality.new']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/quality'><c:if test="${qGeneral}"><c:param name='kind' value='GENERAL'/></c:if></c:url>"><ic:icon name="arrow-left"/><c:out value="${qGeneral ? t['floor.generalTitle'] : t['quality.title']}"/></a></p>
<h1><ic:icon name="${qGeneral ? 'hard-hat' : 'clipboard-x'}"/><c:out value="${qGeneral ? t['floor.generalNew'] : t['quality.new']}"/></h1>
<div class="info-box"><ic:icon name="info"/><div><strong><c:out value="${t['quality.howTitle']}"/></strong><p><c:out value="${qGeneral ? t['floor.generalHow'] : t['quality.how']}"/></p></div></div>

<section class="line-card">
    <form method="post" action="<c:url value='/quality/new'/>" enctype="multipart/form-data" class="form quality-form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="kind" value="<c:out value='${kind}'/>">
        <c:set var="qTitle" value="${param.title}"/>
        <c:set var="qfp" value="n"/>
        <c:set var="qCat" value="${param.category}"/>
        <c:set var="qType" value="${param.type}"/>
        <c:set var="qSection" value="${param.section}"/>
        <c:set var="qStation" value="${param.station}"/>
        <c:set var="qKindLater" value="${true}"/>
        <c:set var="qCritical" value="${param.critical == 'Y'}"/>
        <%@ include file="/WEB-INF/jspf/quality-defect-fields.jspf" %>

        <c:set var="qop" value="n"/>
        <c:set var="qOn" value="${param.occurredOn}"/>
        <c:set var="qFound" value="${param.foundAt}"/>
        <c:set var="qDesc" value="${param.description}"/>
        <c:set var="qCause" value="${param.rootCause}"/>
        <c:set var="qKindHere" value="${true}"/>
        <%@ include file="/WEB-INF/jspf/quality-occurrence-fields.jspf" %>

        <label for="q-pics"><ic:icon name="image"/><c:out value="${t['quality.pictures']}"/></label>
        <input id="q-pics" name="pictures" type="file" multiple accept="image/png,image/jpeg">
        <p class="hint"><c:out value="${t['quality.picturesHint']}"/></p>

        <div class="certify-actions">
            <button type="submit" class="button"><ic:icon name="check"/><c:out value="${t['quality.save']}"/></button>
            <a class="button secondary" href="<c:url value='/quality'><c:if test="${qGeneral}"><c:param name='kind' value='GENERAL'/></c:if></c:url>"><c:out value="${t['common.cancel']}"/></a>
        </div>
    </form>
</section>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
