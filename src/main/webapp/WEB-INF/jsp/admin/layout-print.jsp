<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Printable layout report (owner, 2026-12-05; ADMIN; LayoutPrintServlet): one page per active
     line, landscape: the layout picture with its station boxes (critical in orange) and the
     line's sections with their stations. ?line= = one line (line page); otherwise the lines the
     structure list shows with the same filters. "Print" prints it or saves it as PDF (browser);
     the menu, time bar and buttons are not printed. --%>
<c:set var="pageTitle" value="${t['layoutPrint.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="record-tools no-print">
    <c:choose>
        <c:when test="${single}">
            <a class="back-link" href="<c:url value='/admin/line'><c:param name='id' value='${singleLineId}'/></c:url>"><ic:icon name="arrow-left"/><c:out value="${pages[0].line.name}"/></a>
        </c:when>
        <c:otherwise>
            <a class="back-link" href="<c:url value='/admin/structure'><c:param name='area' value='${area}'/><c:param name='model' value='${model}'/><c:param name='part' value='${part}'/><c:param name='sort' value='${sort}'/><c:param name='dir' value='${asc ? "asc" : "desc"}'/></c:url>"><ic:icon name="arrow-left"/><c:out value="${t['structure.title']}"/></a>
        </c:otherwise>
    </c:choose>
    <c:if test="${not empty pages}">
        <button type="button" class="button" data-print><ic:icon name="clipboard-check"/><c:out value="${t['record.printNow']}"/></button>
    </c:if>
</div>

<div class="layout-print">
    <header class="record-head">
        <img class="record-logo" src="<c:url value='/img/brand/ajin-usa-logo.svg'/>" alt="AJIN USA">
        <div>
            <h1><c:out value="${single ? ui:fmt1(t, 'layoutPrint.titleLine', pages[0].line.name) : t['layoutPrint.title']}"/></h1>
            <c:if test="${not single}">
                <p class="hint"><c:out value="${ui:fmt2(t, 'layoutPrint.count', fn:length(pages), withPicture)}"/></p>
                <p class="hint">
                    <c:out value="${t['structure.area']}"/>: <c:out value="${empty filterArea ? t['structure.all'] : (filterArea == 'none' ? t['structure.noArea'] : filterArea)}"/>
                    &middot; <c:out value="${t['structure.model']}"/>: <c:out value="${empty filterModel ? t['structure.all'] : filterModel}"/>
                    &middot; <c:out value="${t['structure.partType']}"/>: <c:out value="${empty filterPart ? t['structure.all'] : filterPart}"/>
                </p>
            </c:if>
            <p class="hint"><c:out value="${ui:fmt2(t, 'record.printed', ui:ampm(t, printedAt), user.displayName)}"/></p>
        </div>
    </header>

    <c:if test="${empty pages}">
        <p class="notice"><c:out value="${t['layoutPrint.none']}"/></p>
    </c:if>

    <c:forEach items="${pages}" var="pg" varStatus="ps">
        <section class="layout-print-page">
            <h2><c:out value="${pg.line.name}"/></h2>
            <p class="hint">
                <c:if test="${not empty pg.line.parentName}"><c:out value="${t['structure.parent']}"/>: <c:out value="${pg.line.parentName}"/> &middot; </c:if>
                <c:out value="${t['structure.area']}"/>: <c:out value="${empty pg.areaName ? '-' : pg.areaName}"/>
                &middot; <c:out value="${t['structure.model']}"/>: <c:out value="${empty pg.line.shownModelsText ? '-' : pg.line.shownModelsText}"/>
                &middot; <c:out value="${t['structure.partType']}"/>: <c:out value="${empty pg.line.shownPartType ? '-' : pg.line.shownPartType}"/>
                <c:if test="${not empty pg.layout.sharedFromLine}"> &middot; <c:out value="${ui:fmt1(t, 'layout.sameAs', pg.layout.sharedFromLine.name)}"/></c:if>
            </p>
            <c:choose>
                <c:when test="${empty pg.layout.image}">
                    <p class="notice"><c:out value="${t['layoutPrint.noPicture']}"/></p>
                </c:when>
                <c:otherwise>
                    <c:set var="lay" value="${pg.layout}"/>
                    <c:set var="layEdit" value="${false}"/>
                    <c:remove var="layRoster"/>
                    <%@ include file="/WEB-INF/jspf/layout-map.jspf" %>
                </c:otherwise>
            </c:choose>

            <%-- The line's own sections (a shared picture also lists other lines' sections). --%>
            <table class="data layout-print-table">
                <thead>
                <tr>
                    <th><c:out value="${t['layoutPrint.section']}"/></th>
                    <th><c:out value="${t['layoutPrint.stations']}"/></th>
                </tr>
                </thead>
                <tbody>
                <c:set var="anySection" value="${false}"/>
                <c:forEach items="${pg.layout.sections}" var="sec">
                    <c:if test="${sec.lineId == pg.line.lineId}">
                        <c:set var="anySection" value="${true}"/>
                        <tr>
                            <td><strong><c:out value="${sec.name}"/></strong>
                                <c:if test="${sec.critical}"> <span class="badge critical"><c:out value="${t['structure.critical']}"/></span></c:if>
                                <c:if test="${sec.optional}"> <span class="badge grey"><c:out value="${t['structure.optionalBadge']}"/></span></c:if>
                            </td>
                            <td>
                                <c:forEach items="${pg.layout.stations[sec.sectionId]}" var="st" varStatus="ss">
                                    <span class="nowrap"><c:if test="${st.critical}"><span class="critical-mark" title="<c:out value="${t['structure.critical']}"/>"></span></c:if><c:out value="${st.name}"/></span><c:if test="${not empty pg.layout.image and empty pg.layout.spotOf[st.stationId]}"> <span class="hint inline">(<c:out value="${t['layoutPrint.notMarked']}"/>)</span></c:if><c:if test="${not ss.last}">, </c:if>
                                </c:forEach>
                            </td>
                        </tr>
                    </c:if>
                </c:forEach>
                <c:if test="${not anySection}">
                    <tr><td colspan="2" class="muted"><c:out value="${t['layoutPrint.noSections']}"/></td></tr>
                </c:if>
                </tbody>
            </table>
        </section>
    </c:forEach>
</div>

<script src="<c:url value='/js/layout-map.js'/>" defer></script>
<script src="<c:url value='/js/print-button.js'/>" defer></script>
<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
