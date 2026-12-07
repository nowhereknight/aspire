/*
 * Serving a warning (owner, 2026-12-05; warnings/warning.jsp): "Team member refuses to sign"
 * hides the agree / comment / signature part and asks for the reason instead (required then).
 * The server checks the same rules.
 */
(function () {
    'use strict';
    document.querySelectorAll('[data-warning-serve]').forEach(function (form) {
        var refused = form.querySelector('[data-refused]');
        var refusal = form.querySelector('[data-refusal]');
        var worker = form.querySelector('[data-worker-block]');
        if (!refused || !refusal || !worker) {
            return;
        }
        function show() {
            var off = refused.checked;
            refusal.hidden = !off;
            worker.hidden = off;
            refusal.querySelector('textarea').required = off;
            worker.querySelectorAll('input[type="radio"]').forEach(function (r, i) {
                r.required = !off && i === 0;
            });
        }
        refused.addEventListener('change', show);
        show();
    });
})();
