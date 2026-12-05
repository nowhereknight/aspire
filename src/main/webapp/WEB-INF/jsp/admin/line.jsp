<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One line (ADMIN): active switch, its sublines and its sections. --%>
<c:set var="pageTitle" value="${line.name}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/admin/structure'/>"><ic:icon name="arrow-left"/><c:out value="${t['structure.title']}"/></a></p>
<h1><c:out value="${line.name}"/></h1>
<c:if test="${not empty line.parentName}">
    <p><c:out value="${t['structure.parent']}"/>:
        <a href="<c:url value='/admin/line'><c:param name='id' value='${line.parentLineId}'/></c:url>"><c:out value="${line.parentName}"/></a></p>
</c:if>

<%-- The line's settings are only SHOWN here; "Edit line" opens a pop-up to change them
     (owner, 2026-12-01: minimal page, same as "Edit section"). --%>
<dl class="facts">
    <dt><c:out value="${t['structure.model']}"/></dt><dd><c:out value="${empty line.shownModelsText ? '-' : line.shownModelsText}"/></dd>
    <dt><c:out value="${t['structure.partType']}"/></dt><dd><c:out value="${empty line.shownPartType ? '-' : line.shownPartType}"/></dd>
    <dt><c:out value="${t['common.status']}"/></dt>
    <dd><span class="badge ${line.active ? 'green' : 'grey'}"><c:out value="${line.active ? t['common.active'] : t['common.inactive']}"/></span></dd>
</dl>
<p class="button-row"><button type="button" class="button secondary small" data-open-dialog="line-dialog"><c:out value="${t['structure.editLine']}"/></button>
    <%-- Layout report of this line (owner, 2026-12-05): picture + sections and stations, printable. --%>
    <a class="button secondary small" href="<c:url value='/admin/structure/layouts'><c:param name='line' value='${line.lineId}'/></c:url>"><ic:icon name="clipboard-check"/><c:out value="${t['layoutPrint.lineButton']}"/></a></p>

<%-- The pop-up: model and part type (main lines only) and active / inactive. --%>
<dialog class="popup popup-small" id="line-dialog" aria-labelledby="line-dialog-title">
    <h2 id="line-dialog-title"><c:out value="${t['structure.editLine']}"/></h2>
    <p class="hint"><c:out value="${line.name}"/></p>
    <form method="post" action="<c:url value='/admin/line'/>" class="form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="id" value="<c:out value='${line.lineId}'/>">
        <input type="hidden" name="action" value="edit">
        <c:choose>
            <c:when test="${empty line.parentLineId}">
                <%-- Models (owner, 2026-12-02): tick from the list of models in use; a new one at the end. --%>
                <fieldset class="model-list">
                    <legend><c:out value="${t['structure.model']}"/></legend>
                    <c:forEach items="${allModels}" var="m">
                        <c:set var="mine" value="${false}"/>
                        <c:forEach items="${line.models}" var="lm"><c:if test="${lm == m}"><c:set var="mine" value="${true}"/></c:if></c:forEach>
                        <label class="check"><input type="checkbox" name="model" value="<c:out value='${m}'/>" ${mine ? 'checked' : ''}>
                            <c:out value="${m}"/></label>
                    </c:forEach>
                    <label for="newModel"><c:out value="${t['structure.addModel']}"/></label>
                    <input id="newModel" name="newModel" type="text" maxlength="30" placeholder="<c:out value="${t['structure.addModelHint']}"/>">
                </fieldset>
                <label for="partType"><c:out value="${t['structure.partType']}"/></label>
                <input id="partType" name="partType" type="text" maxlength="30" value="<c:out value='${line.partType}'/>">
            </c:when>
            <c:otherwise>
                <%-- Subline: model and part type always come from the main line. --%>
                <p class="hint"><c:out value="${t['structure.labelsSubline']}"/></p>
            </c:otherwise>
        </c:choose>
        <label class="check"><input type="checkbox" name="active" value="Y" ${line.active ? 'checked' : ''}>
            <c:out value="${t['structure.lineActive']}"/></label>
        <p class="hint"><c:out value="${t['structure.activeHelp']}"/></p>
        <div class="certify-actions">
            <button type="submit" class="button"><c:out value="${t['common.save']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>
<script src="<c:url value='/js/open-dialog.js'/>" defer></script>

<%-- Roster groups (owner, 2026-12-04; e.g. the ROOF lines): separate main lines filled in one
     go on ONE roster, each with its own line button; one Confirm for all. Main lines only. --%>
<c:if test="${empty line.parentLineId}">
    <section class="roster-group" id="roster-group">
        <h2><c:out value="${t['structure.rosterGroup']}"/></h2>
        <c:choose>
            <c:when test="${not empty groupMembers}">
                <%-- Other lines join this one: it cannot join another group itself. --%>
                <p><c:out value="${t['structure.rosterGroupLead']}"/></p>
                <ul class="chips">
                    <c:forEach items="${groupMembers}" var="gm">
                        <li><a href="<c:url value='/admin/line'><c:param name='id' value='${gm.lineId}'/></c:url>#roster-group"><c:out value="${gm.name}"/></a></li>
                    </c:forEach>
                </ul>
                <p class="hint"><c:out value="${t['structure.rosterGroupLeadHint']}"/></p>
            </c:when>
            <c:otherwise>
                <form method="post" action="<c:url value='/admin/line'/>" class="form inline-form">
                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                    <input type="hidden" name="id" value="<c:out value='${line.lineId}'/>">
                    <input type="hidden" name="action" value="rosterGroup">
                    <label for="group-with"><c:out value="${t['structure.rosterTogetherWith']}"/></label>
                    <select id="group-with" name="with">
                        <option value=""><c:out value="${t['structure.rosterOwn']}"/></option>
                        <c:forEach items="${groupChoices}" var="gc">
                            <option value="${gc.lineId}" ${gc.lineId == groupWith ? 'selected' : ''}><c:out value="${gc.name}"/></option>
                        </c:forEach>
                    </select>
                    <button type="submit" class="button secondary small"><c:out value="${t['common.save']}"/></button>
                </form>
                <p class="hint"><c:out value="${t['structure.rosterGroupHelp']}"/></p>
            </c:otherwise>
        </c:choose>
    </section>
</c:if>


<c:if test="${not empty sublines}">
    <h2><c:out value="${t['structure.sublines']}"/></h2>
    <ul class="chips">
        <c:forEach items="${sublines}" var="s">
            <li class="${s.active ? '' : 'inactive'}"><a href="<c:url value='/admin/line'><c:param name='id' value='${s.lineId}'/></c:url>"><c:out value="${s.name}"/></a></li>
        </c:forEach>
    </ul>
</c:if>

<h2><c:out value="${t['structure.sections']}"/></h2>
<%-- Add a section (owner, 2026-12-02); its name and the rest are then edited on its own page. --%>
<p><button type="button" class="button secondary small" data-open-dialog="add-section-dialog">+ <c:out value="${t['structure.addSection']}"/></button></p>
<dialog class="popup popup-small" id="add-section-dialog" aria-labelledby="add-section-title">
    <h2 id="add-section-title"><c:out value="${t['structure.addSection']}"/></h2>
    <p class="hint"><c:out value="${line.name}"/></p>
    <form method="post" action="<c:url value='/admin/line'/>" class="form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="id" value="<c:out value='${line.lineId}'/>">
        <input type="hidden" name="action" value="addSection">
        <label for="newSectionName"><c:out value="${t['common.name']}"/></label>
        <input id="newSectionName" name="name" type="text" maxlength="100" required>
        <p class="hint"><c:out value="${t['structure.addSectionHelp']}"/></p>
        <div class="certify-actions">
            <button type="submit" class="button"><c:out value="${t['structure.addSection']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>
<c:choose>
    <c:when test="${empty sections}">
        <p><c:out value="${t['structure.noSections']}"/></p>
    </c:when>
    <c:otherwise>
        <table class="data">
            <thead>
            <tr>
                <th><c:out value="${t['common.name']}"/></th>
                <th><c:out value="${t['structure.tags']}"/></th>
                <th class="num"><c:out value="${t['structure.minQualified']}"/></th>
                <th class="num"><c:out value="${t['structure.stations']}"/></th>
                <th><c:out value="${t['structure.stationList']}"/></th>
                <th><c:out value="${t['common.status']}"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${sections}" var="s">
                <tr class="${s.active ? '' : 'inactive'}">
                    <%-- Codes are for imports only (owner, 2026-12-01): the name is the link. --%>
                    <td><a href="<c:url value='/admin/section'><c:param name='id' value='${s.sectionId}'/></c:url>"><c:out value="${s.name}"/></a></td>
                    <td><c:set var="tagSection" value="${s}"/><c:set var="tagNoCritical" value="${false}"/>
                        <%@ include file="/WEB-INF/jspf/section-tags.jspf" %></td>
                    <td class="num"><c:out value="${s.minQualified}"/></td>
                    <td class="num"><c:out value="${s.stationCount}"/></td>
                    <td><c:out value="${empty s.stationNames ? '-' : s.stationNames}"/></td>
                    <td><c:out value="${s.active ? t['common.active'] : t['common.inactive']}"/></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
    </c:otherwise>
</c:choose>

<%-- Layout picture: where each station is (owner, 2026-12-01). --%>
<c:set var="lay" value="${layout}"/>
<%@ include file="/WEB-INF/jspf/layout-editor.jspf" %>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
