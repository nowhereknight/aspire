<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Quality defects (owner, 2026-12-11): every defect, newest first; the latest occurrence's signatures
     (TL / SV, team members). Filters, sortable headings, batches. QUALITY / ADMIN: "+ Record a defect". --%>
<%-- Floor trainings (owner, 2026-12-11): this page lists ONE kind, kind = QUALITY (defects) or GENERAL (?kind=GENERAL). --%>
<c:set var="qGeneral" value="${kind == 'GENERAL'}"/>
<c:set var="pageTitle" value="${qGeneral ? t['floor.generalTitle'] : t['quality.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="page-head">
    <h1><ic:icon name="${qGeneral ? 'hard-hat' : 'clipboard-x'}"/><c:out value="${qGeneral ? t['floor.generalTitle'] : t['quality.title']}"/></h1>
    <div class="page-head-actions">
        <%-- The printable record of a line (owner: per line, for audits): pick a line in the filter first. --%>
        <c:if test="${not empty fline}">
            <a class="button outline" href="<c:url value='/quality/record'><c:param name='line' value='${fline}'/><c:if test="${qGeneral}"><c:param name='kind' value='GENERAL'/></c:if></c:url>"><ic:icon name="printer"/><c:out value="${t['quality.printLine']}"/></a>
        </c:if>
        <c:if test="${canRecord}">
            <a class="button" href="<c:url value='/quality/new'><c:if test="${qGeneral}"><c:param name='kind' value='GENERAL'/></c:if></c:url>"><ic:icon name="plus"/><c:out value="${qGeneral ? t['floor.generalNew'] : t['quality.new']}"/></a>
        </c:if>
    </div>
</div>
<p class="lead"><c:out value="${qGeneral ? t['floor.generalIntro'] : t['quality.intro']}"/></p>
<c:if test="${mineCount > 0}">
    <p class="notice warn"><ic:icon name="pencil"/>
        <c:out value="${ui:fmt1(t, qGeneral ? 'floor.mineCount' : 'quality.mineCount', mineCount)}"/>
        <a href="<c:url value='/quality'><c:param name='show' value='mine'/><c:if test="${qGeneral}"><c:param name='kind' value='GENERAL'/></c:if></c:url>"><c:out value="${t['quality.showMine']}"/></a>
    </p>
</c:if>

<section class="line-card">
    <c:if test="${allCount > 0}">
        <form method="get" action="<c:url value='/quality'/>" class="form filters approvals-filters" data-auto-submit>
            <c:if test="${qGeneral}"><input type="hidden" name="kind" value="GENERAL"></c:if>
            <div>
                <label for="f-q"><c:out value="${t['common.search']}"/></label>
                <input id="f-q" name="q" type="search" value="<c:out value='${fq}'/>" placeholder="<c:out value="${qGeneral ? t['floor.searchHint'] : t['quality.searchHint']}"/>">
            </div>
            <div>
                <label for="f-line"><c:out value="${t['quality.line']}"/></label>
                <select id="f-line" name="line">
                    <option value=""><c:out value="${t['quality.allLines']}"/></option>
                    <c:forEach items="${lines}" var="l">
                        <option value="${l.lineId}" ${l.lineId == fline ? 'selected' : ''}><c:if test="${l.depth > 0}">&nbsp;&nbsp;└ </c:if><c:out value="${l.name}"/></option>
                    </c:forEach>
                </select>
            </div>
            <c:if test="${not qGeneral}">
            <div>
                <label for="f-cat"><c:out value="${t['quality.category']}"/></label>
                <select id="f-cat" name="cat">
                    <option value=""><c:out value="${t['quality.allCategories']}"/></option>
                    <c:forEach items="${categories}" var="cat">
                        <option value="${cat.key}" ${cat.key == fcat ? 'selected' : ''}><c:out value="${t['quality.cat.'.concat(cat.key)]}"/></option>
                    </c:forEach>
                </select>
            </div>
            </c:if>
            <div>
                <label for="f-show"><c:out value="${t['quality.show']}"/></label>
                <select id="f-show" name="show">
                    <option value=""><c:out value="${qGeneral ? t['floor.showAll'] : t['quality.show.all']}"/></option>
                    <option value="mine" ${fshow == 'mine' ? 'selected' : ''}><c:out value="${t['quality.show.mine']}"/></option>
                    <option value="toSign" ${fshow == 'toSign' ? 'selected' : ''}><c:out value="${t['quality.show.toSign']}"/></option>
                    <option value="discarded" ${fshow == 'discarded' ? 'selected' : ''}><c:out value="${t['quality.show.discarded']}"/></option>
                </select>
            </div>
            <input type="hidden" name="sort" value="<c:out value='${pg.sort}'/>">
            <input type="hidden" name="dir" value="${pg.ascending ? 'asc' : 'desc'}">
            <input type="hidden" name="size" value="${pg.size}">
            <button type="submit" class="button"><c:out value="${t['structure.apply']}"/></button>
            <c:if test="${not empty fq or not empty fline or not empty fshow or not empty fcat}">
                <a class="button secondary" href="<c:url value='/quality'><c:if test="${qGeneral}"><c:param name='kind' value='GENERAL'/></c:if></c:url>"><c:out value="${t['approvals.clear']}"/></a>
            </c:if>
        </form>
        <script src="<c:url value='/js/auto-submit.js'/>" defer></script>
    </c:if>
    <c:choose>
        <c:when test="${allCount == 0}"><p class="hint"><c:out value="${qGeneral ? t['floor.generalNone'] : t['quality.none']}"/></p></c:when>
        <c:when test="${empty pg.rows}"><p class="hint"><c:out value="${t['approvals.noMatch']}"/></p></c:when>
        <c:otherwise>
            <table class="data quality-table">
                <thead><tr>
                    <c:forEach items="${qGeneral ? ['type:floor.training','last:floor.lastDate', 'times:floor.rounds'] : ['type:quality.defect','last:quality.lastOccurred', 'times:quality.times']}" var="col">
                        <c:set var="key" value="${fn:substringBefore(col, ':')}"/>
                        <th aria-sort="${pg.sort == key ? (pg.ascending ? 'ascending' : 'descending') : 'none'}">
                            <a class="sort-link" href="<c:out value='${pg.sortUrl(key)}'/>"><c:out value="${t[fn:substringAfter(col, ':')]}"/></a>
                        </th>
                    </c:forEach>
                    <th><c:out value="${t['quality.leaderSigns']}"/></th>
                    <th><c:out value="${t['quality.workerSigns']}"/></th>
                    <th></th>
                </tr></thead>
                <tbody>
                <c:forEach items="${pg.rows}" var="d">
                    <c:set var="o" value="${d.latest}"/>
                    <tr>
                        <td>
                            <strong><c:out value="${d.general ? d.title : t['quality.type.'.concat(d.typeCode)]}"/></strong> <span class="hint inline">#<c:out value="${d.defectId}"/></span>
                            <c:if test="${d.discarded}"><span class="badge grey"><c:out value="${t['quality.discardedBadge']}"/></span></c:if>
                            <c:if test="${d.critical}"> <span class="badge critical"><c:out value="${t['quality.criticalBadge']}"/></span></c:if><br><span class="hint inline"><c:if test="${not d.general}"><c:out value="${t['quality.cat.'.concat(d.categoryCode)]}"/> &middot; </c:if><c:out value="${d.linesText}"/><c:if test="${not empty d.sectionName}"> &middot; <c:out value="${d.sectionName}"/><c:if test="${not empty d.stationName}"> (<c:out value="${d.stationName}"/>)</c:if></c:if></span>
                        </td>
                        <td><c:out value="${d.lastOccurredOnText}"/></td>
                        <td>
                            <c:choose>
                                <c:when test="${d.recurrences == 0}"><span class="badge grey"><c:out value="${d.general ? t['floor.once'] : t['quality.firstTime']}"/></span></c:when>
                                <c:otherwise><span class="badge recur"><ic:icon name="repeat"/><c:out value="${ui:fmt1(t, d.general ? 'floor.repeats' : 'quality.recurrences', d.recurrences)}"/></span></c:otherwise>
                            </c:choose>
                        </td>
                        <td>
                            <c:if test="${not empty o}">
                                <span class="badge ${o.leadersDone ? 'green' : 'pending-approval'}"><c:out value="${ui:fmt2(t, 'quality.xOfY', o.slotsSigned, o.slotsNeeded)}"/></span>
                                <c:if test="${d.mySlotOpen}"><br><span class="hint inline strong-warn"><c:out value="${t['quality.yourSignature']}"/></span></c:if>
                            </c:if>
                        </td>
                        <td>
                            <c:if test="${not empty o}">
                                <c:out value="${ui:fmt1(t, 'quality.nSigned', o.workersSigned)}"/>
                                <c:if test="${o.workersToSign > 0}"><br><span class="badge pending-approval"><c:out value="${ui:fmt1(t, 'quality.nToSign', o.workersToSign)}"/></span></c:if>
                            </c:if>
                        </td>
                        <td><a class="button ${d.mySlotOpen ? '' : 'secondary'} small" href="<c:url value='/quality/defect'><c:param name='id' value='${d.defectId}'/></c:url>"><c:out value="${d.mySlotOpen ? t['quality.sign'] : t['quality.open']}"/></a></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
            <%@ include file="/WEB-INF/jspf/pager.jspf" %>
        </c:otherwise>
    </c:choose>
</section>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
