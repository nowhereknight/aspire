/*
 * Roster page layout (owner's design, 2026-12-03; markup in WEB-INF/jsp/roster/roster.jsp).
 *
 * - "Staffing" / "Break coverage" tabs (data-view-tabs): one shown at a time
 *   (#breaks in the address opens Break coverage).
 * - One button per line of the roster (data-line-parts): shows that line's sections
 *   only, and its layout picture on the right (the map panel's "map-show" event; a line
 *   with no picture of its own shows the picture its stations are marked on, if any).
 *   The line chosen is remembered for this roster while the browser tab is open; a link
 *   to #section-<id> opens that section's line. A red dot = a section of that line is
 *   in red; a green dot = every section of it has everyone marked present. Buttons that do not fit scroll sideways (owner, 2026-12-03, instead of a
 *   "More" menu): arrows at both ends, swipe on a touch screen, and a dot per "page"
 *   of buttons under the row (tap a dot to go there).
 * - Jumping to #section-<id> never leaves the whole-screen page scrolled (unstick).
 * Without this script every section is listed, one line after the other.
 */
(function () {
    'use strict';

    // ---------------------------------------------------------------- Staffing / Break coverage
    var viewTabs = document.querySelector('[data-view-tabs]');
    if (viewTabs) {
        var viewButtons = viewTabs.querySelectorAll('[data-view]');
        var showView = function (name) {
            viewButtons.forEach(function (b) { b.setAttribute('aria-selected', b.getAttribute('data-view') === name ? 'true' : 'false'); });
            document.querySelectorAll('[data-view-panel]').forEach(function (p) {
                p.hidden = p.getAttribute('data-view-panel') !== name;
            });
            // "Add all" / "Save places" only make sense on Staffing (owner, 2026-12-03).
            document.querySelectorAll('[data-staffing-only]').forEach(function (el) {
                el.hidden = name !== 'staffing';
            });
            // The bar itself goes when nothing is left in it (e.g. a confirmed roster).
            document.querySelectorAll('.roster-bar').forEach(function (b) {
                b.hidden = !b.querySelector(':scope > :not([hidden])');
            });
            // Things measured while hidden (line buttons, picture size) are measured again.
            window.dispatchEvent(new Event('resize'));
        };
        viewTabs.hidden = false;
        viewButtons.forEach(function (b) {
            b.addEventListener('click', function () { showView(b.getAttribute('data-view')); });
        });
        showView(location.hash === '#breaks' ? 'breaks' : 'staffing');
    }

    // ---------------------------------------------------------------- one line at a time
    var bar = document.querySelector('[data-line-parts]');
    var panel = document.querySelector('[data-map-panel]');
    var sections = document.querySelectorAll('.roster-section[data-part]');
    var heads = document.querySelectorAll('.roster-line-part[data-part]');
    var key = 'aspire-roster-part:' + location.pathname + location.search;

    function chips() {
        return bar ? bar.querySelectorAll('[data-part]') : [];
    }

    function nameOf(part) {
        var c = bar ? bar.querySelector('.line-parts-chips [data-part="' + part + '"]') : null;
        if (c) {
            return c.textContent.trim();
        }
        var h = document.querySelector('.roster-line-part[data-part="' + part + '"] .roster-line-name');
        return h ? h.textContent.trim() : '';
    }

    // The picture to show for a line: its own, else the one its stations are marked on.
    function pictureOf(part) {
        if (!panel) {
            return null;
        }
        if (panel.querySelector('[data-map-page="' + part + '"]')) {
            return part;
        }
        var found = null;
        document.querySelectorAll('.roster-section[data-part="' + part + '"]').forEach(function (s) {
            if (found) {
                return;
            }
            var id = s.id.replace('section-', '');
            var spot = panel.querySelector('.layout-spot[data-section="' + id + '"]');
            var page = spot ? spot.closest('[data-map-page]') : null;
            if (page) {
                found = page.getAttribute('data-map-page');
            }
        });
        return found || 'none';
    }

    function select(part) {
        if (bar) {
            sections.forEach(function (s) { s.hidden = s.getAttribute('data-part') !== part; });
            // A grouped line's head stays for its "Won't run today" switch (owner, 2026-12-21).
            heads.forEach(function (h) {
                h.hidden = h.getAttribute('data-part') !== part || !h.querySelector('.line-off-bar');
            });
            chips().forEach(function (c) {
                var on = c.getAttribute('data-part') === part;
                c.setAttribute('aria-pressed', on ? 'true' : 'false');
                if (on) {
                    showChip(c);
                }
            });
            try { sessionStorage.setItem(key, part); } catch (e) { /* private mode */ }
        }
        if (panel) {
            panel.dispatchEvent(new CustomEvent('map-show', { detail: pictureOf(part) }));
            var slot = panel.querySelector('[data-map-title-slot]');
            if (slot) {
                slot.textContent = nameOf(part);
            }
        }
    }

    // ---------------------------------------------------------------- scrolling line buttons
    var row = bar ? bar.querySelector('.line-parts-chips') : null;
    var prev = bar ? bar.querySelector('[data-parts-prev]') : null;
    var next = bar ? bar.querySelector('[data-parts-next]') : null;
    var dots = document.querySelector('[data-parts-dots]');

    // Number of "pages" of buttons (one page = the width of the row).
    function pageCount() {
        return row && row.clientWidth ? Math.max(1, Math.ceil((row.scrollWidth - 2) / row.clientWidth)) : 1;
    }

    function pageNow() {
        if (row.scrollLeft + row.clientWidth >= row.scrollWidth - 2) {
            return pageCount() - 1; // at the end
        }
        return Math.round(row.scrollLeft / row.clientWidth);
    }

    function goTo(left) {
        row.scrollTo({ left: Math.max(0, left), behavior: 'smooth' });
    }

    // The chosen button is always in view.
    function showChip(c) {
        if (!row) {
            return;
        }
        var left = c.offsetLeft - row.offsetLeft;
        if (left < row.scrollLeft || left + c.offsetWidth > row.scrollLeft + row.clientWidth) {
            goTo(left - (row.clientWidth - c.offsetWidth) / 2);
        }
    }

    // Arrows greyed at the ends; arrows and dots hidden when every button fits.
    function update() {
        var pages = pageCount();
        var scrolls = pages > 1;
        bar.classList.toggle('scrolls', scrolls);
        prev.disabled = !scrolls || row.scrollLeft <= 2;
        next.disabled = !scrolls || row.scrollLeft + row.clientWidth >= row.scrollWidth - 2;
        if (!dots) {
            return;
        }
        dots.hidden = !scrolls;
        if (dots.children.length !== pages) {
            dots.textContent = '';
            for (var i = 0; i < pages; i++) {
                var d = document.createElement('button');
                d.type = 'button';
                d.className = 'parts-dot';
                d.setAttribute('aria-label', String(i + 1));
                d.setAttribute('data-page', String(i));
                dots.appendChild(d);
            }
        }
        var now = pageNow();
        Array.prototype.forEach.call(dots.children, function (d, i) {
            d.setAttribute('aria-current', i === now ? 'true' : 'false');
        });
    }
    function partOfHash() {
        var m = /^#section-(\d+)$/.exec(location.hash);
        var s = m ? document.getElementById('section-' + m[1]) : null;
        return s ? s.getAttribute('data-part') : null;
    }

    if (bar) {
        bar.hidden = false;
        chips().forEach(function (c, i) {
            c.setAttribute('data-order', String(i));
            // Red dot: a section of this line is in red.
            var part = c.getAttribute('data-part');
            var red = document.querySelector('.roster-section.red[data-part="' + part + '"]');
            c.classList.toggle('issue', !!red);
            // Green dot (owner, 2026-12-04): every section of this line has everyone marked
            // present and nothing wrong (data-all-present, the same rule that folds a card).
            var cards = document.querySelectorAll('.roster-section[data-part="' + part + '"]');
            // (An optional section left empty does not count; at least one card must be present.)
            var allPresent = !red && Array.prototype.some.call(cards, function (s) {
                return s.hasAttribute('data-all-present');
            }) && Array.prototype.every.call(cards, function (s) {
                return s.hasAttribute('data-all-present') || s.hasAttribute('data-optional-empty');
            });
            c.classList.toggle('all-present', allPresent);
            c.addEventListener('click', function () { select(part); });
        });
        prev.addEventListener('click', function () { goTo(row.scrollLeft - row.clientWidth * 0.8); });
        next.addEventListener('click', function () { goTo(row.scrollLeft + row.clientWidth * 0.8); });
        if (dots) {
            dots.addEventListener('click', function (e) {
                var d = e.target.closest('[data-page]');
                if (d) {
                    goTo(Number(d.getAttribute('data-page')) * row.clientWidth);
                }
            });
        }
        var scrollTimer = null;
        row.addEventListener('scroll', function () {
            clearTimeout(scrollTimer);
            scrollTimer = setTimeout(update, 60);
        });
        update();
        var resizeTimer = null;
        window.addEventListener('resize', function () {
            clearTimeout(resizeTimer);
            resizeTimer = setTimeout(update, 150);
        });
    }

    var first = sections.length ? sections[0].getAttribute('data-part') : null;
    var start = partOfHash();
    if (!start && bar) {
        try { start = sessionStorage.getItem(key); } catch (e) { /* private mode */ }
        if (start && !bar.querySelector('[data-part="' + start + '"]')) {
            start = null;
        }
    }
    if (first) {
        select(start || first);
    }
    /**
     * Whole-screen page (owner, 2026-12-03): only the panels scroll. Jumping to a section
     * (after "Add all" / "Save places" the address ends in #section-<id>) also scrolled the
     * page itself, which cannot be scrolled back by hand: the screen got stuck at the bottom.
     * So after any jump, every container that is not meant to scroll (overflow hidden) goes
     * back to its top; only the section's own panel (the nearest one that scrolls) keeps
     * its scroll. Only on the whole-screen layout (body.fit-screen with overflow hidden);
     * on small screens the page scrolls normally and nothing is undone.
     */
    function unstick(el) {
        if (!el || getComputedStyle(document.body).overflowY !== 'hidden') {
            return;
        }
        var panel = null;
        for (var n = el.parentElement; n && n !== document.body; n = n.parentElement) {
            var ov = getComputedStyle(n).overflowY;
            if (!panel && (ov === 'auto' || ov === 'scroll') && n.scrollHeight > n.clientHeight) {
                panel = n; // the section list: keeps its scroll
            } else if (n.scrollTop) {
                n.scrollTop = 0;
            }
        }
        document.documentElement.scrollTop = 0;
        document.body.scrollTop = 0;
    }
    function reveal(el) {
        el.scrollIntoView({ block: 'start' });
        unstick(el);
    }
    function hashTarget() {
        return location.hash.length > 1 ? document.getElementById(location.hash.substring(1)) : null;
    }
    if (partOfHash()) {
        var target = hashTarget();
        if (target) {
            reveal(target);
        }
    }
    // The browser's own jump to the #mark can come after this script: undo it again.
    window.addEventListener('load', function () {
        var t = hashTarget();
        if (t) {
            unstick(t);
        }
    });

    window.addEventListener('hashchange', function () {
        if (location.hash === '#breaks' && viewTabs) {
            viewTabs.querySelector('[data-view="breaks"]').click();
            return;
        }
        var p = partOfHash();
        if (p) {
            if (viewTabs) {
                viewTabs.querySelector('[data-view="staffing"]').click();
            }
            select(p);
            reveal(document.getElementById(location.hash.substring(1)));
        } else if (hashTarget()) {
            unstick(hashTarget());
        }
    });
})();
