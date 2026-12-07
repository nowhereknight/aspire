/*
 * Training score box (owner, 2026-12-07): while a score is typed, a score under the passing
 * score turns the box light red and shows a warning, so "10" typed for 100 % is caught
 * before saving. Only a warning: the score can still be saved (it is then Not passed).
 * Markup: [data-score-field data-passing] around the input, [data-score-low] the warning.
 */
(function () {
    'use strict';

    document.querySelectorAll('[data-score-field]').forEach(function (field) {
        var input = field.querySelector('input');
        var passing = parseFloat(field.getAttribute('data-passing'));
        var form = field.closest('form');
        var warn = form ? form.querySelector('[data-score-low]') : null;
        if (!input || isNaN(passing)) {
            return;
        }
        function check() {
            var v = parseFloat(input.value);
            var low = input.value !== '' && !isNaN(v) && v < passing;
            field.classList.toggle('below', low);
            if (warn) {
                warn.hidden = !low;
            }
        }
        input.addEventListener('input', check);
        input.addEventListener('change', check);
        check();
    });
}());
