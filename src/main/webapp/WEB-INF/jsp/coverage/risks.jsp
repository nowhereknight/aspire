<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Single points of failure (Phase 5): critical sections whose qualified headcount per
     shift (every active U/O certification, whoever is at work today) is below the
     section's minimum. Filters, sortable headings and batches (owner, 2026-12-04;
     RisksServlet): show (below minimum / all), below minimum on a shift, area, line,
     search. Lists send themselves (js/auto-submit.js); the button is for the search box. --%>
<c:set var="pageTitle" value="${t['nav.risks']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><ic:icon name="shield-alert"/><c:out value="${t['nav.risks']}"/></h1>
<p class="lead"><c:out value="${t['risks.intro']}"/></p>

<p class="${risks.shortCount > 0 ? 'error' : 'notice'}">
    <c:out value="${risks.shortCount > 0 ? ui:fmt2(t, 'risks.shortCount', risks.shortCount, fn:length(risks.rows)) : ui:fmt1(t, 'risks.allGood', fn:length(risks.rows))}"/>
</p>

<form method="get" action="<c:url value='/coverage/risks'/>" class="form filters" data-auto-submit>
    <div>
        <label for="show"><c:out value="${t['risks.showLabel']}"/></label>
        <select id="show" name="show">
            <option value="short" ${onlyShort ? 'selected' : ''}><c:out value="${t['risks.showShortOpt']}"/></option>
            <option value="all" ${onlyShort ? '' : 'selected'}><c:out value="${t['risks.showAllOpt']}"/></option>
        </select>
    </div>
    <c:if test="${onlyShort}">
        <div>
            <label for="shift"><c:out value="${t['risks.shortOn']}"/></label>
            <select id="shift" name="shift">
                <option value=""><c:out value="${t['risks.anyShift']}"/></option>
                <c:forEach items="${risks.shifts}" var="s">
                    <option value="<c:out value='${s.code}'/>" ${s.code == shift ? 'selected' : ''}><c:out value="${ui:local(t, s.name)}"/></option>
                </c:forEach>
            </select>
        </div>
    </c:if>
    <div>
        <label for="area"><c:out value="${t['versatility.area']}"/></label>
        <select id="area" name="area">
            <option value=""><c:out value="${t['versatility.allAreas']}"/></option>
            <c:forEach items="${areas}" var="a">
                <option value="${a.areaId}" ${a.areaId == areaId ? 'selected' : ''}><c:out value="${a.name}"/></option>
            </c:forEach>
        </select>
    </div>
    <div>
        <label for="line"><c:out value="${t['versatility.line']}"/></label>
        <select id="line" name="line">
            <option value=""><c:out value="${t['report.allLines']}"/></option>
            <c:forEach items="${lines}" var="l">
                <option value="${l.lineId}" ${l.lineId == lineId ? 'selected' : ''}><c:out value="${l.name}"/></option>
            </c:forEach>
        </select>
    </div>
    <div>
        <label for="q"><c:out value="${t['risks.search']}"/></label>
        <input id="q" name="q" type="search" maxlength="60" value="<c:out value='${q}'/>">
    </div>
    <button type="submit" class="button"><c:out value="${t['report.show']}"/></button>
</form>

<c:choose>
    <c:when test="${empty pg.rows}"><p class="notice"><c:out value="${t['risks.none']}"/></p></c:when>
    <c:otherwise>
    <div class="table-wrap">
    <table class="data">
        <thead>
        <tr>
            <th aria-sort="${pg.sort == 'line' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('line')}"/>"><c:out value="${t['structure.col.name']}"/></a></th>
            <th aria-sort="${pg.sort == 'section' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('section')}"/>"><c:out value="${t['certs.section']}"/></a></th>
            <th class="num" aria-sort="${pg.sort == 'min' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('min')}"/>"><c:out value="${t['risks.minimum']}"/></a></th>
            <c:forEach items="${risks.shifts}" var="sh" varStatus="st">
                <c:set var="sk" value="s${st.index}"/>
                <th class="num" aria-sort="${pg.sort == sk ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl(sk)}"/>"><c:out value="${ui:local(t, sh.name)}"/></a></th>
            </c:forEach>
            <th class="num" aria-sort="${pg.sort == 'noshift' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('noshift')}"/>"><c:out value="${t['risks.noShift']}"/></a></th>
            <th class="num" aria-sort="${pg.sort == 'gap' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('gap')}"/>"><c:out value="${t['risks.gap']}"/></a></th>
            <th></th>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${pg.rows}" var="r">
            <tr>
                <td><c:out value="${r.lineName}"/></td>
                <td><c:out value="${r.sectionName}"/><c:if test="${not empty r.stations}"> <span class="stations">(<c:out value="${r.stations}"/>)</span></c:if>
                    <%-- Trainings the stations need (owner, 2026-12-10): only holders are counted. --%>
                    <c:if test="${not empty r.trainings}"><br><span class="badge tag-training" title="<c:out value="${t['coverage.trainingCounted']}"/>"><ic:icon name="graduation-cap"/><c:forEach items="${r.trainings}" var="tr" varStatus="st"><c:if test="${not st.first}">, </c:if><c:out value="${ui:local(t, tr)}"/></c:forEach></span></c:if></td>
                <td class="num"><c:out value="${r.minQualified}"/></td>
                <c:forEach items="${r.perShift}" var="n">
                    <td class="num"><span class="badge ${n[0] < r.minQualified ? 'red' : 'green'}"><c:out value="${n[0]}"/></span>
                        <c:if test="${n[1] > 0}"><br><span class="hint inline warn-text"><c:out value="${ui:fmt1(t, 'risks.expiringSoon', n[1])}"/></span></c:if></td>
                </c:forEach>
                <td class="num"><c:out value="${r.noShift}"/></td>
                <td class="num"><c:if test="${r.worstGap > 0}"><strong><c:out value="${r.worstGap}"/></strong></c:if></td>
                <td><a class="button secondary small" href="<c:url value='/coverage'><c:param name='section' value='${r.sectionId}'/></c:url>"><c:out value="${t['coverage.findCover']}"/></a></td>
            </tr>
        </c:forEach>
        </tbody>
    </table>
    </div>
    <%@ include file="/WEB-INF/jspf/pager.jspf" %>
    <p class="hint"><c:out value="${t['risks.howCounted']}"/></p>
    </c:otherwise>
</c:choose>

<script src="<c:url value='/js/auto-submit.js'/>" defer></script>
<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
