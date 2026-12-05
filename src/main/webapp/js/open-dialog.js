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
            dialog.showModal();
            var first = dialog.querySelector('input:not([type="hidden"])');
            if (first) {
                first.focus();
                first.select();
            }
        });
    });
})();
