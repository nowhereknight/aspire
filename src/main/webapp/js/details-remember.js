/*
 * Folding sections that remember whether they are open (owner, 2026-12-07; first used by the graphs on
 * the New hires list): <details data-remember="some-name">. Kept for the browser tab only
 * (sessionStorage), so a new tab or a new sign-in starts with the page's own default.
 */
(function () {
    'use strict';
    document.querySelectorAll('details[data-remember]').forEach(function (d) {
        var key = 'aspire.fold.' + d.getAttribute('data-remember');
        try {
            var saved = sessionStorage.getItem(key);
            if (saved === 'open') { d.open = true; }
            if (saved === 'closed') { d.open = false; }
        } catch (e) { /* storage blocked: keep the default */ }
        d.addEventListener('toggle', function () {
            try { sessionStorage.setItem(key, d.open ? 'open' : 'closed'); } catch (e) { /* ignore */ }
        });
    });
}());
