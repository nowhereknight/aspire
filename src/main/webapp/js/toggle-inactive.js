/*
 * "Show / hide deactivated" buttons (owner, 2026-12-02): data-toggle-inactive="<table id>".
 * The table starts with class "hide-inactive" (rows with class "inactive" hidden by CSS);
 * the button switches it and its own text (data-show-text / data-hide-text). Hidden rows
 * are still part of the form, so saving keeps them as they are.
 */
(function () {
    'use strict';
    document.querySelectorAll('[data-toggle-inactive]').forEach(function (b) {
        var table = document.getElementById(b.getAttribute('data-toggle-inactive'));
        if (!table) {
            return;
        }
        b.addEventListener('click', function () {
            var hidden = table.classList.toggle('hide-inactive');
            b.textContent = b.getAttribute(hidden ? 'data-show-text' : 'data-hide-text');
            b.setAttribute('aria-pressed', hidden ? 'false' : 'true');
        });
    });
})();
