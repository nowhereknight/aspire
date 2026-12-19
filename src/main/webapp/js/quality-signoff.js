/*
 * Team members sign a quality defect on the tablet (owner, 2026-12-11; quality/signoff.jsp).
 * A row's "Sign" button opens the one pop-up with that person's name, a clean signature box and their
 * employee id in the form; Cancel (or Escape) closes it without saving.
 */
(function () {
    'use strict';
    var dialog = document.getElementById('worker-sign');
    if (!dialog || typeof dialog.showModal !== 'function') { return; }
    var title = dialog.querySelector('[data-sign-title]');
    var employee = dialog.querySelector('[data-sign-employee]');
    var clear = dialog.querySelector('[data-pad-clear]');

    document.querySelectorAll('[data-sign-worker]').forEach(function (button) {
        button.addEventListener('click', function () {
            employee.value = button.getAttribute('data-sign-worker');
            title.textContent = button.getAttribute('data-sign-name');
            if (clear) { clear.click(); }   // a new person starts with an empty box
            dialog.showModal();
        });
    });
    dialog.querySelector('[data-sign-cancel]').addEventListener('click', function () {
        dialog.close();
    });
})();
