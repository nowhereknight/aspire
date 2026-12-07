/*
 * A button with data-open-dialog="<id>" opens that <dialog> as a pop-up over the page
 * (e.g. "Change" next to the minimum qualified on the section page). The pop-up's
 * Cancel button (formmethod="dialog") and Escape close it without saving.
 */
(function () {
    'use strict';

    document.querySelectorAll('[data-open-dialog]').forEach(function (button) {
        var dialog = document.getElementById(button.getAttribute('data-open-dialog'));
        if (!dialog || typeof dialog.showModal !== 'function') {
            return;
        }
        button.addEventListener('click', function () {
            show(dialog);
        });
    });

    function show(dialog) {
        dialog.showModal();
        var first = dialog.querySelector('input:not([type="hidden"])');
        if (first) {
            first.focus();
            if (typeof first.select === 'function') {
                first.select();
            }
        }
    }

    // A dialog with data-open-on-load opens by itself (e.g. "+ New training session" from
    // another page lands on the sessions list with ?new=1; 2026-12-05).
    document.querySelectorAll('dialog[data-open-on-load]').forEach(function (dialog) {
        if (typeof dialog.showModal === 'function') {
            show(dialog);
        }
    });
})();
