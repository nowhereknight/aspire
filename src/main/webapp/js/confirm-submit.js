/*
 * "Are you sure?" before a form that cannot be undone easily (e.g. Clear roster):
 * a form with data-confirm="question" is only sent if the person answers OK.
 * Without this script the form is sent straight away (the server still checks who may).
 */
(function () {
    'use strict';

    // A page may include this script more than once (e.g. Clear roster + Not running):
    // each form is set up only once, so the question is asked once.
    document.querySelectorAll('form[data-confirm]:not([data-confirm-ready])').forEach(function (form) {
        form.setAttribute('data-confirm-ready', '');
        form.addEventListener('submit', function (e) {
            if (!window.confirm(form.getAttribute('data-confirm'))) {
                e.preventDefault();
            }
        });
    });
})();
