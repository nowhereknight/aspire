/*
 * The "certify the people you just added" pop-up on the roster page (owner, 2026-11-30).
 *
 * The page lists one panel per person, each with its own assessment form. This script:
 *  - opens the pop-up as a window over the page;
 *  - shows ONE person at a time, starting with the first one not assessed yet (or the
 *    one named in the address after #, when the server sends us back after a problem);
 *  - builds the pager under it, like  < 1 2 3 ... 10 >  plus "2 of 10"; people already
 *    assessed are ticked;
 *  - "Skip" moves to the next person (nothing is saved);
 *  - Escape = "Close, assess later" (so the pop-up does not come back by itself).
 * Saving a form is a normal page submit; the server comes back here on the next person.
 * Without this script every person is listed one under the other and everything works.
 */
(function () {
    'use strict';

    var popup = document.getElementById('certify-popup');
    if (!popup) {
        return;
    }
    var panels = Array.prototype.slice.call(popup.querySelectorAll('.certify-panel'));
    var pager = popup.querySelector('.pager-pills');
    var ofText = popup.getAttribute('data-of-text') || '{0} / {1}';
    var current = 0;

    function isDone(i) {
        return panels[i].getAttribute('data-done') === 'true';
    }

    /** Page numbers to show: all when few, else first, last and the ones around the current. */
    function pageList() {
        var n = panels.length;
        if (n <= 7) {
            return panels.map(function (p, i) { return i; });
        }
        var out = [0];
        var from = Math.max(1, current - 1);
        var to = Math.min(n - 2, current + 1);
        if (current <= 2) { from = 1; to = 3; }
        if (current >= n - 3) { from = n - 4; to = n - 2; }
        if (from > 1) { out.push(-1); }          // -1 = "..."
        for (var i = from; i <= to; i++) { out.push(i); }
        if (to < n - 2) { out.push(-1); }
        out.push(n - 1);
        return out;
    }

    function button(label, index, extraClass, aria) {
        var b = document.createElement('button');
        b.type = 'button';
        b.className = 'pill' + (extraClass ? ' ' + extraClass : '');
        b.textContent = label;
        if (aria) {
            b.setAttribute('aria-label', aria);
        }
        if (index === null) {
            b.disabled = true;
        } else {
            b.addEventListener('click', function () { show(index); });
        }
        return b;
    }

    function drawPager() {
        pager.innerHTML = '';
        pager.hidden = panels.length < 2;
        if (pager.hidden) {
            return;
        }
        pager.appendChild(button('‹', current > 0 ? current - 1 : null, 'arrow',
                popup.getAttribute('data-prev-text')));
        pageList().forEach(function (i) {
            if (i < 0) {
                var dots = document.createElement('span');
                dots.className = 'pill dots';
                dots.textContent = '…';
                pager.appendChild(dots);
                return;
            }
            var b = button(String(i + 1), i, (i === current ? 'current' : '') + (isDone(i) ? ' done' : ''));
            if (i === current) {
                b.setAttribute('aria-current', 'page');
            }
            pager.appendChild(b);
        });
        pager.appendChild(button('›', current < panels.length - 1 ? current + 1 : null, 'arrow',
                popup.getAttribute('data-next-text')));
        var count = document.createElement('span');
        count.className = 'pager-count';
        count.textContent = ofText.replace('{0}', String(current + 1)).replace('{1}', String(panels.length));
        pager.appendChild(count);
    }

    function show(i) {
        current = i;
        panels.forEach(function (p, n) { p.hidden = n !== i; });
        drawPager();
        var first = panels[i].querySelector('input[type="radio"], button');
        if (first) {
            first.focus();
        }
    }

    /** The next person not assessed yet after i (wrapping round), else just the next one. */
    function nextFrom(i) {
        for (var k = 1; k <= panels.length; k++) {
            var j = (i + k) % panels.length;
            if (!isDone(j)) {
                return j;
            }
        }
        return (i + 1) % panels.length;
    }

    panels.forEach(function (p, i) {
        p.querySelectorAll('[data-skip]').forEach(function (b) {
            b.addEventListener('click', function () {
                // Only one worker: "Skip for now" = close, assess later (their row keeps "Assess").
                var close = popup.querySelector('.certify-close');
                if (panels.length === 1 && close) {
                    close.submit();
                } else {
                    show(nextFrom(i));
                }
            });
        });
    });

    // Escape: close for good ("Close, assess later"), not just hide until the next page.
    popup.addEventListener('cancel', function (e) {
        e.preventDefault();
        var close = popup.querySelector('.certify-close');
        if (close) {
            close.submit();
        }
    });

    // Start: the person named after # (sent back after a problem), else the first not done.
    var start = -1;
    if (location.hash) {
        panels.forEach(function (p, i) { if ('#' + p.id === location.hash) { start = i; } });
    }
    if (start < 0) {
        start = isDone(0) ? nextFrom(0) : 0;
    }
    if (typeof popup.showModal === 'function') {
        popup.close();
        popup.showModal();
    }
    show(start);
})();
