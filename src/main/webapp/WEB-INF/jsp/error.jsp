<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="ic" tagdir="/WEB-INF/tags" %>
<%-- Friendly error page. Never shows technical details (those go to the Tomcat log).
     If RequestSetupFilter did not run, fall back to English text. --%>
<jsp:useBean id="t" class="com.ajinusa.aspire.web.Messages" scope="request"/>
<c:set var="status" value="${requestScope['javax.servlet.error.status_code']}"/>
<!DOCTYPE html>
<html lang="<c:out value='${empty lang ? "en" : lang}'/>">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><c:out value="${t['error.pageTitle']}"/> - <c:out value="${t['app.name']}"/></title>
    <link rel="stylesheet" href="<c:url value='/css/app.css'><c:param name='v' value='${cssVersion}'/></c:url>">
</head>
<body>
<main class="page narrow">
    <c:choose>
        <c:when test="${status == 403}">
            <h1><c:out value="${t['error.forbidden.title']}"/></h1>
            <p><c:out value="${t['error.forbidden.text']}"/></p>
        </c:when>
        <c:when test="${status == 404}">
            <h1><c:out value="${t['error.notFound.title']}"/></h1>
            <p><c:out value="${t['error.notFound.text']}"/></p>
        </c:when>
        <c:otherwise>
            <h1><c:out value="${t['error.general.title']}"/></h1>
            <p><c:out value="${t['error.general.text']}"/></p>
        </c:otherwise>
    </c:choose>
    <p><a class="back-link" href="<c:url value='/home'/>"><ic:icon name="arrow-left"/><c:out value="${t['common.backToStart']}"/></a></p>
</main>
</body>
</html>
