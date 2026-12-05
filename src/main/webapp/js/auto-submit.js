/*
 * Forms marked data-auto-submit (owner, 2026-12-03; daily roster list: date and shift)
 * send themselves as soon as a box or list is changed, so no "Apply" tap is needed.
 * The form's own button stays for keyboards and when scripts are off.
 */
(function () {
    'use strict';

    document.querySelectorAll('form[data-auto-submit]').forEach(function (form) {
        form.querySelectorAll('select, input[type="date"], input[type="checkbox"]').forEach(function (field) {
            field.addEventListener('change', function () {
                // A date typed digit by digit is "changed" after each part: wait for a
                // whole, sensible year.
                if (field.type === 'date' && !(Number(field.value.slice(0, 4)) >= 2000)) {
                    return;
                }
                if (field.checkValidity()) {
                    form.submit();
                }
            });
        });
    });
})();
