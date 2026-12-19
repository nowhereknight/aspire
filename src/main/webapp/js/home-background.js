/*
 * Home page background pictures take turns (owner, 2026-12-10). Every SWITCH_MS the next picture
 * fades in (CSS opacity transition on .home-bg-pic.on). A picture still waiting (data-src) is
 * loaded first and shown once it has arrived, so a slow tablet never shows a blank. Nothing
 * moves for people who asked their device for less motion, nor while the browser tab is hidden.
 */
(function () {
    'use strict';
    var SWITCH_MS = 30000;
    var box = document.querySelector('[data-home-bg]');
    if (!box) { return; }
    var pics = box.querySelectorAll('.home-bg-pic');
    if (pics.length < 2) { return; }
    if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) { return; }
    var current = 0;

    function show(i) {
        pics[current].classList.remove('on');
        pics[i].classList.add('on');
        current = i;
    }

    function next() {
        if (document.hidden) { return; }
        var i = (current + 1) % pics.length;
        var img = pics[i];
        var src = img.getAttribute('data-src');
        if (src) {
            img.removeAttribute('data-src');
            img.addEventListener('load', function () { show(i); }, { once: true });
            img.src = src;
        } else {
            show(i);
        }
    }

    setInterval(next, SWITCH_MS);
})();
