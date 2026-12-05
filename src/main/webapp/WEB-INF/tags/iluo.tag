<%@ tag pageEncoding="UTF-8" body-content="empty" trimDirectiveWhitespaces="true" %>
<%@ attribute name="level" required="true" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%--
  The ILUO level drawn as its shape (owner's picture, 2026-12-03): each level adds a side,
  so the letter itself shows how far the worker has come.
      I = one bar        (level 1, in training)
      L = bar + floor    (level 2, with supervision)
      U = open box       (level 3, independent)
      O = closed box     (level 4, can train others)
  Usage: <ic:iluo level="O"/>  (taglib prefix ic, as for icons). Drawn in SVG (no font file):
  navy, rounded ends, sized by CSS class "iluo". Screen readers read the letter.
--%>
<svg class="iluo iluo-${level}" viewBox="0 0 24 24" fill="none" stroke-width="3.2" stroke-linecap="round"
     stroke-linejoin="round" role="img" aria-label="<c:out value='${level}'/>"><title><c:out value="${level}"/></title>
    <c:choose>
        <c:when test="${level == 'I'}"><path d="M12 3.5V20.5"/></c:when>
        <c:when test="${level == 'L'}"><path d="M4 3.5V20.5H20"/></c:when>
        <c:when test="${level == 'U'}"><path d="M4 3.5V20.5H20V3.5"/></c:when>
        <c:when test="${level == 'O'}"><rect x="4" y="3.5" width="16" height="17"/></c:when>
    </c:choose>
</svg>
