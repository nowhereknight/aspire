/*
 * A list inside .pick-wrap gets the class "empty" on its wrapper while nothing is chosen
 * (value ""), so the page can show an icon and an amber edge ("Unassigned", "No driver
 * assigned", "Follow parent line"; owner's pictures, 2026-12-07). Kept in step as the
 * person changes the list.
 */
(function () {
    'use strict';

    document.querySelectorAll('.pick-wrap > select').forEach(function (select) {
        function sync() {
            select.parentNode.classList.toggle('empty', select.value === '');
        }
        select.addEventListener('change', sync);
        sync();
    });
})();
