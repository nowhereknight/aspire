<%@ tag pageEncoding="UTF-8" body-content="empty" trimDirectiveWhitespaces="true" %>
<%@ attribute name="href" required="true" %>
<%@ attribute name="title" required="true" %>
<%@ attribute name="sub" required="true" %>
<%@ attribute name="icon" required="true" %>
<%@ attribute name="pic" required="false" %>
<%@ attribute name="pictures" required="true" type="java.lang.Boolean" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="ic" tagdir="/WEB-INF/tags" %>
<%--
  One row of a home page group card (owner's designs, 2026-12-04):
      icon or 3D picture | title + one-line description | chevron
  pictures = false: a simple line icon (style 1); true: the small 3D picture from /img/home (style 2);
  no pic (no 3D picture drawn yet, e.g. quality defects 2026-12-11): the line icon in both styles.
  href is already a full address (c:url); title and sub are already translated.
--%>
<a class="home-item" href="${href}">
    <span class="home-item-mark">
        <c:choose>
            <%-- homePicDir (home.jsp): /img/home/glass/ on Sky glass = the same pictures with the white
                 background cut away; else /img/home/. --%>
            <c:when test="${pictures and not empty pic}"><img src="<c:url value='${empty homePicDir ? "/img/home/" : homePicDir}${pic}'/>" alt=""></c:when>
            <c:otherwise><ic:icon name="${icon}"/></c:otherwise>
        </c:choose>
    </span>
    <span class="home-item-text">
        <strong><c:out value="${title}"/></strong>
        <c:if test="${not empty sub}"><span><c:out value="${sub}"/></span></c:if>
    </span>
    <ic:icon name="chevron-right"/>
</a>
