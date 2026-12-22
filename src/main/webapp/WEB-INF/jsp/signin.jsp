<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%@ taglib prefix="ic" tagdir="/WEB-INF/tags" %>
<%-- Sign-in for TL, SV, Quality and Admin (design approved 2026-11-20):
     left, on white: AJIN USA logo, "Sign in", ID, password with show/hide eye,
     yellow Sign in button, note. Right: navy panel with a slanted left edge,
     language switch (current language in a yellow pill), the white ASPIRE logo
     and the sign-in picture. On phones the panel becomes a short strip on top
     (logo + languages, no picture).
     Pictures: img/brand/ajin-usa-logo.svg, img/brand/aspire-logo-white.png,
     img/signin/signin-hero.png (originals in design/img-originals/).
     Every value shown is escaped with c:out; the password is never re-filled. --%>
<!DOCTYPE html>
<html lang="<c:out value='${lang}'/>">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><c:out value="${t['signin.pageTitle']}"/> - <c:out value="${t['app.name']}"/></title>
    <link rel="stylesheet" href="<c:url value='/css/app.css'><c:param name='v' value='${cssVersion}'/></c:url>">
    <script src="<c:url value='/js/password-toggle.js'/>" defer></script>
    <script src="<c:url value='/js/caps-lock.js'/>" defer></script>
    <script src="<c:url value='/js/signin-align.js'/>" defer></script>
</head>
<body class="signin">
<div class="signin-split">
    <main class="signin-main">
        <div class="signin-box">
            <img class="form-logo" src="<c:url value='/img/brand/ajin-usa-logo.svg'/>" alt="AJIN USA" width="637" height="110">
            <h1><c:out value="${t['signin.heading']}"/></h1>

            <%-- Alerts in the owner's style (2026-12-04): coloured bar on the left, round mark, bold text. --%>
            <c:if test="${param.signedout == '1'}">
                <p class="signin-alert ok" role="status"><span class="alert-mark"><ic:icon name="check"/></span><c:out value="${t['signin.signedOut']}"/></p>
            </c:if>
            <c:if test="${not empty error}">
                <p class="signin-alert bad" role="alert"><span class="alert-mark"><ic:icon name="exclaim"/></span><c:out value="${ui:msg(t, error)}"/></p>
            </c:if>

            <form method="post" action="<c:url value='/signin'/>" class="form" autocomplete="off">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">

                <label for="employeeId"><c:out value="${t['common.employeeId']}"/></label>
                <input id="employeeId" name="employeeId" type="text" maxlength="20" required autofocus
                       autocomplete="username" value="<c:out value='${employeeId}'/>">

                <label for="password"><c:out value="${t['signin.password']}"/></label>
                <%-- The eye button only works with JavaScript (password-toggle.js); it is
                     hidden until the script shows it, so the field still works without it. --%>
                <span class="password-field">
                    <input id="password" name="password" type="password" required autocomplete="current-password">
                    <button type="button" class="password-toggle" hidden aria-controls="password" aria-pressed="false"
                            data-label-show="<c:out value="${t['signin.showPassword']}"/>"
                            data-label-hide="<c:out value="${t['signin.hidePassword']}"/>"
                            aria-label="<c:out value="${t['signin.showPassword']}"/>">
                        <span class="when-hidden"><ic:icon name="eye"/></span>
                        <span class="when-shown"><ic:icon name="eye-off"/></span>
                    </button>
                </span>
                <%-- Shown while Caps Lock is on and the password box is in use (js/caps-lock.js). --%>
                <p class="signin-alert caps" hidden data-caps-for="password" aria-live="polite"><span class="alert-mark"><ic:icon name="caps-lock"/></span><c:out value="${t['signin.capsLock']}"/></p>

                <%-- "Remember me" (owner, 2026-12-21): this browser stays signed in for one day. --%>
                <label class="signin-remember">
                    <input type="checkbox" name="remember" value="1">
                    <span><c:out value="${t['signin.remember']}"/>
                        <small><c:out value="${t['signin.rememberHint']}"/></small></span>
                </label>

                <button type="submit" class="button signin-cta"><c:out value="${t['common.signIn']}"/></button>
            </form>
            <p class="signin-note"><c:out value="${t['signin.operatorsHint']}"/></p>
        </div>
    </main>

    <aside class="signin-panel">
        <nav class="signin-lang" aria-label="<c:out value="${t['nav.language']}"/>"><%@ include file="/WEB-INF/jspf/lang-switch.jspf" %></nav>
        <%-- One logo per language (owner, 2026-12-07): the full name is written in the picture. --%>
        <c:set var="logoSuffix" value="${lang == 'es' ? '-es' : (lang == 'ko' ? '-ko' : '')}"/>
        <img class="panel-logo" src="<c:url value='/img/brand/aspire-logo-white${logoSuffix}.png'/>"
             alt="<c:out value="${t['app.name']}"/> - <c:out value="${t['app.fullName']}"/>" width="1000" height="270">
        <%-- Decorative: alt="" so screen readers skip it. --%>
        <img class="panel-hero" src="<c:url value='/img/signin/signin-hero.png'/>" alt="" width="1000" height="667">
    </aside>
</div>
</body>
</html>
