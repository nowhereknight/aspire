/*
 * Show / hide password button (the eye next to the password field on the HR
 * sign-in page). Only changes how the field is displayed in this browser;
 * nothing is sent anywhere. The password is hidden again before the form is
 * submitted, so the browser does not offer to remember it as plain text.
 */
(function () {
    'use strict';

    document.querySelectorAll('.password-toggle').forEach(function (button) {
        var field = document.getElementById(button.getAttribute('aria-controls'));
        if (!field) {
            return;
        }

        function show(visible) {
            field.type = visible ? 'text' : 'password';
            button.setAttribute('aria-pressed', visible ? 'true' : 'false');
            button.setAttribute('aria-label', visible ? button.dataset.labelHide : button.dataset.labelShow);
            button.classList.toggle('is-shown', visible);
        }

        button.hidden = false;
        button.addEventListener('click', function () {
            show(field.type === 'password');
            field.focus();
        });
        if (field.form) {
            field.form.addEventListener('submit', function () {
                show(false);
            });
        }
    });
})();
