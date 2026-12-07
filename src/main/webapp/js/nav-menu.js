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

    // Side bar (owner, 2026-12-05): icons only until it is opened. It opens over the page
    // while a mouse is on it (laptop), or with a tap (iPad: the first tap only opens it, it
    // does not follow the link). It closes when the mouse leaves, on a tap or click elsewhere,
    // or with Escape. While a box inside it is in use (the "Test time" date), the mouse
    // leaving does not close it, so the date picker can be used. Its groups fold open in
    // place and are not drop-downs, so the rules above do not touch them.
    var sidebar = document.getElementById('sidebar');
    var lastPointer = 'mouse';
    var closeTimer = null;

    function isOpen() {
        return document.body.classList.contains('sidebar-open');
    }

    function setSidebar(open) {
        clearTimeout(closeTimer);
        document.body.classList.toggle('sidebar-open', open);
        if (!open && sidebar) {
            sidebar.querySelectorAll('.nav-group[open]').forEach(function (g) { g.open = false; });
        }
    }

    function typing() {
        var a = document.activeElement;
        return a && sidebar.contains(a) && /^(INPUT|SELECT|TEXTAREA)$/.test(a.tagName);
    }

    if (sidebar) {
        document.addEventListener('pointerdown', function (e) { lastPointer = e.pointerType || 'mouse'; }, true);
        sidebar.addEventListener('pointerenter', function (e) {
            if (e.pointerType === 'mouse') {
                setSidebar(true);
            }
        });
        sidebar.addEventListener('pointerleave', function (e) {
            if (e.pointerType === 'mouse' && !typing()) {
                closeTimer = setTimeout(function () { setSidebar(false); }, 200);
            }
        });
        // A tap on the closed side bar (touch or pen) only opens it.
        sidebar.addEventListener('click', function (e) {
            if (!isOpen() && lastPointer !== 'mouse') {
                e.preventDefault();
                e.stopPropagation();
                setSidebar(true);
            }
        }, true);
        // A tap or click anywhere else closes it.
        document.addEventListener('click', function (e) {
            if (isOpen() && !sidebar.contains(e.target)) {
                setSidebar(false);
            }
        });
        // Keyboard: moving into it opens it, moving out closes it.
        sidebar.addEventListener('focusin', function () {
            if (lastPointer === 'mouse' || isOpen()) {
                setSidebar(true);
            }
        });
        sidebar.addEventListener('focusout', function (e) {
            if (e.relatedTarget && !sidebar.contains(e.relatedTarget)) {
                setSidebar(false);
            }
        });
    }

    document.addEventListener('keydown', function (e) {
        if (e.key === 'Escape') {
            closeAll(null);
            setSidebar(false);
        }
    });
})();