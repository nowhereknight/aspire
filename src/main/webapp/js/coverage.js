/*
 * Coverage finder (owner's design, 2026-12-04): tapping a section on the left shows its
 * people on the right without reloading the page. The address and the filter form keep
 * the chosen section, so a reload or the "Currently present" tick opens the same one.
 * Without scripts each section is a normal link (the page reloads with ?section=).
 */
(function () {
    'use strict';

    var field = document.querySelector('[data-cov-section-field]');

    document.querySelectorAll('[data-cov-pick]').forEach(function (row) {
        row.addEventListener('click', function (e) {
            if (e.ctrlKey || e.metaKey || e.shiftKey) {
                return; // opening in a new tab: let the link work
            }
            e.preventDefault();
            var id = row.getAttribute('data-cov-pick');
            document.querySelectorAll('[data-cov-pick]').forEach(function (r) {
                r.classList.toggle('on', r === row);
            });
            document.querySelectorAll('[data-cov-section]').forEach(function (d) {
                d.hidden = d.getAttribute('data-cov-section') !== id;
            });
            if (field) {
                field.value = id;
            }
            if (window.history && history.replaceState) {
                history.replaceState(null, '', row.href);
            }
        });
    });
})();
