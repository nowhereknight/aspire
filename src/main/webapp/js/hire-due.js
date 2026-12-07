/*
 * Home pop-up "Write new-hire follow-ups" (owner, 2026-12-07; WEB-INF/jspf/hire-due.jspf).
 * Each person's row is optional, but once a rating OR a comment is filled the other becomes
 * required (the server checks the same). A row filled in is highlighted.
 */
(function () {
    'use strict';
    document.querySelectorAll('[data-hire-due-form] [data-hire-row]').forEach(function (row) {
        var radios = row.querySelectorAll('input[type="radio"]');
        var comment = row.querySelector('textarea');
        function update() {
            var rated = Array.prototype.some.call(radios, function (r) { return r.checked; });
            var written = comment.value.trim() !== '';
            var started = rated || written;
            comment.required = started;
            radios.forEach(function (r) { r.required = started; });
            row.classList.toggle('filled', started);
        }
        radios.forEach(function (r) { r.addEventListener('change', update); });
        comment.addEventListener('input', update);
        update();
    });

    // A row's "Write" on the home card (owner's picture, 2026-12-07): the pop-up opens (open-dialog.js)
    // and shows that person's row, its first rating ready to pick.
    document.querySelectorAll('[data-hire-row-target]').forEach(function (b) {
        b.addEventListener('click', function () {
            var row = document.getElementById(b.getAttribute('data-hire-row-target'));
            if (!row) {
                return;
            }
            setTimeout(function () {
                row.scrollIntoView({ block: 'center' });
                var first = row.querySelector('input[type="radio"]');
                if (first) {
                    first.focus({ preventScroll: true });
                }
            }, 50);
        });
    });
})();
