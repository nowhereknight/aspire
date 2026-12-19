<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Printable quality defect record for audits (owner, 2026-12-11): one defect (?id=) or every report kept
     on a line (?line=; a main line with its sublines, only those lines' signatures). Per occurrence: date,
     where found, description, root cause, pictures, the TL / SV signatures (line, shift, role, who, when,
     the drawing) and the team members' (who, where they worked, when, asked by, the drawing), then who of
     the crews asked has not signed. Landscape, each defect on a new page; browser print / save as PDF. --%>
<c:set var="qGeneral" value="${kind == 'GENERAL'}"/>
<c:set var="pageTitle" value="${empty lineRecord ? (qGeneral ? t['floor.generalRecordTitle'] : t['quality.recordTitle']) : ui:fmt1(t, qGeneral ? 'floor.generalLineRecordTitle' : 'quality.lineRecordTitle', lineRecord.lineName)}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="record-tools no-print">
    <c:choose>
        <c:when test="${empty lineRecord}">
            <a class="back-link" href="<c:url value='/quality/defect'><c:param name='id' value='${defects[0].defectId}'/></c:url>"><ic:icon name="arrow-left"/><c:out value="${defects[0].general ? defects[0].title : t['quality.type.'.concat(defects[0].typeCode)]}"/></a>
        </c:when>
        <c:otherwise>
            <a class="back-link" href="<c:url value='/quality'/>"><ic:icon name="arrow-left"/><c:out value="${t['quality.title']}"/></a>
        </c:otherwise>
    </c:choose>
    <button type="button" class="button" data-print><ic:icon name="printer"/><c:out value="${t['record.printNow']}"/></button>
</div>

<article class="record record-landscape quality-record">
    <header class="record-head">
        <img class="record-logo" src="<c:url value='/img/brand/ajin-usa-logo.svg'/>" alt="AJIN USA">
        <div>
            <h1><c:out value="${pageTitle}"/></h1>
            <p class="hint"><c:out value="${qGeneral ? t['floor.generalRecordSubtitle'] : t['quality.recordSubtitle']}"/></p>
            <c:if test="${not empty lineRecord}">
                <p class="hint"><c:out value="${ui:fmt1(t, 'quality.lineRecordCovers', fn:join(lineRecord.lineNames.toArray(), ', '))}"/></p>
            </c:if>
        </div>
    </header>

    <c:if test="${empty defects}"><p class="notice"><c:out value="${t['quality.noneForLine']}"/></p></c:if>

    <c:forEach items="${defects}" var="d" varStatus="ds">
        <section class="quality-record-defect ${ds.index > 0 ? 'print-new-page' : ''}">
            <h2><c:out value="${d.general ? d.title : t['quality.type.'.concat(d.typeCode)]}"/> <span class="hint inline">#<c:out value="${d.defectId}"/></span>
                <c:if test="${d.discarded}"><span class="badge grey"><c:out value="${t['quality.discardedBadge']}"/></span></c:if></h2>
            <dl class="facts">
                <c:choose><c:when test="${d.general}"><c:if test="${d.critical}"><dt><c:out value="${t['quality.criticalBadge']}"/></dt><dd><c:out value="${t['common.yes']}"/></dd></c:if></c:when>
                <c:otherwise><dt><c:out value="${t['quality.category']}"/></dt><dd><c:out value="${t['quality.cat.'.concat(d.categoryCode)]}"/><c:if test="${d.critical}"> &middot; <strong><c:out value="${t['quality.criticalBadge']}"/></strong></c:if></dd></c:otherwise></c:choose>
                <dt><c:out value="${t['quality.lines']}"/></dt><dd><c:out value="${d.linesText}"/></dd>
                <c:if test="${not empty d.sectionName}">
                    <dt><c:out value="${t['quality.place']}"/></dt><dd><c:out value="${d.sectionLineName}"/>: <c:out value="${d.sectionName}"/><c:if test="${not empty d.stationName}"> &middot; <c:out value="${d.stationName}"/></c:if></dd>
                </c:if>
                <dt><c:out value="${t['quality.recordedOn']}"/></dt><dd><c:out value="${d.createdByName}"/> &middot; <c:out value="${ui:ampm(t, d.createdAt)}"/></dd>
                <c:if test="${d.discarded}">
                    <dt><c:out value="${t['quality.discardedBadge']}"/></dt><dd><c:out value="${d.discardedByName}"/> &middot; <c:out value="${ui:ampm(t, d.discardedAt)}"/> &middot; <c:out value="${d.discardNote}"/></dd>
                </c:if>
            </dl>

            <c:forEach items="${d.occurrences}" var="o">
                <div class="quality-record-occ">
                    <h3>
                        <c:choose>
                            <c:when test="${o.discarded}"><c:out value="${t['quality.discardedBadge']}"/></c:when>
                            <c:when test="${o.number > 1}"><c:out value="${ui:fmt1(t, 'quality.recurrenceN', o.number - 1)}"/></c:when>
                            <c:otherwise><c:out value="${t['quality.firstTime']}"/></c:otherwise>
                        </c:choose>
                        &middot; <c:out value="${o.occurredOnText}"/><c:if test="${not empty o.foundAt}"> &middot; <c:out value="${t['quality.found.'.concat(o.foundAt)]}"/></c:if>
                    </h3>
                    <dl class="facts">
                        <dt><c:out value="${t['quality.description']}"/></dt><dd><c:out value="${o.description}"/></dd>
                        <c:if test="${not d.general}"><dt><c:out value="${t['quality.rootCause']}"/></dt><dd><c:out value="${o.rootCause}"/></dd></c:if>
                        <dt><c:out value="${t['quality.recordedOn']}"/></dt><dd><c:out value="${o.recordedByName}"/> &middot; <c:out value="${ui:ampm(t, o.recordedAt)}"/></dd>
                        <c:if test="${o.discarded}">
                            <dt><c:out value="${t['quality.discardedBadge']}"/></dt><dd><c:out value="${o.discardedByName}"/> &middot; <c:out value="${ui:ampm(t, o.discardedAt)}"/> &middot; <c:out value="${o.discardNote}"/></dd>
                        </c:if>
                    </dl>
                    <c:if test="${not empty o.pictureIds}">
                        <div class="quality-record-pics">
                            <c:forEach items="${o.pictureIds}" var="pid">
                                <img src="<c:url value='/quality/picture'><c:param name='id' value='${pid}'/></c:url>" alt="<c:out value="${t['quality.picture']}"/>">
                            </c:forEach>
                        </div>
                    </c:if>

                    <h4><c:out value="${t['quality.leaderSigns']}"/> &middot; <c:out value="${ui:fmt2(t, 'quality.xOfY', o.slotsSigned, o.slotsNeeded)}"/></h4>
                    <table class="data record-table">
                        <thead><tr>
                            <th><c:out value="${t['quality.line']}"/></th>
                            <th><c:out value="${t['quality.shift']}"/></th>
                            <th><c:out value="${t['quality.role']}"/></th>
                            <th><c:out value="${t['quality.signedBy']}"/></th>
                            <th><c:out value="${t['quality.signedAt']}"/></th>
                            <th><c:out value="${t['quality.signature']}"/></th>
                        </tr></thead>
                        <tbody>
                        <c:forEach items="${o.slots}" var="s">
                            <tr>
                                <td><c:out value="${s.lineName}"/></td>
                                <td><c:out value="${ui:local(t, shiftNames[s.shiftCode])}"/></td>
                                <td><c:out value="${t['role.'.concat(s.role)]}"/></td>
                                <c:choose>
                                    <c:when test="${s.signed}">
                                        <td><c:out value="${s.signedByName}"/></td>
                                        <td class="nowrap"><c:out value="${ui:ampm(t, s.signedAt)}"/></td>
                                        <td><img class="signature-img record-sig" alt="<c:out value="${t['quality.signature']}"/>"
                                                 src="<c:url value='/certs/signature'><c:param name='id' value='${s.signatureId}'/></c:url>"></td>
                                    </c:when>
                                    <c:when test="${s.unassigned}">
                                        <td class="hint"><c:out value="${s.role == 'TL' ? t['quality.noTl'] : t['quality.noSv']}"/></td>
                                        <td>-</td><td>-</td>
                                    </c:when>
                                    <c:otherwise>
                                        <td><c:out value="${s.expectedName}"/></td>
                                        <td class="hint"><c:out value="${t['quality.notSigned']}"/></td>
                                        <td>-</td>
                                    </c:otherwise>
                                </c:choose>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>

                    <h4><c:out value="${t['quality.workerSigns']}"/> &middot; <c:out value="${ui:fmt1(t, 'quality.nSigned', o.workersSigned)}"/></h4>
                    <c:choose>
                        <c:when test="${empty o.workerSigns}"><p class="hint"><c:out value="${t['quality.nobodySigned']}"/></p></c:when>
                        <c:otherwise>
                            <table class="data record-table">
                                <thead><tr>
                                    <th><c:out value="${t['quality.teamMember']}"/></th>
                                    <th><c:out value="${t['quality.workedOn']}"/></th>
                                    <th><c:out value="${t['quality.signedAt']}"/></th>
                                    <th><c:out value="${t['quality.signature']}"/></th>
                                </tr></thead>
                                <tbody>
                                <c:forEach items="${o.workerSigns}" var="w">
                                    <tr>
                                        <td><strong><c:out value="${w.name}"/></strong><span class="cell-sub"><c:out value="${w.associateId}"/></span></td>
                                        <td><c:out value="${w.lineName}"/><span class="cell-sub"><c:out value="${w.workDate}"/> &middot; <c:out value="${ui:local(t, shiftNames[w.shiftCode])}"/></span></td>
                                        <td class="nowrap"><c:out value="${ui:ampm(t, w.signedAt)}"/><span class="cell-sub"><c:out value="${ui:fmt1(t, 'quality.askedBy', w.requestedByName)}"/></span></td>
                                        <td><img class="signature-img record-sig" alt="<c:out value="${t['quality.signature']}"/>"
                                                 src="<c:url value='/quality/signature'><c:param name='id' value='${w.signId}'/></c:url>"></td>
                                    </tr>
                                </c:forEach>
                                </tbody>
                            </table>
                        </c:otherwise>
                    </c:choose>
                    <c:if test="${not empty o.toSign}">
                        <p class="quality-record-missing"><strong><c:out value="${t['quality.stillToSign']}"/>:</strong>
                            <c:forEach items="${o.toSign}" var="p" varStatus="ps"><c:out value="${p.name}"/> (<c:out value="${p.lineName}"/>, <c:out value="${p.workDate}"/> <c:out value="${ui:local(t, shiftNames[p.shiftCode])}"/>)<c:if test="${not ps.last}">; </c:if></c:forEach>
                        </p>
                    </c:if>
                </div>
            </c:forEach>
        </section>
    </c:forEach>

    <footer class="record-foot">
        <c:out value="${ui:fmt2(t, 'record.printed', ui:ampm(t, printedAt), user.displayName)}"/>
    </footer>
</article>
<script src="<c:url value='/js/print-button.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
