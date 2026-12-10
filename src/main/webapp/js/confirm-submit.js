/*
 * "Are you sure?" before a form that cannot be undone easily (e.g. Clear roster):
 * a form with data-confirm="question" is only sent if the person answers OK.
 * A submit BUTTON may carry its own data-confirm (2026-12-10: the roster list's bulk buttons,
 * one form, two buttons): that question is asked when that button sends the form.
 * Without this script the form is sent straight away (the server still checks who may).
 */
(function () {
    'use strict';

    // A page may include this script more than once (e.g. Clear roster + Not running):
    // each form is set up only once, so the question is asked once.
    document.querySelectorAll('form:not([data-confirm-ready])').forEach(function (form) {
        form.setAttribute('data-confirm-ready', '');
        form.addEventListener('submit', function (e) {
            var button = e.submitter;
            var question = button && button.getAttribute('data-confirm')
                ? button.getAttribute('data-confirm') : form.getAttribute('data-confirm');
            if (question && !window.confirm(question)) {
                e.preventDefault();
            }
        });
    });
})();
