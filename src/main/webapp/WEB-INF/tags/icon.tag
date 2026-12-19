<%@ tag pageEncoding="UTF-8" body-content="empty" trimDirectiveWhitespaces="true" %>
<%@ attribute name="name" required="true" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%--
  Small line icons shown next to button text, e.g.
      <ic:icon name="cart"/> Cart
  (pages declare: <%@ taglib prefix="ic" tagdir="/WEB-INF/tags" %>)

  (Copied from the uniform app, plus "factory".)

  Names: cart, sign-in, sign-out, shirt, lock, package, arrow-left, arrow-right, truck, users, banknote,
         eye, eye-off, factory, file-import, badge-check, clipboard-check, flag, triangle-alert, eraser, map, check, clock,
         network, user-check, layout-grid, circle-pause, settings, calendar-days, award, user-search, shield-alert,
         sheet, file-clock (top menu, 2026-12-02), grid (Lucide grid-3x3), calendar-clock

  "factory", "file-import", "exclaim", "caps-lock", "calendar-list", "team-clock" and "clipboard-pause" are ASPIRE's own simple drawings (not from Lucide).

  The icon takes the button's text color (stroke="currentColor") and its size
  from the text (CSS class "icon"). aria-hidden: screen readers skip it and
  read the button text, which is already translated.

  Drawings copied unchanged from Lucide (https://lucide.dev):
    shopping-cart, shirt, package, truck, banknote, badge-check, clipboard-check, triangle-alert, eraser, map, check, clock,
    network, user-check, layout-grid, circle-pause, settings, calendar-days, award, user-search, shield-alert,
    sheet, file-clock, grid-3x3 (as "grid"), calendar-clock, house, chart-no-axes-column (as "chart-column"), globe, user, shield-check, map-pin, chevron-right, square-dashed, user-minus, circle-check, circle-play, file-plus, file-pen, octagon-pause, chevron-down, layers, circle-alert, pencil, external-link, printer : ISC License, Copyright (c) 2026 Lucide Icons and Contributors
    flag: derived from Feather
    log-in, log-out, lock, arrow-left, arrow-right, users: derived from Feather
    eye, eye-off: Feather, MIT License, Copyright (c) 2013-present Cole Bemis
  Full license text: WEB-INF/licenses/LICENSE-lucide.txt

  To add an icon: copy its <path>/<circle> lines from the Lucide .svg file into
  a new <c:when> below, and list it in LICENSE-lucide.txt.
--%>
<svg class="icon" data-icon="${name}" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="currentColor"
     stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" focusable="false">
<c:choose>
    <c:when test="${name == 'cart'}">
        <path d="m2.05 2.05 1.099-.028a1 1 0 0 1 1.008.815l2.69 14.347A1 1 0 0 0 7.83 18H18" />
        <path d="M4.563 5h16.435a1 1 0 0 1 .981 1.204l-1.026 6.226A2 2 0 0 1 18.962 14H6.25" />
        <circle cx="18" cy="20" r="2" />
        <circle cx="8" cy="20" r="2" />
    </c:when>
    <c:when test="${name == 'sign-in'}">
        <path d="m10 17 5-5-5-5" />
        <path d="M15 12H3" />
        <path d="M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4" />
    </c:when>
    <c:when test="${name == 'sign-out'}">
        <path d="m16 17 5-5-5-5" />
        <path d="M21 12H9" />
        <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" />
    </c:when>
    <c:when test="${name == 'banknote'}">
        <rect width="20" height="12" x="2" y="6" rx="2" />
        <circle cx="12" cy="12" r="2" />
        <path d="M6 12h.01M18 12h.01" />
    </c:when>
    <c:when test="${name == 'users'}">
        <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
        <circle cx="9" cy="7" r="4" />
        <path d="M22 21v-2a4 4 0 0 0-3-3.87" />
        <path d="M16 3.13a4 4 0 0 1 0 7.75" />
    </c:when>
    <%-- Training icons (owner, 2026-12-05): Lucide forklift, flame, scan-search, disc-3, scan-eye. --%>
    <c:when test="${name == 'forklift'}">
        <path d="M12 12H5a2 2 0 0 0-2 2v5" />
        <circle cx="13" cy="19" r="2" />
        <circle cx="5" cy="19" r="2" />
        <path d="M8 19h3m5-17v17h6M6 12V7c0-1.1.9-2 2-2h3l5 5" />
    </c:when>
    <c:when test="${name == 'flame'}">
        <path d="M8.5 14.5A2.5 2.5 0 0 0 11 12c0-1.38-.5-2-1-3-1.072-2.143-.224-4.054 2-6 .5 2.5 2 4.9 4 6.5 2 1.6 3 3.5 3 5.5a7 7 0 1 1-14 0c0-1.153.433-2.294 1-3a2.5 2.5 0 0 0 2.5 2.5z" />
    </c:when>
    <c:when test="${name == 'scan-search'}">
        <path d="M3 7V5a2 2 0 0 1 2-2h2" />
        <path d="M17 3h2a2 2 0 0 1 2 2v2" />
        <path d="M21 17v2a2 2 0 0 1-2 2h-2" />
        <path d="M7 21H5a2 2 0 0 1-2-2v-2" />
        <circle cx="12" cy="12" r="3" />
        <path d="m16 16-1.9-1.9" />
    </c:when>
    <c:when test="${name == 'disc-3'}">
        <circle cx="12" cy="12" r="10" />
        <path d="M6 12c0-1.7.7-3.2 1.8-4.2" />
        <circle cx="12" cy="12" r="2" />
        <path d="M18 12c0 1.7-.7 3.2-1.8 4.2" />
    </c:when>
    <c:when test="${name == 'scan-eye'}">
        <path d="M3 7V5a2 2 0 0 1 2-2h2" />
        <path d="M17 3h2a2 2 0 0 1 2 2v2" />
        <path d="M21 17v2a2 2 0 0 1-2 2h-2" />
        <path d="M7 21H5a2 2 0 0 1-2-2v-2" />
        <circle cx="12" cy="12" r="1" />
        <path d="M18.944 12.33a1 1 0 0 0 0-.66 7.5 7.5 0 0 0-13.888 0 1 1 0 0 0 0 .66 7.5 7.5 0 0 0 13.888 0" />
    </c:when>
    <c:when test="${name == 'truck'}">
        <path d="M14 18V6a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2v11a1 1 0 0 0 1 1h2" />
        <path d="M15 18H9" />
        <path d="M19 18h2a1 1 0 0 0 1-1v-3.65a1 1 0 0 0-.22-.624l-3.48-4.35A1 1 0 0 0 17.52 8H14" />
        <circle cx="17" cy="18" r="2" />
        <circle cx="7" cy="18" r="2" />
    </c:when>
    <%-- Top menu headings (owner, 2026-12-04): Lucide house, chart-no-axes-column. --%>
    <c:when test="${name == 'house'}">
        <path d="M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8" />
        <path d="M3 10a2 2 0 0 1 .709-1.528l7-5.999a2 2 0 0 1 2.582 0l7 5.999A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z" />
    </c:when>
    <%-- ASPIRE's own simple drawings (2026-12-04): "!" for error marks, Caps Lock key (box + arrow up). --%>
    <c:when test="${name == 'exclaim'}">
        <path d="M12 6v8" />
        <path d="M12 18h.01" />
    </c:when>
    <c:when test="${name == 'caps-lock'}">
        <rect x="3" y="5" width="18" height="14" rx="2" />
        <path d="M12 15V9" />
        <path d="m9 12 3-3 3 3" />
    </c:when>
    <%-- ASPIRE's own drawing (owner's picture, 2026-12-04): calendar with a two-line list = daily roster. --%>
    <%-- "team-clock": three people with a clock (owner's picture, 2026-12-04): the home
         page "Daily roster" card. --%>
    <c:when test="${name == 'team-clock'}">
        <circle cx="6.5" cy="6.7" r="2" />
        <circle cx="17.5" cy="6.7" r="2" />
        <circle cx="12" cy="8.2" r="2.5" />
        <path d="M3.2 12.6c0-1.8 1.5-3.1 3.4-3.1 1.1 0 2 .5 2.6 1.4" />
        <path d="M20.8 12.6c0-1.8-1.5-3.1-3.4-3.1-1.1 0-2 .5-2.6 1.4" />
        <path d="M7.6 15.4c0-2.1 1.9-3.8 4.4-3.8 1.6 0 2.9.8 3.6 2.1" />
        <circle cx="17.4" cy="17.3" r="2.9" />
        <path d="M17.4 15.7v1.6h1.5" />
    </c:when>
    <%-- "clipboard-pause": clipboard with a list and a pause mark (owner's picture, 2026-12-04):
         a roster waiting for the line to start. --%>
    <c:when test="${name == 'clipboard-pause'}">
        <path d="M14 4h1.5A1.5 1.5 0 0 1 17 5.5V11" />
        <path d="M11 21H5.5A1.5 1.5 0 0 1 4 19.5v-14A1.5 1.5 0 0 1 5.5 4H7" />
        <rect x="7" y="2.5" width="7" height="3" rx="1" />
        <path d="M7 9h.01M10 9h4M7 12.5h.01M10 12.5h3M7 16h.01M10 16h1.5" />
        <circle cx="17.5" cy="17.5" r="4.5" />
        <path d="M16.3 15.8v3.4M18.7 15.8v3.4" />
    </c:when>
    <c:when test="${name == 'calendar-list'}">
        <rect x="3" y="4" width="18" height="17" rx="3" />
        <path d="M8 2v4" /><path d="M16 2v4" /><path d="M3 9h18" />
        <circle cx="8" cy="13" r="1.1" fill="currentColor" /><circle cx="8" cy="17" r="1.1" fill="currentColor" />
        <path d="M11 13h6" /><path d="M11 17h6" />
    </c:when>
    <c:when test="${name == 'square-dashed'}">
        <path d="M5 3a2 2 0 0 0-2 2" /><path d="M19 3a2 2 0 0 1 2 2" /><path d="M21 19a2 2 0 0 1-2 2" />
        <path d="M5 21a2 2 0 0 1-2-2" /><path d="M9 3h1" /><path d="M9 21h1" /><path d="M14 3h1" />
        <path d="M14 21h1" /><path d="M3 9v1" /><path d="M21 9v1" /><path d="M3 14v1" /><path d="M21 14v1" />
    </c:when>
    <c:when test="${name == 'user-minus'}">
        <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
        <circle cx="9" cy="7" r="4" />
        <line x1="22" x2="16" y1="11" y2="11" />
    </c:when>
    <c:when test="${name == 'shield-check'}">
        <path d="M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z" />
        <path d="m9 12 2 2 4-4" />
    </c:when>
    <c:when test="${name == 'map-pin'}">
        <path d="M20 10c0 4.993-5.539 10.193-7.399 11.799a1 1 0 0 1-1.202 0C9.539 20.193 4 14.993 4 10a8 8 0 0 1 16 0" />
        <circle cx="12" cy="10" r="3" />
    </c:when>
    <c:when test="${name == 'chevron-right'}">
        <path d="m9 18 6-6-6-6" />
    </c:when>
    <c:when test="${name == 'chevrons-right'}">
        <path d="m6 17 5-5-5-5" /><path d="m13 17 5-5-5-5" />
    </c:when>
    <%-- Weekend plan calendar (2026-12-05): Lucide chevron-left, sun (day shift), moon (night shift). --%>
    <%-- Home "Needs attention" (owner's picture, 2026-12-05): a person inside scan corners = unfilled positions. --%>
    <c:when test="${name == 'scan-user'}">
        <path d="M3 7V5a2 2 0 0 1 2-2h2" /><path d="M17 3h2a2 2 0 0 1 2 2v2" /><path d="M21 17v2a2 2 0 0 1-2 2h-2" />
        <path d="M7 21H5a2 2 0 0 1-2-2v-2" /><circle cx="12" cy="10" r="3" /><path d="M7 18a5 5 0 0 1 10 0" />
    </c:when>
    <c:when test="${name == 'chevron-left'}">
        <path d="m15 18-6-6 6-6" />
    </c:when>
    <c:when test="${name == 'sun'}">
        <circle cx="12" cy="12" r="4" /><path d="M12 2v2" /><path d="M12 20v2" /><path d="m4.93 4.93 1.41 1.41" />
        <path d="m17.66 17.66 1.41 1.41" /><path d="M2 12h2" /><path d="M20 12h2" /><path d="m6.34 17.66-1.41 1.41" /><path d="m19.07 4.93-1.41 1.41" />
    </c:when>
    <c:when test="${name == 'moon'}">
        <path d="M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z" />
    </c:when>
    <%-- Shifts and breaks (owner, 2026-12-07): Lucide plus. --%>
    <c:when test="${name == 'plus'}">
        <path d="M5 12h14" /><path d="M12 5v14" />
    </c:when>
    <%-- Line leaders (owner, 2026-12-07): Lucide link ("Follow parent line"). --%>
    <c:when test="${name == 'link'}">
        <path d="M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71" /><path d="M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71" />
    </c:when>
    <%-- Coverage finder (owner's design, 2026-12-04): Lucide chevron-down, layers, circle-alert. --%>
    <c:when test="${name == 'chevron-down'}">
        <path d="m6 9 6 6 6-6" />
    </c:when>
    <c:when test="${name == 'printer'}">
        <path d="M6 18H4a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2" />
        <path d="M6 9V3a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v6" />
        <rect x="6" y="14" width="12" height="8" rx="1" />
    </c:when>
    <%-- Side bar menu button (2026-12-05): Lucide menu. --%>
    <c:when test="${name == 'menu'}">
        <path d="M4 12h16" />
        <path d="M4 6h16" />
        <path d="M4 18h16" />
    </c:when>
    <%-- Worker certifications page (owner's design, 2026-12-05): Lucide history, clipboard-pen. --%>
    <c:when test="${name == 'history'}">
        <path d="M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8" />
        <path d="M3 3v5h5" />
        <path d="M12 7v5l4 2" />
    </c:when>
    <c:when test="${name == 'clipboard-pen'}">
        <rect width="8" height="4" x="8" y="2" rx="1" />
        <path d="M10.4 12.6a2 2 0 0 1 3 3L8 21l-4 1 1-4Z" />
        <path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-5.5" />
        <path d="M4 13.5V6a2 2 0 0 1 2-2h2" />
    </c:when>
    <c:when test="${name == 'pencil'}">
        <path d="M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z" />
        <path d="m15 5 4 4" />
    </c:when>
    <c:when test="${name == 'external-link'}">
        <path d="M15 3h6v6" />
        <path d="M10 14 21 3" />
        <path d="M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6" />
    </c:when>
    <c:when test="${name == 'layers'}">
        <path d="M12.83 2.18a2 2 0 0 0-1.66 0L2.6 6.08a1 1 0 0 0 0 1.83l8.58 3.91a2 2 0 0 0 1.66 0l8.58-3.9a1 1 0 0 0 0-1.83z" />
        <path d="M2 12a1 1 0 0 0 .58.91l8.6 3.91a2 2 0 0 0 1.65 0l8.58-3.9A1 1 0 0 0 22 12" />
        <path d="M2 17a1 1 0 0 0 .58.91l8.6 3.91a2 2 0 0 0 1.65 0l8.58-3.9A1 1 0 0 0 22 17" />
    </c:when>
    <c:when test="${name == 'circle-alert'}">
        <circle cx="12" cy="12" r="10" />
        <line x1="12" x2="12" y1="8" y2="12" />
        <line x1="12" x2="12.01" y1="16" y2="16" />
    </c:when>
    <c:when test="${name == 'globe'}">
        <circle cx="12" cy="12" r="10" />
        <path d="M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20" />
        <path d="M2 12h20" />
    </c:when>
    <c:when test="${name == 'user'}">
        <path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2" />
        <circle cx="12" cy="7" r="4" />
    </c:when>
    <c:when test="${name == 'chart-column'}">
        <line x1="18" x2="18" y1="20" y2="10" />
        <line x1="12" x2="12" y1="20" y2="4" />
        <line x1="6" x2="6" y1="20" y2="14" />
    </c:when>
    <c:when test="${name == 'arrow-right'}">
        <path d="M5 12h14" />
        <path d="m12 5 7 7-7 7" />
    </c:when>
    <c:when test="${name == 'arrow-left-right'}">
        <path d="M8 3 4 7l4 4" />
        <path d="M4 7h16" />
        <path d="m16 21 4-4-4-4" />
        <path d="M20 17H4" />
    </c:when>
    <c:when test="${name == 'user-round-minus'}">
        <circle cx="9" cy="7" r="4" />
        <path d="M3 21v-1a6 6 0 0 1 8.5-5.5" />
        <circle cx="17.5" cy="17.5" r="4.5" />
        <path d="M15.5 17.5h4" />
    </c:when>
    <c:when test="${name == 'palette'}">
        <circle cx="13.5" cy="6.5" r=".5" fill="currentColor" />
        <circle cx="17.5" cy="10.5" r=".5" fill="currentColor" />
        <circle cx="8.5" cy="7.5" r=".5" fill="currentColor" />
        <circle cx="6.5" cy="12.5" r=".5" fill="currentColor" />
        <path d="M12 2C6.5 2 2 6.5 2 12s4.5 10 10 10c.926 0 1.648-.746 1.648-1.688 0-.437-.18-.835-.437-1.125-.29-.289-.438-.652-.438-1.125a1.64 1.64 0 0 1 1.668-1.668h1.996c3.051 0 5.555-2.503 5.555-5.554C21.965 6.012 17.461 2 12 2z" />
    </c:when>
    <c:when test="${name == 'x'}">
        <path d="M18 6 6 18" />
        <path d="m6 6 12 12" />
    </c:when>
    <c:when test="${name == 'arrow-left'}">
        <path d="m12 19-7-7 7-7" />
        <path d="M19 12H5" />
    </c:when>
    <c:when test="${name == 'package'}">
        <path d="M11 21.73a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73z" />
        <path d="M12 22V12" />
        <polyline points="3.29 7 12 12 20.71 7" />
        <path d="m7.5 4.27 9 5.15" />
    </c:when>
    <c:when test="${name == 'lock'}">
        <rect width="18" height="11" x="3" y="11" rx="2" ry="2" />
        <path d="M7 11V7a5 5 0 0 1 10 0v4" />
    </c:when>
    <c:when test="${name == 'eye'}">
        <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
        <circle cx="12" cy="12" r="3" />
    </c:when>
    <c:when test="${name == 'eye-off'}">
        <path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19m-6.72-1.07a3 3 0 1 1-4.24-4.24" />
        <line x1="1" y1="1" x2="23" y2="23" />
    </c:when>
    <c:when test="${name == 'badge-check'}">
        <path d="M3.85 8.62a4 4 0 0 1 4.78-4.77 4 4 0 0 1 6.74 0 4 4 0 0 1 4.78 4.78 4 4 0 0 1 0 6.74 4 4 0 0 1-4.77 4.78 4 4 0 0 1-6.75 0 4 4 0 0 1-4.78-4.77 4 4 0 0 1 0-6.76Z" />
        <path d="m9 12 2 2 4-4" />
    </c:when>
    <c:when test="${name == 'clipboard-check'}">
        <rect width="8" height="4" x="8" y="2" rx="1" ry="1" />
        <path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2" />
        <path d="m9 14 2 2 4-4" />
    </c:when>
    <%-- Lucide alarm-clock: overdue follow-ups (owner's picture, 2026-12-07). --%>
    <c:when test="${name == 'alarm-clock'}">
        <circle cx="12" cy="13" r="8" />
        <path d="M12 9v4l2 2" />
        <path d="M5 3 2 6" />
        <path d="m22 6-3-3" />
        <path d="M6.38 18.7 4 21" />
        <path d="M17.64 18.67 20 21" />
    </c:when>
    <%-- Lucide step-forward: "Skip" (owner's picture, 2026-12-07). --%>
    <c:when test="${name == 'step-forward'}">
        <path d="M6 4l10 8-10 8z" />
        <line x1="19" x2="19" y1="4" y2="20" />
    </c:when>
    <%-- Door with an arrow out: "Close, assess later" (owner's picture, 2026-12-07; drawn for ASPIRE). --%>
    <c:when test="${name == 'door-exit'}">
        <path d="M3 4.5 10 3v18l-7-1.5z" />
        <circle cx="7.5" cy="12" r="0.6" />
        <path d="M13 12h8" />
        <path d="m18 9 3 3-3 3" />
    </c:when>
    <c:when test="${name == 'factory'}">
        <path d="M2 21V10l6 4v-4l6 4V4h5l3 17z" />
        <path d="M6 17h2M11 17h2M16 17h2" />
    </c:when>
    <c:when test="${name == 'file-import'}">
        <path d="M6 2h8l5 5v13a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z" />
        <path d="M14 2v5h5" />
        <path d="M12 18v-7M9 14l3 3 3-3" />
    </c:when>
    <c:when test="${name == 'flag'}">
        <path d="M4 15s1-1 4-1 5 2 8 2 4-1 4-1V3s-1 1-4 1-5-2-8-2-4 1-4 1z" />
        <line x1="4" x2="4" y1="22" y2="15" />
    </c:when>
    <c:when test="${name == 'triangle-alert'}">
        <path d="m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3" />
        <path d="M12 9v4" />
        <path d="M12 17h.01" />
    </c:when>
    <c:when test="${name == 'clock'}">
        <circle cx="12" cy="12" r="10" />
        <path d="M12 6v6l4 2" />
    </c:when>
    <c:when test="${name == 'check'}">
        <path d="M20 6 9 17l-5-5" />
    </c:when>
    <%-- Lucide "box" and "minus" (2026-12-10: the part video card on the roster). --%>
    <c:when test="${name == 'box'}">
        <path d="M21 8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16Z" />
        <path d="m3.3 7 8.7 5 8.7-5" />
        <path d="M12 22V12" />
    </c:when>
    <c:when test="${name == 'minus'}">
        <path d="M5 12h14" />
    </c:when>
    <c:when test="${name == 'circle-check'}">
        <circle cx="12" cy="12" r="10" />
        <path d="m9 12 2 2 4-4" />
    </c:when>
    <c:when test="${name == 'clock-alert'}">
        <path d="M12 6v6l4 2" />
        <path d="M16 21.16a10 10 0 1 1 5-13.516" />
        <path d="M20 11.5v6" />
        <path d="M20 21.5h.01" />
    </c:when>
    <c:when test="${name == 'list-lines'}">
        <path d="M4 5h16" />
        <path d="M4 10h16" />
        <path d="M4 15h16" />
        <path d="M4 20h16" />
    </c:when>
    <c:when test="${name == 'clipboard-star'}">
        <rect width="8" height="4" x="8" y="2" rx="1" />
        <path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2" />
        <path d="m12 10.5 1.15 2.33 2.57.37-1.86 1.81.44 2.56L12 16.36l-2.3 1.21.44-2.56-1.86-1.81 2.57-.37z" />
    </c:when>
    <c:when test="${name == 'circle-play'}">
        <circle cx="12" cy="12" r="10" />
        <path d="M9 9.003a1 1 0 0 1 1.517-.859l4.997 2.997a1 1 0 0 1 0 1.718l-4.997 2.997A1 1 0 0 1 9 14.996z" />
    </c:when>
    <c:when test="${name == 'file-text'}">
        <path d="M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z" />
        <path d="M14 2v4a2 2 0 0 0 2 2h4" />
        <path d="M10 9H8" />
        <path d="M16 13H8" />
        <path d="M16 17H8" />
    </c:when>
    <c:when test="${name == 'calendar-x'}">
        <path d="M8 2v4" />
        <path d="M16 2v4" />
        <rect width="18" height="18" x="3" y="4" rx="2" />
        <path d="M3 10h18" />
        <path d="m14 14-4 4" />
        <path d="m10 14 4 4" />
    </c:when>
    <c:when test="${name == 'rotate-ccw'}">
        <path d="M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8" />
        <path d="M3 3v5h5" />
    </c:when>
    <c:when test="${name == 'file-pen'}">
        <path d="M12.5 22H18a2 2 0 0 0 2-2V7l-5-5H6a2 2 0 0 0-2 2v9.5" />
        <path d="M14 2v4a2 2 0 0 0 2 2h4" />
        <path d="M13.378 15.626a1 1 0 1 0-3.004-3.004l-5.01 5.012a2 2 0 0 0-.506.854l-.837 2.87a.5.5 0 0 0 .62.62l2.87-.837a2 2 0 0 0 .854-.506z" />
    </c:when>
    <c:when test="${name == 'file-plus'}">
        <path d="M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z" />
        <path d="M14 2v4a2 2 0 0 0 2 2h4" />
        <path d="M9 15h6" />
        <path d="M12 18v-6" />
    </c:when>
    <c:when test="${name == 'eraser'}">
        <path d="m7 21-4.3-4.3c-1-1-1-2.5 0-3.4l9.6-9.6c1-1 2.5-1 3.4 0l5.6 5.6c1 1 1 2.5 0 3.4L13 21" />
        <path d="M22 21H7" />
        <path d="m5 11 9 9" />
    </c:when>
    <%-- Trainings and warnings (2026-12-05; Lucide graduation-cap, file-warning, upload). --%>
    <c:when test="${name == 'graduation-cap'}">
        <path d="M21.42 10.922a1 1 0 0 0-.019-1.838L12.83 5.18a2 2 0 0 0-1.66 0L2.6 9.08a1 1 0 0 0 0 1.832l8.57 3.908a2 2 0 0 0 1.66 0z" />
        <path d="M22 10v6" />
        <path d="M6 12.5V16a6 3 0 0 0 12 0v-3.5" />
    </c:when>
    <c:when test="${name == 'file-warning'}">
        <path d="M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z" />
        <path d="M12 9v4" />
        <path d="M12 17h.01" />
    </c:when>
    <c:when test="${name == 'image'}">
        <rect width="18" height="18" x="3" y="3" rx="2" ry="2" />
        <circle cx="9" cy="9" r="2" />
        <path d="m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21" />
    </c:when>
    <c:when test="${name == 'hard-hat'}">
        <path d="M10 10V5a1 1 0 0 1 1-1h2a1 1 0 0 1 1 1v5" />
        <path d="M14 6a6 6 0 0 1 6 6v3" />
        <path d="M4 15v-3a6 6 0 0 1 6-6" />
        <rect x="2" y="15" width="20" height="4" rx="1" />
    </c:when>
    <c:when test="${name == 'clipboard-x'}">
        <rect width="8" height="4" x="8" y="2" rx="1" ry="1" />
        <path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2" />
        <path d="m15 11-6 6" />
        <path d="m9 11 6 6" />
    </c:when>
    <c:when test="${name == 'repeat'}">
        <path d="m17 2 4 4-4 4" />
        <path d="M3 11v-1a4 4 0 0 1 4-4h14" />
        <path d="m7 22-4-4 4-4" />
        <path d="M21 13v1a4 4 0 0 1-4 4H3" />
    </c:when>
    <c:when test="${name == 'upload'}">
        <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
        <polyline points="17 8 12 3 7 8" />
        <line x1="12" x2="12" y1="3" y2="15" />
    </c:when>
    <c:when test="${name == 'map'}">
        <path d="M14.106 5.553a2 2 0 0 0 1.788 0l3.659-1.83A1 1 0 0 1 21 4.619v12.764a1 1 0 0 1-.553.894l-4.553 2.277a2 2 0 0 1-1.788 0l-4.212-2.106a2 2 0 0 0-1.788 0l-3.659 1.83A1 1 0 0 1 3 19.381V6.618a1 1 0 0 1 .553-.894l4.553-2.277a2 2 0 0 1 1.788 0z" />
        <path d="M15 5.764v15" />
        <path d="M9 3.236v15" />
    </c:when>
    <c:when test="${name == 'search'}">
        <circle cx="11" cy="11" r="8" />
        <path d="m21 21-4.3-4.3" />
    </c:when>
    <c:when test="${name == 'filter'}">
        <polygon points="22 3 2 3 10 12.46 10 19 14 21 14 12.46 22 3" />
    </c:when>
    <c:when test="${name == 'zoom-in'}">
        <circle cx="11" cy="11" r="8" />
        <path d="m21 21-4.35-4.35" />
        <path d="M11 8v6" />
        <path d="M8 11h6" />
    </c:when>
    <c:when test="${name == 'zoom-out'}">
        <circle cx="11" cy="11" r="8" />
        <path d="m21 21-4.35-4.35" />
        <path d="M8 11h6" />
    </c:when>
    <c:when test="${name == 'trash-2'}">
        <path d="M3 6h18" />
        <path d="M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6" />
        <path d="M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2" />
        <path d="M10 11v6" />
        <path d="M14 11v6" />
    </c:when>
    <c:when test="${name == 'info'}">
        <circle cx="12" cy="12" r="10" />
        <path d="M12 16v-4" />
        <path d="M12 8h.01" />
    </c:when>
    <c:when test="${name == 'user-x'}">
        <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
        <circle cx="9" cy="7" r="4" />
        <path d="m17 8 5 5" />
        <path d="m22 8-5 5" />
    </c:when>
    <c:when test="${name == 'user-plus'}">
        <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
        <circle cx="9" cy="7" r="4" />
        <path d="M19 8v6" />
        <path d="M22 11h-6" />
    </c:when>
    <c:when test="${name == 'ellipsis'}">
        <circle cx="12" cy="12" r="1" />
        <circle cx="19" cy="12" r="1" />
        <circle cx="5" cy="12" r="1" />
    </c:when>
    <%-- Top menu icons (owner, 2026-12-02). --%>
    <c:when test="${name == 'network'}">
        <rect x="16" y="16" width="6" height="6" rx="1" />
        <rect x="2" y="16" width="6" height="6" rx="1" />
        <rect x="9" y="2" width="6" height="6" rx="1" />
        <path d="M5 16v-3a1 1 0 0 1 1-1h12a1 1 0 0 1 1 1v3" />
        <path d="M12 12V8" />
    </c:when>
    <c:when test="${name == 'user-check'}">
        <path d="m16 11 2 2 4-4" />
        <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
        <circle cx="9" cy="7" r="4" />
    </c:when>
    <c:when test="${name == 'layout-grid'}">
        <rect width="7" height="7" x="3" y="3" rx="1" />
        <rect width="7" height="7" x="14" y="3" rx="1" />
        <rect width="7" height="7" x="14" y="14" rx="1" />
        <rect width="7" height="7" x="3" y="14" rx="1" />
    </c:when>
    <c:when test="${name == 'octagon-pause'}">
        <path d="M10 15V9" />
        <path d="M14 15V9" />
        <path d="M2.586 16.726A2 2 0 0 1 2 15.312V8.688a2 2 0 0 1 .586-1.414l4.688-4.688A2 2 0 0 1 8.688 2h6.624a2 2 0 0 1 1.414.586l4.688 4.688A2 2 0 0 1 22 8.688v6.624a2 2 0 0 1-.586 1.414l-4.688 4.688a2 2 0 0 1-1.414.586H8.688a2 2 0 0 1-1.414-.586z" />
    </c:when>
    <c:when test="${name == 'circle-pause'}">
        <circle cx="12" cy="12" r="10" />
        <line x1="10" x2="10" y1="15" y2="9" />
        <line x1="14" x2="14" y1="15" y2="9" />
    </c:when>
    <c:when test="${name == 'play'}">
        <polygon points="6 3 20 12 6 21 6 3" />
    </c:when>
    <c:when test="${name == 'settings'}">
        <path d="M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z" />
        <circle cx="12" cy="12" r="3" />
    </c:when>
    <c:when test="${name == 'calendar-days'}">
        <path d="M8 2v4" />
        <path d="M16 2v4" />
        <rect width="18" height="18" x="3" y="4" rx="2" />
        <path d="M3 10h18" />
        <path d="M8 14h.01M12 14h.01M16 14h.01M8 18h.01M12 18h.01M16 18h.01" />
    </c:when>
    <c:when test="${name == 'calendar-check'}">
        <path d="M8 2v4" />
        <path d="M16 2v4" />
        <rect width="18" height="18" x="3" y="4" rx="2" />
        <path d="M3 10h18" />
        <path d="m9 16 2 2 4-4" />
    </c:when>
    <c:when test="${name == 'award'}">
        <path d="m15.477 12.89 1.515 8.526a.5.5 0 0 1-.81.47l-3.58-2.687a1 1 0 0 0-1.197 0l-3.586 2.686a.5.5 0 0 1-.81-.469l1.514-8.526" />
        <circle cx="12" cy="8" r="6" />
    </c:when>
    <c:when test="${name == 'user-search'}">
        <circle cx="10" cy="7" r="4" />
        <path d="M10.3 15H7a4 4 0 0 0-4 4v2" />
        <circle cx="17" cy="17" r="3" />
        <path d="m21 21-1.9-1.9" />
    </c:when>
    <c:when test="${name == 'shield-alert'}">
        <path d="M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z" />
        <path d="M12 8v4" />
        <path d="M12 16h.01" />
    </c:when>
    <c:when test="${name == 'sheet'}">
        <rect width="18" height="18" x="3" y="3" rx="2" ry="2" />
        <line x1="3" x2="21" y1="9" y2="9" />
        <line x1="3" x2="21" y1="15" y2="15" />
        <line x1="9" x2="9" y1="9" y2="21" />
        <line x1="15" x2="15" y1="9" y2="21" />
    </c:when>
    <c:when test="${name == 'file-clock'}">
        <path d="M16 22h2a2 2 0 0 0 2-2V7l-5-5H6a2 2 0 0 0-2 2v3" />
        <path d="M14 2v4a2 2 0 0 0 2 2h4" />
        <circle cx="8" cy="16" r="6" />
        <path d="M9.5 17.5 8 16.25V14" />
    </c:when>
    <c:when test="${name == 'grid'}">
        <rect width="18" height="18" x="3" y="3" rx="2" />
        <path d="M3 9h18" />
        <path d="M3 15h18" />
        <path d="M9 3v18" />
        <path d="M15 3v18" />
    </c:when>
    <c:when test="${name == 'calendar-clock'}">
        <path d="M21 7.5V6a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h3.5" />
        <path d="M16 2v4" />
        <path d="M8 2v4" />
        <path d="M3 10h5" />
        <path d="M17.5 17.5 16 16.3V14" />
        <circle cx="16" cy="16" r="6" />
    </c:when>
    <c:when test="${name == 'shirt'}">
        <path d="M20.38 3.46 16 2a4 4 0 0 1-8 0L3.62 3.46a2 2 0 0 0-1.34 2.23l.58 3.47a1 1 0 0 0 .99.84H6v10c0 1.1.9 2 2 2h8a2 2 0 0 0 2-2V10h2.15a1 1 0 0 0 .99-.84l.58-3.47a2 2 0 0 0-1.34-2.23z" />
    </c:when>
</c:choose>
</svg>
