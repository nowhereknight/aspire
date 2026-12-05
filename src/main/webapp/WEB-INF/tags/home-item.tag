<%@ tag pageEncoding="UTF-8" body-content="empty" trimDirectiveWhitespaces="true" %>
<%@ attribute name="href" required="true" %>
<%@ attribute name="title" required="true" %>
<%@ attribute name="sub" required="true" %>
<%@ attribute name="icon" required="true" %>
<%@ attribute name="pic" required="true" %>
<%@ attribute name="pictures" required="true" type="java.lang.Boolean" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="ic" tagdir="/WEB-INF/tags" %>
<%--
  One row of a home page group card (owner's designs, 2026-12-04):
      icon or 3D picture | title + one-line description | chevron
  pictures = false: a simple line icon (style 1); true: the small 3D picture from /img/home (style 2).
  href is already a full address (c:url); title and sub are already translated.
--%>
<a class="home-item" href="${href}">
    <span class="home-item-mark">
        <c:choose>
            <c:when test="${pictures}"><img src="<c:url value='/img/home/${pic}'/>" alt=""></c:when>
            <c:otherwise><ic:icon name="${icon}"/></c:otherwise>
        </c:choose>
    </span>
    <span class="home-item-text">
        <strong><c:out value="${title}"/></strong>
        <c:if test="${not empty sub}"><span><c:out value="${sub}"/></span></c:if>
    </span>
    <ic:icon name="chevron-right"/>
</a>
