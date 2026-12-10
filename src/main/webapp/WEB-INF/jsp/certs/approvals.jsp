<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Pending assessments, oldest first: SV = to approve or reject; TL = the ones they
     recorded and the ones waiting for their signature; Quality and ADMIN = all (read only).
     Bundles (owner, 2026-12-01): an SV ticks several (TL already signed) and approves them
     with ONE signature; a TL ticks the ones waiting for them and signs them all at once. --%>
<c:set var="pageTitle" value="${t['nav.approvals']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><ic:icon name="clipboard-check"/><c:out value="${t['nav.approvals']}"/></h1>
<p class="lead"><c:out value="${user.sv ? t['certs.approvalsIntro.SV'] : (user.tl ? t['certs.approvalsIntro.TL'] : t['certs.approvalsIntro.all'])}"/></p>

<%-- What the last bundle could not do, and why. --%>
<c:if test="${not empty bundle}">
    <div class="warning" role="alert">
        <strong><c:out value="${ui:fmt1(t, 'cert.bundleFailed', fn:length(bundle.failed))}"/></strong>
        <ul>
            <c:forEach items="${bundle.failed}" var="f">
                <li><c:out value="${f.label}"/>: <c:out value="${ui:msg(t, f.reason)}"/></li>
            </c:forEach>
        </ul>
    </div>
</c:if>

<%-- Who can tick what: an SV the ones they may approve (TL signed); a TL the ones waiting for their signature. --%>
<c:set var="bundleAction" value="${user.sv ? 'approveMany' : (user.tl ? 'signMany' : '')}"/>
<c:set var="tickable" value="${0}"/>
<c:forEach items="${pending}" var="c">
    <c:if test="${(user.sv and c.canApprove and c.tlSigned) or (user.tl and c.canSignTl)}"><c:set var="tickable" value="${tickable + 1}"/></c:if>
</c:forEach>

<%-- Filters (owner, 2026-12-03): text, line, level, what. Lists reload as soon as one is
     changed (js/auto-submit.js); the button is for the text box and keyboards. --%>
<c:if test="${allCount > 0}">
    <form method="get" action="<c:url value='/certs/approvals'/>" class="form filters approvals-filters" data-auto-submit>
        <div>
            <label for="f-q"><c:out value="${t['common.search']}"/></label>
            <input id="f-q" name="q" type="search" value="<c:out value='${fq}'/>" placeholder="<c:out value="${t['approvals.search']}"/>">
        </div>
        <div>
            <label for="f-line"><c:out value="${t['structure.col.name']}"/></label>
            <select id="f-line" name="line">
                <option value=""><c:out value="${t['approvals.allLines']}"/></option>
                <c:forEach items="${lineChoices}" var="lc">
                    <option value="${lc.lineId}" ${lc.lineId == fline ? 'selected' : ''}><c:out value="${lc.name}"/></option>
                </c:forEach>
            </select>
        </div>
        <div>
            <label for="f-level"><c:out value="${t['certs.level']}"/></label>
            <select id="f-level" name="level">
                <option value=""><c:out value="${t['approvals.allLevels']}"/></option>
                <c:forEach items="${levelChoices}" var="lv">
                    <option value="<c:out value='${lv}'/>" ${lv == flevel ? 'selected' : ''}><c:out value="${lv}"/></option>
                </c:forEach>
            </select>
        </div>
        <div>
            <label for="f-state"><c:out value="${t['approvals.show']}"/></label>
            <select id="f-state" name="state">
                <option value=""><c:out value="${t['approvals.state.all']}"/></option>
                <c:if test="${user.sv or user.tl}"><option value="mine" ${fstate == 'mine' ? 'selected' : ''}><c:out value="${t['approvals.state.mine']}"/></option></c:if>
                <option value="waitingTl" ${fstate == 'waitingTl' ? 'selected' : ''}><c:out value="${t['approvals.state.waitingTl']}"/></option>
                <option value="signed" ${fstate == 'signed' ? 'selected' : ''}><c:out value="${t['approvals.state.signed']}"/></option>
            </select>
        </div>
        <input type="hidden" name="sort" value="<c:out value='${pg.sort}'/>">
        <input type="hidden" name="dir" value="${pg.ascending ? 'asc' : 'desc'}">
        <input type="hidden" name="size" value="${pg.size}">
        <button type="submit" class="button"><c:out value="${t['structure.apply']}"/></button>
        <c:if test="${not empty fq or not empty fline or not empty flevel or not empty fstate}">
            <a class="button secondary" href="<c:url value='/certs/approvals'/>"><c:out value="${t['approvals.clear']}"/></a>
        </c:if>
    </form>
    <script src="<c:url value='/js/auto-submit.js'/>" defer></script>
</c:if>

<c:choose>
    <c:when test="${allCount == 0}">
        <p class="notice"><c:out value="${t['certs.noPending']}"/></p>
    </c:when>
    <c:when test="${empty pending}">
        <p class="notice"><c:out value="${t['approvals.noMatch']}"/></p>
    </c:when>
    <c:otherwise>
        <div class="table-wrap">
        <table class="data">
            <thead>
            <tr>
                <c:if test="${tickable > 0}">
                    <th><label class="check"><input type="checkbox" data-select-all="cert" aria-label="<c:out value="${t['cert.selectAll']}"/>"></label></th>
                </c:if>
                <%-- Sortable headings (tap again to reverse). --%>
                <c:forEach items="${['assessed:certs.assessedOn', 'worker:certs.worker', 'line:structure.col.name', 'section:certs.section', 'level:certs.level', 'by:certs.assessedBy']}" var="col">
                    <c:set var="key" value="${fn:substringBefore(col, ':')}"/>
                    <th aria-sort="${pg.sort == key ? (pg.ascending ? 'ascending' : 'descending') : 'none'}">
                        <a class="sort-link" href="<c:out value='${pg.sortUrl(key)}'/>"><c:out value="${t[fn:substringAfter(col, ':')]}"/></a>
                    </th>
                </c:forEach>
                <th><c:out value="${t['sign.assessCol']}"/></th>
                <th></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${pending}" var="c">
                <tr>
                    <c:if test="${tickable > 0}">
                        <td>
                            <c:if test="${(user.sv and c.canApprove and c.tlSigned) or (user.tl and c.canSignTl)}">
                                <input type="checkbox" name="cert" value="${c.certId}" form="bundle-form"
                                       aria-label="<c:out value="${c.employeeName}"/>">
                            </c:if>
                        </td>
                    </c:if>
                    <td><c:out value="${ui:ampm(t, c.assessedAtText)}"/></td>
                    <td><a href="<c:url value='/certs/worker'><c:param name='id' value='${c.employeeId}'/></c:url>"><c:out value="${c.associateId}"/> &middot; <c:out value="${c.employeeName}"/></a></td>
                    <td><c:out value="${c.lineName}"/></td>
                    <td><c:out value="${c.sectionName}"/><c:if test="${not empty c.sectionStations}"> <span class="stations">(<c:out value="${c.sectionStations}"/>)</span></c:if>
                        <%-- Where on the line (owner, 2026-12-10): the line picture, section highlighted. --%>
                        <c:if test="${not empty sectionLayouts[c.sectionId]}">
                            <button type="button" class="text-button cert-layout-open" data-open-dialog="cert-lay-${c.sectionId}"><ic:icon name="map"/><c:out value="${t['certs.showLayout']}"/></button>
                        </c:if></td>
                    <td><strong><c:out value="${c.levelCode}"/></strong> &middot; <c:out value="${ui:local(t, c.levelName)}"/></td>
                    <td><c:out value="${c.assessedByName}"/></td>
                    <td>
                        <c:choose>
                            <c:when test="${c.tlSigned}"><span class="badge green"><c:out value="${t['sign.signed']}"/></span></c:when>
                            <c:otherwise><span class="badge"><c:out value="${t['sign.waitingTl']}"/></span></c:otherwise>
                        </c:choose>
                    </td>
                    <td><a class="button ${c.canApprove or c.canSignTl ? '' : 'secondary'} small" href="<c:url value='/certs/cert'><c:param name='id' value='${c.certId}'/></c:url>"><c:out value="${c.canApprove ? t['certs.review'] : t['certs.open']}"/></a></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        </div>
        <%@ include file="/WEB-INF/jspf/pager.jspf" %>

        <%-- One pop-up per section of this batch with its line picture (owner, 2026-12-10). --%>
        <c:if test="${not empty sectionLayouts}">
            <c:forEach items="${sectionLayouts}" var="sl">
                <c:set var="slRow" value="${null}"/>
                <c:forEach items="${pending}" var="c"><c:if test="${c.sectionId == sl.key and empty slRow}"><c:set var="slRow" value="${c}"/></c:if></c:forEach>
                <dialog class="popup cert-layout-dialog cert-layout" id="cert-lay-${sl.key}" aria-labelledby="cert-lay-title-${sl.key}">
                    <h2 id="cert-lay-title-${sl.key}"><ic:icon name="map"/><c:out value="${slRow.lineName}"/> &middot; <c:out value="${slRow.sectionName}"/></h2>
                    <p class="cert-layout-note"><c:out value="${ui:fmt1(t, 'certs.whereOnLineHint', slRow.sectionName)}"/></p>
                    <c:set var="lay" value="${sl.value}"/><c:set var="layEdit" value="${false}"/><c:set var="layMark" value="${sl.key}"/>
                    <%@ include file="/WEB-INF/jspf/layout-map.jspf" %>
                    <form method="dialog" class="certify-actions">
                        <button type="submit" class="button secondary"><c:out value="${t['common.close']}"/></button>
                    </form>
                </dialog>
            </c:forEach>
            <c:remove var="layMark"/>
            <script src="<c:url value='/js/layout-map.js'/>" defer></script>
            <script src="<c:url value='/js/open-dialog.js'/>" defer></script>
        </c:if>

        <%-- One signature for every ticked row. --%>
        <c:if test="${tickable > 0}">
            <div class="action-box">
                <h2><c:out value="${user.sv ? t['cert.bundleApproveTitle'] : t['cert.bundleSignTitle']}"/></h2>
                <p class="hint"><c:out value="${user.sv ? t['cert.bundleApproveHelp'] : t['cert.bundleSignHelp']}"/></p>
                <form method="post" action="<c:url value='/certs/approvals'/>" class="form narrow" id="bundle-form">
                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                    <input type="hidden" name="action" value="${bundleAction}">
                    <input type="hidden" name="keep" value="<c:out value='${keepQuery}'/>">
                    <c:if test="${user.sv}">
                        <label for="bundleNote"><c:out value="${t['certs.noteOptional']}"/></label>
                        <textarea id="bundleNote" name="note" maxlength="1000"></textarea>
                    </c:if>
                    <c:set var="sigLabel" value="${user.sv ? t['sign.sv'] : t['sign.tl']}"/>
                    <%@ include file="/WEB-INF/jspf/signature-pad.jspf" %>
                    <button type="submit" class="button"><c:out value="${user.sv ? t['cert.bundleApprove'] : t['cert.bundleSign']}"/></button>
                </form>
            </div>
            <script src="<c:url value='/js/signature-pad.js'/>" defer></script>
        </c:if>
    </c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
