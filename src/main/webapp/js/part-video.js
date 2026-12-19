/*
 * Part produced (owner, 2026-12-10; roster page): the small card over the layout picture with the part of
 * the line whose picture is on screen. There is one card per picture page ([data-part-for] = the page's
 * line id, see data-map-page in js/map-panel.js); when the panel switches page, the matching card shows
 * (none = no card). A video is still until the mouse is on it (plays, stops when the mouse leaves) or a tap
 * (iPad: plays / stops); a picture just shows. The minus button shrinks it to a "Part produced" chip; the
 * chip opens it again. Shrunk or not is remembered for the browser tab only (sessionStorage).
 */
(function () {
    'use strict';
    var KEY = 'aspire.partVideo.hidden';
    document.querySelectorAll('[data-part-video]').forEach(function (box) {
        var panel = box.closest('[data-map-panel]') || document;
        var cards = box.querySelectorAll('[data-part-card]');
        var chip = box.querySelector('[data-part-open]');
        var pages = panel.querySelectorAll('[data-map-page]');
        var hover = window.matchMedia && window.matchMedia('(hover: hover)').matches;
        var shrunk = false;
        try { shrunk = sessionStorage.getItem(KEY) === '1'; } catch (e) { /* ignore */ }

        function play(video) { var p = video.play(); if (p && p.catch) { p.catch(function () { /* blocked */ }); } }

        /** The line id of the picture page on screen ('' when none). */
        function currentPage() {
            for (var i = 0; i < pages.length; i++) {
                if (!pages[i].hidden) { return pages[i].getAttribute('data-map-page'); }
            }
            return '';
        }

        function update() {
            var page = currentPage();
            var any = false;
            cards.forEach(function (card) {
                var show = !shrunk && card.getAttribute('data-part-for') === page;
                card.hidden = !show;
                if (!show) {
                    var v = card.querySelector('video');
                    if (v) { v.pause(); }
                }
                any = any || card.getAttribute('data-part-for') === page;
            });
            chip.hidden = !(shrunk && any);
        }

        function shrink(value) {
            shrunk = value;
            try { sessionStorage.setItem(KEY, value ? '1' : '0'); } catch (e) { /* ignore */ }
            update();
        }

        cards.forEach(function (card) {
            var video = card.querySelector('video');
            if (video) {
                if (hover) {
                    card.addEventListener('mouseenter', function () { play(video); });
                    card.addEventListener('mouseleave', function () { video.pause(); });
                }
                video.addEventListener('click', function () { if (video.paused) { play(video); } else { video.pause(); } });
            }
            card.querySelector('[data-part-close]').addEventListener('click', function () { shrink(true); });
        });
        chip.addEventListener('click', function () { shrink(false); });

        // Follow the panel's page switches (js/map-panel.js hides / shows the pages).
        if (window.MutationObserver) {
            var watch = new MutationObserver(update);
            pages.forEach(function (p) { watch.observe(p, {attributes: true, attributeFilter: ['hidden']}); });
        }
        update();
    });
}());
