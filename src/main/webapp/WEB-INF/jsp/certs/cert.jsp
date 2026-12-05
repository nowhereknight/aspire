<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One certification (every role can look). Approve / reject (SV of the worker's line
     and shift) and void (SV or Quality) appear only for those allowed; the server
     checks again when the form is sent. --%>
<c:set var="pageTitle" value="${t['certs.certTitle']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/certs/worker'><c:param name='id' value='${c.employeeId}'/></c:url>"><ic:icon name="arrow-left"/><c:out value="${c.employeeName}"/></a></p>
<h1><c:out value="${t['certs.certTitle']}"/>: <c:out value="${c.sectionName}"/></h1>
<p><a class="button secondary small" href="<c:url value='/certs/record'><c:param name='cert' value='${c.certId}'/></c:url>"><ic:icon name="clipboard-check"/><c:out value="${t['record.print']}"/></a></p>

<dl class="facts">
    <dt><c:out value="${t['certs.worker']}"/></dt><dd><c:out value="${c.associateId}"/> &middot; <c:out value="${c.employeeName}"/></dd>
    <dt><c:out value="${t['structure.col.name']}"/></dt><dd><c:out value="${c.lineName}"/></dd>
    <dt><c:out value="${t['certs.section']}"/></dt><dd><c:out value="${c.sectionName}"/><c:if test="${not empty c.sectionStations}"> <span class="stations">(<c:out value="${c.sectionStations}"/>)</span></c:if></dd>
    <dt><c:out value="${t['certs.level']}"/></dt><dd><strong><c:out value="${c.levelCode}"/></strong> &middot; <c:out value="${ui:local(t, c.levelName)}"/></dd>
    <dt><c:out value="${t['common.status']}"/></dt><dd><%@ include file="/WEB-INF/jspf/cert-status.jspf" %></dd>
    <dt><c:out value="${t['certs.assessedBy']}"/></dt><dd><c:out value="${c.assessedByName}"/> &middot; <c:out value="${ui:ampm(t, c.assessedAtText)}"/></dd>
    <%-- The four ratings given with the assessment (none on assessments made before 2026-11-30). --%>
    <c:if test="${c.rated}">
        <c:forEach items="${['quality', 'safety', 'cycle', 'standard']}" var="item" varStatus="st">
            <dt><c:out value="${t['eval.item.'.concat(item)]}"/></dt>
            <dd><span class="badge ${c.ratings[st.index] == 'GOOD' ? 'green' : (c.ratings[st.index] == 'NEEDS_WORK' ? 'red' : 'grey')}"><c:out value="${t['eval.rating.'.concat(c.ratings[st.index])]}"/></span></dd>
        </c:forEach>
    </c:if>
    <c:if test="${not empty c.assessmentNote}">
        <dt><c:out value="${t['certs.note']}"/></dt><dd><c:out value="${c.assessmentNote}"/></dd>
    </c:if>
    <c:if test="${not empty c.decidedByName}">
        <dt><c:out value="${c.status == 'REJECTED' ? t['certs.rejectedBy'] : t['certs.approvedBy']}"/></dt>
        <dd><c:out value="${c.decidedByName}"/> &middot; <c:out value="${ui:ampm(t, c.decidedAtText)}"/></dd>
        <c:if test="${not empty c.decisionNote}">
            <dt><c:out value="${t['certs.decisionNote']}"/></dt><dd><c:out value="${c.decisionNote}"/></dd>
        </c:if>
    </c:if>
    <c:if test="${not empty c.approvedOn}">
        <dt><c:out value="${t['certs.approvedOn']}"/></dt><dd><c:out value="${c.approvedOnText}"/></dd>
        <dt><c:out value="${t['certs.expiresOn']}"/></dt><dd><c:out value="${c.expiresOnText}"/></dd>
    </c:if>
    <c:if test="${not empty c.voidedByName}">
        <dt><c:out value="${t['certs.voidedBy']}"/></dt><dd><c:out value="${c.voidedByName}"/> &middot; <c:out value="${ui:ampm(t, c.voidedAtText)}"/></dd>
        <dt><c:out value="${t['certs.voidReason']}"/></dt><dd><c:out value="${ui:local(t, c.voidReason)}"/></dd>
        <c:if test="${not empty c.voidNote}">
            <dt><c:out value="${t['certs.note']}"/></dt><dd><c:out value="${c.voidNote}"/></dd>
        </c:if>
    </c:if>
</dl>

<%-- Signatures (owner, 2026-12-01): team leader on the assessment, supervisor on the approval. --%>
<h2><c:out value="${t['sign.both']}"/></h2>
<%@ include file="/WEB-INF/jspf/cert-signatures.jspf" %>

<%-- The worker's team leader signs an assessment recorded without their signature. --%>
<c:if test="${c.canSignTl}">
    <div class="action-box">
        <%-- Or the supervisor who recorded it (owner, 2026-12-03). --%>
        <h2><c:out value="${user.sv ? t['sign.signSvTitle'] : t['sign.signTlTitle']}"/></h2>
        <p class="hint"><c:out value="${user.sv ? t['sign.signSvHelp'] : t['sign.signTlHelp']}"/></p>
        <form method="post" action="<c:url value='/certs/cert'/>" class="form narrow">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="<c:out value='${c.certId}'/>">
            <input type="hidden" name="action" value="signTl">
            <c:set var="sigLabel" value="${user.sv ? t['sign.svAssess'] : t['sign.tl']}"/>
            <%@ include file="/WEB-INF/jspf/signature-pad.jspf" %>
            <button type="submit" class="button"><c:out value="${t['sign.signTl']}"/></button>
        </form>
    </div>
</c:if>

<%-- Approve / reject. Approving needs the TL's signature first, then the SV signs. --%>
<c:if test="${c.canApprove}">
    <div class="action-box">
        <h2><c:out value="${t['certs.approveTitle']}"/></h2>
        <c:choose>
            <c:when test="${c.tlSigned}">
                <form method="post" action="<c:url value='/certs/cert'/>" class="form narrow">
                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                    <input type="hidden" name="id" value="<c:out value='${c.certId}'/>">
                    <input type="hidden" name="action" value="approve">
                    <label for="approveNote"><c:out value="${t['certs.noteOptional']}"/></label>
                    <textarea id="approveNote" name="note" maxlength="1000"></textarea>
                    <c:set var="sigLabel" value="${t['sign.sv']}"/>
                    <%@ include file="/WEB-INF/jspf/signature-pad.jspf" %>
                    <button type="submit" class="button"><c:out value="${t['certs.approveSign']}"/></button>
                </form>
            </c:when>
            <c:otherwise>
                <p class="notice"><c:out value="${t['cert.tlSignFirst']}"/></p>
            </c:otherwise>
        </c:choose>
        <form method="post" action="<c:url value='/certs/cert'/>" class="form narrow">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="<c:out value='${c.certId}'/>">
            <input type="hidden" name="action" value="reject">
            <label for="rejectNote"><c:out value="${t['certs.rejectWhy']}"/></label>
            <textarea id="rejectNote" name="note" maxlength="1000" required></textarea>
            <button type="submit" class="button secondary"><c:out value="${t['certs.reject']}"/></button>
        </form>
    </div>
</c:if>
<c:if test="${c.pending and not c.canApprove}">
    <p class="hint"><c:out value="${t['certs.waitingApproval']}"/></p>
</c:if>

<%-- Void --%>
<c:if test="${c.canVoid}">
    <div class="action-box danger">
        <h2><c:out value="${t['certs.voidTitle']}"/></h2>
        <p class="hint"><c:out value="${t['certs.voidHelp']}"/></p>
        <form method="post" action="<c:url value='/certs/cert'/>" class="form narrow">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="<c:out value='${c.certId}'/>">
            <input type="hidden" name="action" value="void">
            <label for="reason"><c:out value="${t['certs.voidReason']}"/></label>
            <select id="reason" name="reason" required>
                <option value=""></option>
                <c:forEach items="${reasons}" var="r">
                    <option value="<c:out value='${r.code}'/>"><c:out value="${ui:local(t, r.name)}"/><c:if test="${r.flag}"> *</c:if></option>
                </c:forEach>
            </select>
            <p class="hint"><c:out value="${t['certs.voidNoteHint']}"/></p>
            <label for="voidNote"><c:out value="${t['certs.note']}"/></label>
            <textarea id="voidNote" name="note" maxlength="1000"></textarea>
            <button type="submit" class="button danger"><c:out value="${t['certs.void']}"/></button>
        </form>
    </div>
</c:if>

<c:if test="${c.canSignTl or (c.canApprove and c.tlSigned)}">
    <script src="<c:url value='/js/signature-pad.js'/>" defer></script>
</c:if>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
