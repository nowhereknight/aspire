<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%@ taglib prefix="ic" tagdir="/WEB-INF/tags" %>
<%-- Coverage finder (Phase 5; owner 2026-12-02): pick a LINE; always today and the shift
     running now. Owner's design 2026-12-04: a header panel (line list, date + shift,
     "Currently present" filter), then two panels: the sections of the line and its
     sublines on the left (at-work count, critical ones "n of min at work"), the chosen
     section on the right: qualified operators (U/O) as cards with "Qualification &
     experience" to open, then "With supervision" (L) folded. Choosing a section switches
     the right panel without reloading (js/coverage.js); the address keeps ?section= so
     a reload or a "Find cover" link opens the same one. Order of people: CoverageService. --%>
<c:set var="pageTitle" value="${t['nav.coverage']}"/>
<c:set var="bodyClass" value="fit-screen wide"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1 class="cov-title"><ic:icon name="user-search"/><c:out value="${t['nav.coverage']}"/></h1>

<form method="get" action="<c:url value='/coverage'/>" class="cov-head" data-auto-submit>
    <label for="line"><c:out value="${t['coverage.lineLabel']}"/></label>
    <select id="line" name="line" required>
        <option value=""><c:out value="${t['coverage.pickLineOption']}"/></option>
        <c:forEach items="${lines}" var="l">
            <option value="${l.lineId}" ${l.lineId == lineId ? 'selected' : ''}><c:out value="${l.name}"/></option>
        </c:forEach>
    </select>
    <%-- The section shown on the right is kept when the filter changes (js/coverage.js updates it). --%>
    <input type="hidden" name="section" value="${openSection}" data-cov-section-field>
    <span class="cov-sep" aria-hidden="true"></span>
    <span class="cov-when"><ic:icon name="calendar-days"/><c:out value="${ui:longDate(t, date)}"/><c:if test="${not empty moment.shift}"> &middot; <c:out value="${ui:local(t, moment.shift.name)}"/></c:if></span>
    <label class="cov-present">
        <input type="checkbox" name="present" value="1" ${presentOnly ? 'checked' : ''}>
        <c:out value="${t['coverage.presentOnly']}"/>
    </label>
    <noscript><button type="submit" class="button secondary small"><c:out value="${t['coverage.find']}"/></button></noscript>
</form>

<c:choose>
    <c:when test="${empty lc}">
        <p class="cov-empty"><c:out value="${t['coverage.pickLine']}"/></p>
    </c:when>
    <c:when test="${empty lc.sections}">
        <p class="notice"><c:out value="${t['coverage.noSections']}"/></p>
    </c:when>
    <c:otherwise>
<div class="cov-board">
    <%-- Left: the sections. --%>
    <section class="cov-panel cov-list">
        <div class="cov-panel-head">
            <h2><c:out value="${t['coverage.sectionsTitle']}"/></h2>
            <c:if test="${lc.criticalShort > 0}">
                <span class="cov-alert"><ic:icon name="circle-alert"/><c:out value="${ui:fmt1(t, 'coverage.criticalBelow', lc.criticalShort)}"/></span>
            </c:if>
        </div>
        <div class="cov-list-scroll">
            <c:set var="covLine" value=""/>
            <c:forEach items="${lc.sections}" var="cov">
                <c:if test="${lc.severalLines and cov.line.name != covLine}">
                    <c:set var="covLine" value="${cov.line.name}"/>
                    <h3 class="cov-line-name"><c:out value="${cov.line.name}"/></h3>
                </c:if>
                <c:url var="pickUrl" value="/coverage">
                    <c:param name="line" value="${lineId}"/>
                    <c:param name="section" value="${cov.section.sectionId}"/>
                    <c:if test="${presentOnly}"><c:param name="present" value="1"/></c:if>
                </c:url>
                <a href="${pickUrl}" class="cov-row${cov.section.sectionId == openSection ? ' on' : ''}${cov.underCovered ? ' short' : ''}"
                   data-cov-pick="${cov.section.sectionId}">
                    <ic:icon name="layers"/>
                    <span class="cov-row-name"><c:out value="${cov.section.name}"/></span>
                    <c:if test="${cov.section.critical}"><span class="badge critical"><c:out value="${t['structure.critical']}"/></span></c:if>
                    <c:if test="${cov.needsTraining}"><span class="badge tag-training" title="<c:forEach items="${cov.trainings}" var="tr" varStatus="st"><c:if test="${not st.first}">, </c:if><c:out value="${ui:local(t, tr)}"/></c:forEach>"><ic:icon name="graduation-cap"/><c:out value="${t['coverage.trainingTag']}"/></span></c:if>
                    <span class="cov-row-count"><c:out value="${cov.section.critical or cov.needsTraining
                        ? ui:fmt2(t, 'coverage.atWorkOfMin', cov.qualifiedPresent, cov.section.minQualified)
                        : ui:fmt1(t, 'coverage.atWork', cov.qualifiedPresent)}"/></span>
                </a>
            </c:forEach>
        </div>
    </section>

    <%-- Right: one panel per section, only the chosen one shown. --%>
    <section class="cov-panel cov-detail-wrap">
        <c:forEach items="${lc.sections}" var="cov">
            <div class="cov-detail" data-cov-section="${cov.section.sectionId}" ${cov.section.sectionId == openSection ? '' : 'hidden'}>
                <div class="cov-panel-head">
                    <div>
                        <h2><c:if test="${lc.severalLines}"><span class="cov-detail-line"><c:out value="${cov.line.name}"/>: </span></c:if><c:out value="${cov.section.name}"/></h2>
                        <c:if test="${not empty cov.section.stationNames}"><p class="cov-stations"><c:out value="${cov.section.stationNames}"/></p></c:if>
                        <c:if test="${cov.needsTraining}"><p class="cov-needs"><ic:icon name="graduation-cap"/><c:out value="${t['coverage.needsTraining']}"/>:
                            <c:forEach items="${cov.trainings}" var="tr" varStatus="st"><c:if test="${not st.first}">, </c:if><c:out value="${ui:local(t, tr)}"/></c:forEach></p></c:if>
                    </div>
                    <span class="cov-alert ${cov.underCovered ? '' : (cov.qualifiedPresent > 0 ? 'ok' : 'grey')}">
                        <ic:icon name="${cov.underCovered ? 'circle-alert' : 'user-check'}"/>
                        <c:out value="${cov.section.critical or cov.needsTraining
                            ? ui:fmt2(t, 'coverage.qualifiedAtWorkMin', cov.qualifiedPresent, cov.section.minQualified)
                            : ui:fmt1(t, 'coverage.qualifiedAtWork', cov.qualifiedPresent)}"/>
                    </span>
                </div>

                <h3 class="cov-group" title="<c:out value="${t['coverage.howSorted']}"/>"><ic:icon name="user"/><c:out value="${t['coverage.qualifiedOperators']}"/> (<c:out value="${fn:length(cov.qualified)}"/>)</h3>
                <c:set var="list" value="${cov.qualified}"/>
                <c:set var="emptyText" value="${presentOnly ? t['coverage.noneQualifiedHere'] : t['coverage.noneQualified']}"/>
                <%@ include file="/WEB-INF/jspf/coverage-people.jspf" %>

                <details class="cov-supervised" ${empty cov.qualified and not empty cov.supervised ? 'open' : ''}>
                    <summary><ic:icon name="users"/><span><c:out value="${t['coverage.supervisedTitle']}"/> (<c:out value="${fn:length(cov.supervised)}"/>)</span><ic:icon name="chevron-down"/></summary>
                    <c:set var="list" value="${cov.supervised}"/>
                    <c:set var="emptyText" value="${presentOnly ? t['coverage.noneSupervisedHere'] : t['coverage.noneSupervised']}"/>
                    <%@ include file="/WEB-INF/jspf/coverage-people.jspf" %>
                </details>

                <%-- U/O here but missing a training the stations need (owner, 2026-12-10): not counted. --%>
                <c:if test="${cov.needsTraining and not empty cov.untrained}">
                    <details class="cov-supervised cov-untrained">
                        <summary><ic:icon name="graduation-cap"/><span><c:out value="${t['coverage.untrainedTitle']}"/> (<c:out value="${fn:length(cov.untrained)}"/>)</span><ic:icon name="chevron-down"/></summary>
                        <c:set var="list" value="${cov.untrained}"/>
                        <c:set var="emptyText" value=""/>
                        <%@ include file="/WEB-INF/jspf/coverage-people.jspf" %>
                    </details>
                </c:if>
            </div>
        </c:forEach>
    </section>
</div>
    </c:otherwise>
</c:choose>

<script src="<c:url value='/js/auto-submit.js'/>" defer></script>
<script src="<c:url value='/js/coverage.js'/>" defer></script>
<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
