<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- An area's layout picture (ADMIN, owner 2026-12-01): the building with a box over each
     line. Areas in the same building share one picture: set the second area to "Same
     picture as" the first, and mark the lines of both on the first area's picture. The
     daily roster list and the home page show these pictures. --%>
<c:set var="pageTitle" value="${layout.area.name}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/admin/areas'/>"><ic:icon name="arrow-left"/><c:out value="${t['nav.areas']}"/></a></p>
<h1><ic:icon name="layout-grid"/><c:out value="${layout.area.name}"/></h1>

<%-- Own picture, or the same as another area's (same building). --%>
<form method="post" action="<c:url value='/admin/layout'/>" class="form filters">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <input type="hidden" name="action" value="share">
    <input type="hidden" name="area" value="<c:out value='${layout.area.areaId}'/>">
    <div>
        <label for="from"><c:out value="${t['layout.shareLabel']}"/></label>
        <select id="from" name="from">
            <option value=""><c:out value="${t['layout.ownPicture']}"/></option>
            <c:forEach items="${areas}" var="a">
                <c:if test="${a.areaId != layout.area.areaId and empty areaPictures.sharedFrom[a.areaId]}">
                    <option value="<c:out value='${a.areaId}'/>" ${not empty layout.sharedFrom and layout.sharedFrom.areaId == a.areaId ? 'selected' : ''}>
                        <c:out value="${ui:fmt1(t, 'layout.sameAs', a.name)}"/></option>
                </c:if>
            </c:forEach>
        </select>
    </div>
    <button type="submit" class="button secondary"><c:out value="${t['common.save']}"/></button>
</form>
<p class="hint"><c:out value="${t['layout.shareHelp']}"/></p>

<c:choose>
    <c:when test="${not empty layout.sharedFrom}">
        <p class="notice"><c:out value="${ui:fmt1(t, 'layout.usesPictureOf', layout.sharedFrom.name)}"/>
            <a href="<c:url value='/admin/area-map'><c:param name='area' value='${layout.sharedFrom.areaId}'/></c:url>#layout"><c:out value="${ui:fmt1(t, 'layout.editOf', layout.sharedFrom.name)}"/></a></p>
        <c:if test="${not empty layout.image}">
            <c:set var="lay" value="${layout}"/>
            <c:set var="layEdit" value="${false}"/>
            <%@ include file="/WEB-INF/jspf/layout-map.jspf" %>
            <script src="<c:url value='/js/layout-map.js'/>" defer></script>
        </c:if>
    </c:when>
    <c:otherwise>
        <c:if test="${not empty layout.sharedWith}">
            <p class="notice">
                <c:set var="shareNames" value=""/>
                <c:forEach items="${layout.sharedWith}" var="sw" varStatus="st"><c:set var="shareNames" value="${shareNames}${st.first ? '' : ', '}${sw.name}"/></c:forEach>
                <c:out value="${ui:fmt1(t, 'layout.alsoUsedBy', shareNames)}"/></p>
        </c:if>
        <c:set var="lay" value="${layout}"/>
        <%@ include file="/WEB-INF/jspf/layout-editor.jspf" %>
    </c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
