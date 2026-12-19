<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Printable certification record (owner, 2026-12-01; IATF 16949 7.2): one certification
     (?cert=) or all of a worker's (?worker=), as a TABLE (owner, 2026-12-03), with the signature on the
     assessment and the supervisor's on the approval. "Print" prints it or saves it as PDF
     (browser); the menu, time bar and buttons are not printed. --%>
<c:set var="pageTitle" value="${t['record.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="record-tools no-print">
    <a class="back-link" href="<c:url value='/certs/worker'><c:param name='id' value='${worker.employeeId}'/></c:url>"><ic:icon name="arrow-left"/><c:out value="${worker.lastName}"/>, <c:out value="${worker.firstName}"/></a>
    <c:if test="${single}">
        <a class="button secondary small" href="<c:url value='/certs/record'><c:param name='worker' value='${worker.employeeId}'/></c:url>"><c:out value="${t['record.allOfWorker']}"/></a>
    </c:if>
    <button type="button" class="button" data-print><ic:icon name="clipboard-check"/><c:out value="${t['record.printNow']}"/></button>
</div>

<article class="record record-landscape">
    <header class="record-head">
        <img class="record-logo" src="<c:url value='/img/brand/ajin-usa-logo.svg'/>" alt="AJIN USA">
        <div>
            <h1><c:out value="${t['record.title']}"/></h1>
            <p class="hint"><c:out value="${t['record.subtitle']}"/></p>
        </div>
    </header>

    <dl class="facts record-worker">
        <dt><c:out value="${t['certs.worker']}"/></dt><dd><strong><c:out value="${worker.associateId}"/></strong> &middot; <c:out value="${worker.lastName}"/>, <c:out value="${worker.firstName}"/></dd>
        <c:if test="${not empty worker.department}"><dt><c:out value="${t['users.col.dept']}"/></dt><dd><c:out value="${worker.department}"/></dd></c:if>
        <c:if test="${not empty worker.shiftCode}"><dt><c:out value="${t['users.col.shift']}"/></dt><dd><c:out value="${worker.shiftCode}"/></dd></c:if>
        <c:if test="${not empty worker.hireDateText}"><dt><c:out value="${t['users.col.hired']}"/></dt><dd><c:out value="${worker.hireDateText}"/></dd></c:if>
    </dl>

    <c:if test="${empty certs}"><p class="notice"><c:out value="${t['certs.noCurrent']}"/></p></c:if>

    <%-- One row per certification (owner, 2026-12-03: a table reads better than blocks).
         Printed landscape; the headings repeat on every printed page; a row never splits. --%>
    <c:if test="${not empty certs}">
        <table class="data record-table">
            <thead>
            <tr>
                <th><c:out value="${t['certs.list.col.line']}"/></th>
                <th><c:out value="${t['certs.level']}"/></th>
                <th><c:out value="${t['common.status']}"/></th>
                <th><c:out value="${t['record.ratings']}"/></th>
                <th><c:out value="${t['record.col.assessment']}"/></th>
                <th><c:out value="${t['record.col.decision']}"/></th>
                <th><c:out value="${t['record.col.valid']}"/></th>
                <th><c:out value="${t['record.col.notes']}"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${certs}" var="c">
                <tr>
                    <td><strong><c:out value="${c.lineName}"/></strong>
                        <span class="cell-sub"><c:out value="${c.sectionName}"/><c:if test="${not empty c.sectionStations}"> (<c:out value="${c.sectionStations}"/>)</c:if></span></td>
                    <td><strong><c:out value="${c.levelCode}"/></strong> &middot; <c:out value="${ui:local(t, c.levelName)}"/></td>
                    <td><%@ include file="/WEB-INF/jspf/cert-status.jspf" %></td>
                    <td class="record-ratings">
                        <c:choose>
                            <c:when test="${c.rated}">
                                <c:forEach items="${['quality', 'safety', 'cycle', 'standard']}" var="item" varStatus="st">
                                    <span><c:out value="${t['eval.item.'.concat(item)]}"/>: <strong><c:out value="${t['eval.rating.'.concat(c.ratings[st.index])]}"/></strong></span>
                                </c:forEach>
                            </c:when>
                            <c:otherwise>-</c:otherwise>
                        </c:choose>
                    </td>
                    <%-- Recorded by, when, and the assessment signature (TL, or the SV who recorded it). --%>
                    <td>
                        <c:out value="${c.assessedByName}"/>
                        <span class="cell-sub"><c:out value="${ui:ampm(t, c.assessedAtText)}"/></span>
                        <c:choose>
                            <c:when test="${c.tlSigned}">
                                <img class="signature-img record-sig" alt="<c:out value="${c.assessSignedBySv ? t['sign.svAssess'] : t['sign.tl']}"/>"
                                     src="<c:url value='/certs/signature'><c:param name='id' value='${c.tlSignatureId}'/></c:url>">
                                <span class="cell-sub"><c:out value="${c.assessSignedBySv ? t['sign.svAssess'] : t['sign.tl']}"/>: <c:out value="${c.tlSignedBy}"/></span>
                            </c:when>
                            <c:when test="${c.pending}"><span class="cell-sub"><c:out value="${t['sign.waitingTl']}"/></span></c:when>
                            <c:otherwise><span class="cell-sub"><c:out value="${t['sign.none']}"/></span></c:otherwise>
                        </c:choose>
                    </td>
                    <%-- Approved / rejected by, when, and the supervisor's signature. --%>
                    <td>
                        <c:choose>
                            <c:when test="${not empty c.decidedByName}">
                                <span class="cell-sub"><c:out value="${c.status == 'REJECTED' ? t['certs.rejectedBy'] : t['certs.approvedBy']}"/></span>
                                <c:out value="${c.decidedByName}"/>
                                <span class="cell-sub"><c:out value="${ui:ampm(t, c.decidedAtText)}"/></span>
                                <c:if test="${c.svSigned}">
                                    <img class="signature-img record-sig" alt="<c:out value="${t['sign.sv']}"/>"
                                         src="<c:url value='/certs/signature'><c:param name='id' value='${c.svSignatureId}'/></c:url>">
                                </c:if>
                            </c:when>
                            <c:when test="${c.pending}"><span class="cell-sub"><c:out value="${t['sign.waitingSv']}"/></span></c:when>
                            <c:otherwise>-</c:otherwise>
                        </c:choose>
                    </td>
                    <td class="nowrap">
                        <c:choose>
                            <c:when test="${not empty c.approvedOn}"><c:out value="${c.approvedOnText}"/><span class="cell-sub">&rarr; <c:out value="${c.expiresOnText}"/></span></c:when>
                            <c:otherwise>-</c:otherwise>
                        </c:choose>
                    </td>
                    <td class="record-notes">
                        <c:if test="${not empty c.assessmentNote}"><span><strong><c:out value="${t['certs.note']}"/>:</strong> <c:out value="${c.assessmentNote}"/></span></c:if>
                        <c:if test="${not empty c.decisionNote}"><span><strong><c:out value="${t['certs.decisionNote']}"/>:</strong> <c:out value="${c.decisionNote}"/></span></c:if>
                        <c:if test="${not empty c.voidedByName}"><span><strong><c:out value="${t['certs.voidedBy']}"/>:</strong> <c:out value="${c.voidedByName}"/> &middot; <c:out value="${ui:ampm(t, c.voidedAtText)}"/>
                            &middot; <c:out value="${ui:local(t, c.voidReason)}"/><c:if test="${not empty c.voidNote}"> &middot; <c:out value="${c.voidNote}"/></c:if></span></c:if>
                    </td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
    </c:if>
    <%-- Where on the line (owner, 2026-12-11): each section's line picture with its stations marked
         (CertRecordServlet.places), a picture per printed page. --%>
    <c:forEach items="${places}" var="pl">
        <section class="record-cert record-layout print-new-page">
            <h2><c:out value="${t['certs.whereOnLine']}"/>: <c:out value="${pl.cert.lineName}"/> &middot; <c:out value="${pl.cert.sectionName}"/><c:if test="${not empty pl.cert.sectionStations}"> (<c:out value="${pl.cert.sectionStations}"/>)</c:if></h2>
            <p class="cert-layout-note"><c:out value="${ui:fmt1(t, 'certs.whereOnLineHint', pl.cert.sectionName)}"/></p>
            <c:set var="lay" value="${pl.layout}"/><c:set var="layEdit" value="${false}"/><c:set var="layMark" value="${pl.cert.sectionId}"/>
            <%@ include file="/WEB-INF/jspf/layout-map.jspf" %>
        </section>
    </c:forEach>
    <c:remove var="layMark"/>
    <c:if test="${not empty places}"><script src="<c:url value='/js/layout-map.js'/>" defer></script></c:if>
    <%-- The whole record (not a single certification) ends with days worked per section. --%>
    <c:if test="${not single}">
        <section class="record-cert">
            <%@ include file="/WEB-INF/jspf/days-worked.jspf" %>
        </section>
    </c:if>

    <footer class="record-foot">
        <c:out value="${ui:fmt2(t, 'record.printed', ui:ampm(t, printedAt), user.displayName)}"/>
    </footer>
</article>
<script src="<c:url value='/js/print-button.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
