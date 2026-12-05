/*
 * Roster: every section card (and the forklift driver card) folds (owner, 2026-12-04).
 * - The chevron in the card's head, or a tap on the head itself, hides or shows its body.
 *   The attendance stays visible in the head.
 * - A card where everyone is marked present and nothing is wrong (data-all-present) folds
 *   by itself, so it folds as soon as the last person is marked Present.
 * - A card the user folded or opened by hand stays that way across reloads (Add all,
 *   Present...; this browser tab only, sessionStorage), until attendance is marked on it
 *   again: then the rule above decides once more.
 * - A jump to a card with a problem (alert links, "#section-12") opens it; a jump to a
 *   folded card (after marking Present) scrolls to the card.
 */
(function () {
    'use strict';

    var KEY = 'aspire.rosterFolded'; // card id -> true (folded) / false (opened) by hand

    function load() {
        try {
            return JSON.parse(sessionStorage.getItem(KEY) || '{}');
        } catch (e) {
            return {};
        }
    }

    function save(state) {
        try {
            sessionStorage.setItem(KEY, JSON.stringify(state));
        } catch (e) {
            // storage full or off: folding still works, it is just not remembered
        }
    }

    var state = load();

    document.querySelectorAll('[data-section-fold]').forEach(function (button) {
        var id = button.getAttribute('data-section-fold');
        var card = button.closest('.roster-section');
        if (!card) {
            return;
        }
        var allPresent = card.hasAttribute('data-all-present');

        function set(isFolded) {
            card.classList.toggle('folded', isFolded);
            button.setAttribute('aria-expanded', isFolded ? 'false' : 'true');
        }

        function remember(isFolded) {
            state[id] = isFolded;
            save(state);
        }

        // The element the address jumps to, when it is this card or inside it.
        function target() {
            if (location.hash.length < 2) {
                return null;
            }
            var el = document.getElementById(decodeURIComponent(location.hash.slice(1)));
            return el && card.contains(el) ? el : null;
        }

        var folded = Object.prototype.hasOwnProperty.call(state, id) ? state[id] : allPresent;
        if (target() && !allPresent) {
            folded = false; // a jump to a card with a problem opens it
        }
        set(folded);
        if (folded && target()) {
            setTimeout(function () {
                card.scrollIntoView({ block: 'nearest' });
            }, 0);
        }

        window.addEventListener('hashchange', function () {
            if (target() && card.classList.contains('folded') && !allPresent) {
                set(false);
                remember(false);
            }
        });

        function toggle() {
            var now = !card.classList.contains('folded');
            set(now);
            remember(now);
        }

        button.addEventListener('click', function (e) {
            e.stopPropagation();
            toggle();
        });
        // Tapping the head (not a link or button in it) folds too: a bigger target on tablets.
        var head = button.closest('.section-head');
        if (head) {
            head.classList.add('foldable');
            head.addEventListener('click', function (e) {
                if (!e.target.closest('a, button, input, select, details')) {
                    toggle();
                }
            });
        }

        // Marking attendance on this card: forget the hand-made choice, so the card folds
        // when everyone is present (and opens again when someone is absent).
        card.querySelectorAll('form').forEach(function (form) {
            var action = form.querySelector('input[name="action"]');
            if (action && action.value === 'attendance') {
                form.addEventListener('submit', function () {
                    delete state[id];
                    save(state);
                });
            }
        });
    });
})();
