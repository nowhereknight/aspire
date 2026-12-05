/*
 * Area picture panel (owner, 2026-12-03; markup in WEB-INF/jspf/layout-panel.jspf).
 *
 * - One picture at a time: the tabs (data-map-tab) switch between plant layouts.
 *   The last tab chosen is remembered for this page while the browser tab is open.
 * - Zoom: "Fit" = the whole picture fits the panel (shown as 100%); - and + zoom out
 *   and in around the middle of what is shown. The boxes on the picture are placed in
 *   percent (js/layout-map.js), so they follow the picture's size.
 * - With a mouse, a zoomed picture can be dragged to move around (touch screens
 *   scroll with a finger anyway).
 * - A page can pick the picture itself (roster page: the line buttons): the panel has
 *   data-map-external and the page sends it a "map-show" event with the picture's key
 *   (data-map-page). The page's data-map-title goes into [data-map-title-slot].
 */
(function () {
    'use strict';

    var STEPS = [0.5, 0.75, 1, 1.25, 1.5, 2, 2.5, 3, 4];

    document.querySelectorAll('[data-map-panel]').forEach(function (panel) {
        var pages = panel.querySelectorAll('[data-map-page]');
        var tabs = panel.querySelectorAll('[data-map-tab]');
        var value = panel.querySelector('.map-zoom-value');
        var zoom = 1;
        var key = 'aspire-map-tab:' + location.pathname;

        function current() {
            for (var i = 0; i < pages.length; i++) {
                if (!pages[i].hidden) {
                    return pages[i];
                }
            }
            return pages[0];
        }

        // Width (px) at which the whole picture fits the visible part of the page.
        function fitWidth(page) {
            var img = page.querySelector('.layout-img');
            var natW = Number(img.getAttribute('width')) || img.naturalWidth || 1;
            var natH = Number(img.getAttribute('height')) || img.naturalHeight || 1;
            var availW = page.clientWidth - 16;
            var availH = page.clientHeight - 40; // room for the names above the boxes
            // Line pictures (roster): the section buttons under the picture must show too,
            // without scrolling (owner, 2026-12-03). Their row is as wide as the panel.
            var legend = page.querySelector('.layout-legend');
            if (legend && legend.offsetHeight) {
                availH -= legend.offsetHeight + 18;
            }
            var w = availW;
            if (page.clientHeight > 160) { // the panel has a set height (whole-screen pages)
                w = Math.min(availW, Math.max(80, availH) * natW / natH);
            }
            return Math.max(120, Math.floor(w));
        }

        function apply(keepCentre) {
            var page = current();
            var img = page.querySelector('.layout-img');
            if (!img) {
                return;
            }
            var cx = 0.5, cy = 0.5;
            if (keepCentre && page.scrollWidth > 0) {
                cx = (page.scrollLeft + page.clientWidth / 2) / page.scrollWidth;
                cy = (page.scrollTop + page.clientHeight / 2) / page.scrollHeight;
            }
            img.style.maxWidth = 'none';
            img.style.maxHeight = 'none';
            img.style.height = 'auto';
            img.style.width = Math.round(fitWidth(page) * zoom) + 'px';
            if (keepCentre) {
                page.scrollLeft = cx * page.scrollWidth - page.clientWidth / 2;
                page.scrollTop = cy * page.scrollHeight - page.clientHeight / 2;
            }
            if (value) {
                value.textContent = Math.round(zoom * 100) + '%';
            }
        }

        var titleSlot = panel.querySelector('[data-map-title-slot]');
        var zoomBox = panel.querySelector('.map-zoom');

        function show(which) {
            var found = false;
            pages.forEach(function (p) {
                p.hidden = p.getAttribute('data-map-page') !== which;
                found = found || !p.hidden;
            });
            if (!found && pages.length) {
                pages[0].hidden = false;
                which = pages[0].getAttribute('data-map-page');
            }
            tabs.forEach(function (t) { t.setAttribute('aria-selected', t.getAttribute('data-map-tab') === which ? 'true' : 'false'); });
            var page = current();
            if (titleSlot && page) {
                titleSlot.textContent = page.getAttribute('data-map-title') || '';
            }
            // A page with no picture (roster: a line without one): no zoom buttons.
            if (zoomBox) {
                zoomBox.hidden = !page || !page.querySelector('.layout-img');
            }
            zoom = 1;
            apply(false);
            if (!panel.hasAttribute('data-map-external')) {
                try { sessionStorage.setItem(key, which); } catch (e) { /* private mode */ }
            }
        }

        tabs.forEach(function (t) {
            t.addEventListener('click', function () { show(t.getAttribute('data-map-tab')); });
        });
        panel.addEventListener('map-show', function (e) { show(String(e.detail)); });

        panel.querySelectorAll('[data-zoom]').forEach(function (b) {
            b.addEventListener('click', function () {
                var what = b.getAttribute('data-zoom');
                if (what === 'fit') {
                    zoom = 1;
                    apply(false);
                    return;
                }
                var i = STEPS.indexOf(zoom);
                if (i < 0) {
                    i = STEPS.indexOf(1);
                }
                i = what === 'in' ? Math.min(STEPS.length - 1, i + 1) : Math.max(0, i - 1);
                zoom = STEPS[i];
                apply(true);
            });
        });

        // Drag with the mouse to move around a zoomed picture.
        pages.forEach(function (page) {
            var drag = null;
            page.addEventListener('pointerdown', function (e) {
                if (e.pointerType !== 'mouse' || e.button !== 0 || e.target.closest('.layout-spot, .layout-card, a, button')) {
                    return;
                }
                drag = { x: e.clientX, y: e.clientY, left: page.scrollLeft, top: page.scrollTop };
                page.classList.add('dragging');
            });
            page.addEventListener('pointermove', function (e) {
                if (drag) {
                    page.scrollLeft = drag.left - (e.clientX - drag.x);
                    page.scrollTop = drag.top - (e.clientY - drag.y);
                }
            });
            function stop() {
                drag = null;
                page.classList.remove('dragging');
            }
            page.addEventListener('pointerup', stop);
            page.addEventListener('pointerleave', stop);
        });

        var resizeTimer = null;
        window.addEventListener('resize', function () {
            clearTimeout(resizeTimer);
            resizeTimer = setTimeout(function () { apply(false); }, 150);
        });

        if (!panel.hasAttribute('data-map-external')) {
            var start = null;
            try { start = sessionStorage.getItem(key); } catch (e) { /* private mode */ }
            show(start === null ? '0' : start);
        }
    });
})();
