<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Worker versatility ranking (Phase 10, owner 2026-12-03; VersatilityService): ACTIVE
     operators ranked by sections they are qualified on (U/O, not expired; an O counts
     VERSATILITY_O_PERCENT of a U), with L and I apart and certifications expiring soon.
     Filters: shift, main line (sublines included), area, name/ID. Next to the training
     matrix in the Reports menu; everyone signed in. Printable (the batch shown). --%>
<c:set var="pageTitle" value="${t['versatility.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="no-print">
    <h1><ic:icon name="award"/><c:out value="${t['versatility.title']}"/></h1>
    <p class="lead"><c:out value="${t['versatility.intro']}"/></p>
    <form method="get" action="<c:url value='/reports/versatility'/>" class="form filters">
        <div>
            <label for="shift"><c:out value="${t['users.col.shift']}"/></label>
            <select id="shift" name="shift">
                <option value=""><c:out value="${t['report.allShifts']}"/></option>
                <c:forEach items="${shifts}" var="s">
                    <option value="<c:out value='${s.code}'/>" ${s.code == shift ? 'selected' : ''}><c:out value="${ui:local(t, s.name)}"/></option>
                </c:forEach>
            </select>
        </div>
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
            <label for="q"><c:out value="${t['versatility.search']}"/></label>
            <input id="q" name="q" type="search" maxlength="60" value="<c:out value='${q}'/>">
        </div>
        <button type="submit" class="button"><c:out value="${t['report.show']}"/></button>
        <button type="button" class="button secondary" data-print><ic:icon name="clipboard-check"/><c:out value="${t['record.printNow']}"/></button>
    </form>
</div>

<article class="report-versatility">
    <header class="record-head">
        <img class="record-logo" src="<c:url value='/img/brand/ajin-usa-logo.svg'/>" alt="AJIN USA">
        <div>
            <h2><c:out value="${t['versatility.title']}"/></h2>
            <p class="section-tags">
                <span class="badge"><c:out value="${ui:fmt1(t, 'versatility.sections', result.sectionCount)}"/></span>
                <span class="badge"><c:out value="${ui:fmt1(t, 'versatility.oWeight', result.weightText)}"/></span>
            </p>
        </div>
    </header>
    <p class="hint"><c:out value="${ui:fmt1(t, 'versatility.note', result.warningDays)}"/></p>

    <c:choose>
        <c:when test="${empty pg.rows}"><p class="notice"><c:out value="${t['versatility.none']}"/></p></c:when>
        <c:otherwise>
            <div class="table-wrap">
            <table class="data versatility-table">
                <thead>
                    <tr>
                        <th class="num" aria-sort="${pg.sort == 'rank' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('rank')}"/>"><c:out value="${t['versatility.col.rank']}"/></a></th>
                        <th class="" aria-sort="${pg.sort == 'id' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('id')}"/>"><c:out value="${t['users.col.id']}"/></a></th>
                        <th class="" aria-sort="${pg.sort == 'name' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('name')}"/>"><c:out value="${t['users.col.name']}"/></a></th>
                        <th><c:out value="${t['users.col.shift']}"/></th>
                        <th class="num" aria-sort="${pg.sort == 'score' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('score')}"/>"><c:out value="${t['versatility.col.score']}"/></a></th>
                        <%-- One column per level, highest first (owner, 2026-12-03: O, U, L, I), the
                             level drawn as its ILUO shape, and what it counts in the score under it
                             (O, L and I: ADMIN settings; U always 1). --%>
                        <th class="num level-col" aria-sort="${pg.sort == 'o' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('o')}"/>"><ic:iluo level="O"/><c:out value="${t['versatility.col.o']}"/></a><span class="col-weight"><c:out value="${ui:fmt1(t, 'versatility.counts', result.weightText)}"/></span></th>
                        <th class="num level-col" aria-sort="${pg.sort == 'u' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('u')}"/>"><ic:iluo level="U"/><c:out value="${t['versatility.col.u']}"/></a><span class="col-weight"><c:out value="${ui:fmt1(t, 'versatility.counts', '1')}"/></span></th>
                        <th class="num level-col" aria-sort="${pg.sort == 'l' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('l')}"/>"><ic:iluo level="L"/><c:out value="${t['versatility.col.l']}"/></a><span class="col-weight"><c:out value="${ui:fmt1(t, 'versatility.counts', result.supervisedWeightText)}"/></span></th>
                        <th class="num level-col" aria-sort="${pg.sort == 'i' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('i')}"/>"><ic:iluo level="I"/><c:out value="${t['versatility.col.i']}"/></a><span class="col-weight"><c:out value="${ui:fmt1(t, 'versatility.counts', result.trainingWeightText)}"/></span></th>
                        <th class="num" aria-sort="${pg.sort == 'expiring' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('expiring')}"/>"><c:out value="${t['versatility.col.expiring']}"/></a></th>
                    </tr>
                </thead>
                <tbody>
                    <c:forEach items="${pg.rows}" var="r">
                        <tr class="${r.none ? 'muted-row' : ''}">
                            <td class="num"><strong><c:out value="${r.rank}"/></strong></td>
                            <td><c:out value="${r.associateId}"/></td>
                            <td><a href="<c:url value='/certs/worker'><c:param name='id' value='${r.employeeId}'/></c:url>"><c:out value="${r.name}"/></a>
                                <c:if test="${r.none}"> <span class="badge yellow"><c:out value="${t['versatility.needsTraining']}"/></span></c:if></td>
                            <td><c:forEach items="${shifts}" var="s"><c:if test="${s.code == r.shiftCode}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach></td>
                            <td class="num"><strong><c:out value="${r.scoreText}"/></strong></td>
                            <td class="num"><c:out value="${r.o}"/></td>
                            <td class="num"><c:out value="${r.u}"/></td>
                            <td class="num"><c:out value="${r.l}"/></td>
                            <td class="num"><c:out value="${r.i}"/></td>
                            <td class="num"><c:if test="${r.expiringSoon > 0}"><span class="badge yellow"><c:out value="${r.expiringSoon}"/></span></c:if></td>
                        </tr>
                    </c:forEach>
                </tbody>
            </table>
            </div>
            <div class="no-print"><%@ include file="/WEB-INF/jspf/pager.jspf" %></div>
        </c:otherwise>
    </c:choose>

    <footer class="record-foot">
        <c:out value="${ui:fmt2(t, 'record.printed', ui:ampm(t, printedAt), user.displayName)}"/>
    </footer>
</article>
<script src="<c:url value='/js/print-button.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
