/*
 * "Tick all" boxes (overtime page, Phase 8): a box with data-check-all="g" ticks or unticks
 * every box whose data-check-group lists "g" (space-separated groups).
 */
(function () {
    'use strict';
    document.querySelectorAll('[data-check-all]').forEach(function (all) {
        var group = all.getAttribute('data-check-all');
        all.addEventListener('change', function () {
            document.querySelectorAll('[data-check-group]').forEach(function (box) {
                if (box.getAttribute('data-check-group').split(' ').indexOf(group) >= 0) {
                    box.checked = all.checked;
                }
            });
        });
    });
})();
