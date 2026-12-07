<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Plant structure overview (ADMIN): every line, sublines indented under their line.
     Filters: model, part type. Sort: any heading (or the "Sort by" boxes, easier on
     touch screens), A to Z or Z to A; sublines are sorted within their line.
     Sublines show their parent's model / part type in grey when they have none of their own.
     A line shown only because a subline under it matches the filter is greyed ("context"). --%>
<c:set var="pageTitle" value="${t['structure.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><ic:icon name="network"/><c:out value="${t['structure.title']}"/></h1>
<p class="lead"><c:out value="${t['structure.intro']}"/></p>
<%-- "+ Add line" replaces the Structure import button (owner, 2026-12-05; the import stays in
     the menu). "Print layouts" prints the layout of every active line the filters show. --%>
<p class="button-row">
    <button type="button" class="button" data-open-dialog="add-line-dialog">+ <c:out value="${t['structure.addLine']}"/></button>
    <a class="button secondary" href="<c:url value='/admin/structure/layouts'><c:param name='area' value='${area}'/><c:param name='model' value='${model}'/><c:param name='part' value='${part}'/><c:param name='sort' value='${sort}'/><c:param name='dir' value='${asc ? "asc" : "desc"}'/></c:url>"><ic:icon name="clipboard-check"/><c:out value="${t['layoutPrint.button']}"/></a>
</p>
<dialog class="popup popup-small" id="add-line-dialog" aria-labelledby="add-line-title">
    <h2 id="add-line-title"><c:out value="${t['structure.addLine']}"/></h2>
    <form method="post" action="<c:url value='/admin/structure'/>" class="form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <label for="newLineName"><c:out value="${t['common.name']}"/></label>
        <input id="newLineName" name="name" type="text" maxlength="100" required>
        <label for="newLineParent"><c:out value="${t['structure.addLineParent']}"/></label>
        <select id="newLineParent" name="parent" data-line-parent>
            <option value=""><c:out value="${t['structure.addLineMain']}"/></option>
            <c:forEach items="${parentChoices}" var="pl">
                <option value="${pl.lineId}"><c:forEach begin="1" end="${pl.depth}">&nbsp;&nbsp;&nbsp;</c:forEach><c:out value="${pl.name}"/></option>
            </c:forEach>
        </select>
        <label for="newLineArea"><c:out value="${t['structure.area']}"/></label>
        <select id="newLineArea" name="area">
            <option value=""><c:out value="${t['structure.noArea']}"/></option>
            <c:forEach items="${view.areas}" var="a">
                <c:if test="${a.active}"><option value="<c:out value='${a.areaId}'/>"><c:out value="${a.name}"/></option></c:if>
            </c:forEach>
        </select>
        <%-- Models and part type: main lines only (a subline shows its main line's). --%>
        <div data-main-only>
            <fieldset class="model-list">
                <legend><c:out value="${t['structure.model']}"/></legend>
                <c:forEach items="${allModels}" var="m">
                    <label class="check"><input type="checkbox" name="model" value="<c:out value='${m}'/>"><c:out value="${m}"/></label>
                </c:forEach>
                <label for="newLineModel"><c:out value="${t['structure.addModel']}"/></label>
                <input id="newLineModel" name="newModel" type="text" maxlength="30" placeholder="<c:out value="${t['structure.addModelHint']}"/>">
            </fieldset>
            <label for="newLinePart"><c:out value="${t['structure.partType']}"/></label>
            <input id="newLinePart" name="partType" type="text" maxlength="30">
        </div>
        <p class="hint" data-sub-only hidden><c:out value="${t['structure.labelsSubline']}"/></p>
        <p class="hint"><c:out value="${t['structure.addLineHelp']}"/></p>
        <div class="certify-actions">
            <button type="submit" class="button"><c:out value="${t['structure.addLine']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>
<script src="<c:url value='/js/open-dialog.js'/>" defer></script>
<script src="<c:url value='/js/add-line.js'/>" defer></script>

<c:choose>
    <c:when test="${view.total == 0}">
        <p class="notice"><c:out value="${t['structure.noLines']}"/></p>
    </c:when>
    <c:otherwise>
        <form method="get" action="<c:url value='/admin/structure'/>" class="form filters">
            <%-- Area (owner, 2026-12-01): a subline left blank follows the line above. --%>
            <div>
                <label for="area"><c:out value="${t['structure.area']}"/></label>
                <select id="area" name="area">
                    <option value=""><c:out value="${t['structure.all']}"/></option>
                    <c:forEach items="${view.areas}" var="a">
                        <option value="<c:out value='${a.areaId}'/>" ${area == a.areaId.toString() ? 'selected' : ''}><c:out value="${a.name}"/></option>
                    </c:forEach>
                    <option value="none" ${area == 'none' ? 'selected' : ''}><c:out value="${t['structure.noArea']}"/></option>
                </select>
            </div>
            <div>
                <label for="model"><c:out value="${t['structure.model']}"/></label>
                <select id="model" name="model">
                    <option value=""><c:out value="${t['structure.all']}"/></option>
                    <c:forEach items="${view.models}" var="m">
                        <option value="<c:out value='${m}'/>" ${fn:toLowerCase(m) == fn:toLowerCase(model) ? 'selected' : ''}><c:out value="${m}"/></option>
                    </c:forEach>
                </select>
            </div>
            <div>
                <label for="part"><c:out value="${t['structure.partType']}"/></label>
                <select id="part" name="part">
                    <option value=""><c:out value="${t['structure.all']}"/></option>
                    <c:forEach items="${view.partTypes}" var="p">
                        <option value="<c:out value='${p}'/>" ${fn:toLowerCase(p) == fn:toLowerCase(part) ? 'selected' : ''}><c:out value="${p}"/></option>
                    </c:forEach>
                </select>
            </div>
            <div>
                <label for="sort"><c:out value="${t['structure.sortBy']}"/></label>
                <select id="sort" name="sort">
                    <c:forEach items="${sortKeys}" var="k">
                        <option value="${k}" ${k == sort ? 'selected' : ''}><c:out value="${t['structure.col.'.concat(k)]}"/></option>
                    </c:forEach>
                </select>
            </div>
            <div>
                <label for="dir"><c:out value="${t['structure.order']}"/></label>
                <select id="dir" name="dir">
                    <option value="asc" ${asc ? 'selected' : ''}><c:out value="${t['structure.asc']}"/></option>
                    <option value="desc" ${asc ? '' : 'selected'}><c:out value="${t['structure.desc']}"/></option>
                </select>
            </div>
            <button type="submit" class="button"><c:out value="${t['structure.apply']}"/></button>
            <c:if test="${not empty model or not empty part or not empty area}">
                <a class="button secondary" href="<c:url value='/admin/structure'><c:param name='sort' value='${sort}'/><c:param name='dir' value='${asc ? "asc" : "desc"}'/></c:url>"><c:out value="${t['structure.clearFilters']}"/></a>
            </c:if>
        </form>

        <c:set var="shown" value="0"/>
        <c:forEach items="${lines}" var="l"><c:if test="${not l.context}"><c:set var="shown" value="${shown + 1}"/></c:if></c:forEach>
        <p class="hint"><c:out value="${ui:fmt2(t, 'structure.showing', shown, view.total)}"/></p>

        <c:choose>
            <c:when test="${empty lines}">
                <p class="notice"><c:out value="${t['structure.noMatch']}"/></p>
            </c:when>
            <c:otherwise>
                <table class="data">
                    <thead>
                    <tr>
                        <c:forEach items="${sortKeys}" var="k">
                            <th aria-sort="${sort == k ? (asc ? 'ascending' : 'descending') : 'none'}">
                                <a class="sort-link" href="<c:url value='/admin/structure'><c:param name='area' value='${area}'/><c:param name='model' value='${model}'/><c:param name='part' value='${part}'/><c:param name='sort' value='${k}'/><c:param name='dir' value='${sort == k and asc ? "desc" : "asc"}'/></c:url>"><c:out value="${t['structure.col.'.concat(k)]}"/></a>
                            </th>
                        </c:forEach>
                        <th><c:out value="${t['structure.area']}"/></th>
                        <th class="num"><c:out value="${t['structure.sections']}"/></th>
                        <th><c:out value="${t['layout.column']}"/></th>
                        <th><c:out value="${t['common.status']}"/></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach items="${lines}" var="l">
                        <tr class="${l.active ? '' : 'inactive'} ${l.context ? 'context' : ''}">
                            <td class="depth-${l.depth > 3 ? 3 : l.depth}">
                                <a href="<c:url value='/admin/line'><c:param name='id' value='${l.lineId}'/></c:url>"><c:out value="${l.name}"/></a>
                            </td>
                            <td class="${l.depth > 0 ? 'muted' : ''}"><c:out value="${l.shownModelsText}"/></td>
                            <td class="${l.depth > 0 ? 'muted' : ''}"><c:out value="${l.shownPartType}"/></td>
                            <td class="${l.depth > 0 ? 'muted' : ''}"><c:out value="${empty view.areaNames[l.lineId] ? '-' : view.areaNames[l.lineId]}"/></td>
                            <td class="num"><c:out value="${l.sectionCount}"/></td>
                            <%-- Layout picture uploaded? (owner, 2026-12-01) Opens the line's layout part. --%>
                            <td><a href="<c:url value='/admin/line'><c:param name='id' value='${l.lineId}'/></c:url>#layout"><c:choose>
                                <c:when test="${withLayout.contains(l.lineId)}"><span class="badge green"><c:out value="${t['layout.uploadedYes']}"/></span></c:when>
                                <c:when test="${not empty sharedLayout[l.lineId]}"><span class="badge blue"><c:out value="${ui:fmt1(t, 'layout.sameAs', sharedLayout[l.lineId])}"/></span></c:when>
                                <c:otherwise><span class="badge grey"><c:out value="${t['layout.uploadedNo']}"/></span></c:otherwise>
                            </c:choose></a></td>
                            <td><c:out value="${l.active ? t['common.active'] : t['common.inactive']}"/></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
                <p class="hint"><c:out value="${t['structure.inheritHint']}"/></p>
            </c:otherwise>
        </c:choose>
    </c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
