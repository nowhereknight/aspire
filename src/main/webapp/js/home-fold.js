/*
 * Folding home cards (owner, 2026-12-10: Daily roster and Shift attendance): <section data-fold-card="name">
 * with a <button data-fold-toggle> inside. The button (or a tap on the card's title, [data-fold-title])
 * adds / removes the class "folded"; the CSS then hides the picture and the details and keeps a compact
 * row (title, status, main button, alerts). Remembered for the browser tab only (sessionStorage), like
 * js/details-remember.js; a new tab or sign-in starts open.
 */
(function () {
    'use strict';
    document.querySelectorAll('[data-fold-card]').forEach(function (card) {
        var key = 'aspire.fold.' + card.getAttribute('data-fold-card');
        var button = card.querySelector('[data-fold-toggle]');
        if (!button) { return; }

        function show(folded) {
            card.classList.toggle('folded', folded);
            button.setAttribute('aria-expanded', folded ? 'false' : 'true');
        }
        function flip() {
            var folded = !card.classList.contains('folded');
            show(folded);
            try { sessionStorage.setItem(key, folded ? 'closed' : 'open'); } catch (e) { /* ignore */ }
        }

        try { show(sessionStorage.getItem(key) === 'closed'); } catch (e) { show(false); }
        button.addEventListener('click', flip);
        card.querySelectorAll('[data-fold-title]').forEach(function (title) {
            title.addEventListener('click', flip);
        });
    });

    // "View attendance lists" drop-down (Shift overview): closes on a tap elsewhere or Escape.
    document.addEventListener('click', function (e) {
        document.querySelectorAll('details.ov-lists[open]').forEach(function (d) {
            if (!d.contains(e.target)) { d.open = false; }
        });
    });
    document.addEventListener('keydown', function (e) {
        if (e.key === 'Escape') {
            document.querySelectorAll('details.ov-lists[open]').forEach(function (d) { d.open = false; });
        }
    });
}());
