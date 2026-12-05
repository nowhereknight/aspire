/*
 * Drop-down groups in the top menu (Plant structure, Users). They open and close
 * on their own (HTML <details>); this only makes them behave like a menu:
 *  - opening one group closes the other;
 *  - tapping anywhere outside, or pressing Escape, closes them.
 * Without this script the menus still work.
 */
(function () {
    'use strict';

    var groups = document.querySelectorAll('.nav-group');

    function closeAll(except) {
        groups.forEach(function (g) {
            if (g !== except) {
                g.open = false;
            }
        });
    }

    groups.forEach(function (g) {
        g.addEventListener('toggle', function () {
            if (g.open) {
                closeAll(g);
            }
        });
    });

    document.addEventListener('click', function (e) {
        if (!e.target.closest('.nav-group')) {
            closeAll(null);
        }
    });

    document.addEventListener('keydown', function (e) {
        if (e.key === 'Escape') {
            closeAll(null);
        }
    });
})();
