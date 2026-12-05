/* "Print" buttons (data-print): open the browser's print window (print or save as PDF). */
(function () {
    'use strict';
    document.querySelectorAll('[data-print]').forEach(function (b) {
        b.addEventListener('click', function () { window.print(); });
    });
})();
