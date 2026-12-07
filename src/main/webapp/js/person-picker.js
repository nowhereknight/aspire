/*
 * "Type ahead" for adding someone to a roster. As the TL types an employee ID or
 * part of a name, a short list of matching active employees appears under the box
 * and gets shorter with every character. Tap (or arrow keys + Enter) to pick one.
 *
 * A worker works one place at a time, so a person is never picked twice. They are
 * still LISTED, greyed out and not pickable, with where they are (owner, 2026-12-03):
 *  - people already on a roster for that date and shift (any line, any section):
 *    the list address includes the roster, and the server sends "busy" (the text
 *    "Already on the MVa DASH roster");
 *  - people picked in ANOTHER box on this page but not saved yet ("Picked in another
 *    box", text from the box's data-picked-text).
 *
 * How it works: the box has data-picker-url="/aspire/roster/people?roster=12" and
 * data-pick-field="<id of its hidden field>". After a short pause in typing it asks
 * that address for matches (same site, signed-in session; nothing is changed).
 * Picking a person fills the box with "1234 · Last, First" and puts their number in
 * the box's hidden field.
 *
 * Roster page (owner, 2026-11-30): all section boxes belong to ONE add form, so any
 * Add button adds everyone typed at once. If the form has data-keep-draft, what is
 * typed or picked in the boxes is also kept in this browser tab (sessionStorage)
 * while other buttons reload the page (attendance, lunch...), and put back after.
 * Pressing Add forgets it (the server fills in again any box it could not add).
 *
 * Without this script the boxes still work: the server accepts a typed employee ID,
 * or a name that matches exactly one active employee not on a roster yet.
 */
(function () {
    'use strict';

    var WAIT_MS = 200;

    // The hidden "picked" field of every box on the page.
    var pickFields = [];

    /** Employee numbers picked in the other boxes (not saved yet). */
    function pickedElsewhere(mine) {
        var out = {};
        pickFields.forEach(function (field) {
            if (field !== mine && field.value) {
                out[field.value] = true;
            }
        });
        return out;
    }

    document.querySelectorAll('input[data-picker-url]').forEach(function (input) {
        var url = input.getAttribute('data-picker-url');
        var pick = document.getElementById(input.getAttribute('data-pick-field'));
        if (!pick) {
            return;
        }
        // The browser may restore an old value on "back": start from what the server
        // says (a box shown again after a failed add keeps its picked person).
        pick.value = input.getAttribute('data-initial-pick') || '';
        // data-standalone (e.g. "Certify T/M" look-up): not one of the roster's add boxes.
        var standalone = input.hasAttribute('data-standalone');
        if (!standalone) {
            pickFields.push(pick);
        }

        // Box + list in one wrapper, so the list can sit right under the box.
        var wrapper = document.createElement('span');
        wrapper.className = 'picker';
        input.parentNode.insertBefore(wrapper, input);
        wrapper.appendChild(input);
        var list = document.createElement('ul');
        list.className = 'picker-list';
        list.id = input.id + '-list';
        list.setAttribute('role', 'listbox');
        list.hidden = true;
        wrapper.appendChild(list);

        input.setAttribute('role', 'combobox');
        input.setAttribute('aria-autocomplete', 'list');
        input.setAttribute('aria-controls', list.id);
        input.setAttribute('aria-expanded', 'false');

        var timer = null;
        var people = [];
        var active = -1;
        var asked = 0; // only the answer to the latest question is shown

        function close() {
            list.hidden = true;
            list.innerHTML = '';
            people = [];
            active = -1;
            input.setAttribute('aria-expanded', 'false');
            input.removeAttribute('aria-activedescendant');
        }

        function label(p) {
            return p.aid + ' · ' + p.name + (p.shift ? ' · ' + p.shift : '');
        }

        function choose(i) {
            var p = people[i];
            if (!p || p.busy || (!standalone && pickedElsewhere(pick)[String(p.id)])) {
                return;
            }
            input.value = p.aid + ' · ' + p.name;
            pick.value = String(p.id);
            close();
            saveDraft();
            showAddAll();
            // data-go-on-pick="/aspire/warnings/new?employee=" (owner, 2026-12-05): open that page
            // for the person picked (their history and next warning step show there).
            var go = input.getAttribute('data-go-on-pick');
            if (go) {
                window.location.href = go + encodeURIComponent(p.id);
            }
        }

        /** Moves the highlight by step (+1 / -1), skipping greyed-out people. */
        function highlight(step) {
            var items = list.querySelectorAll('li[role="option"]');
            var n = items.length;
            if (!n) {
                return;
            }
            var next = active;
            for (var tries = 0; tries < n; tries++) {
                next = ((next < 0 && step < 0 ? 0 : next) + step + n) % n;
                if (items[next].getAttribute('aria-disabled') !== 'true') {
                    break;
                }
            }
            if (items[next].getAttribute('aria-disabled') === 'true') {
                return; // everyone in the list is busy
            }
            active = next;
            items.forEach(function (li, k) {
                li.classList.toggle('active', k === active);
                li.setAttribute('aria-selected', k === active ? 'true' : 'false');
            });
            input.setAttribute('aria-activedescendant', items[active].id);
            items[active].scrollIntoView({ block: 'nearest' });
        }

        function show(all) {
            var elsewhere = standalone ? {} : pickedElsewhere(pick);
            var pickedText = input.getAttribute('data-picked-text') || '';
            // Picked in another box (not saved yet): greyed out like people on a roster.
            var found = all.map(function (p) {
                if (!p.busy && elsewhere[String(p.id)]) {
                    p.busy = pickedText;
                }
                return p;
            });
            // Free people first (the server already sends them first).
            found.sort(function (a, b) {
                return (a.busy ? 1 : 0) - (b.busy ? 1 : 0);
            });
            list.innerHTML = '';
            people = found;
            active = -1;
            if (!found.length) {
                var empty = document.createElement('li');
                empty.className = 'picker-empty';
                empty.textContent = input.getAttribute('data-empty-text') || '';
                list.appendChild(empty);
            }
            found.forEach(function (p, i) {
                var li = document.createElement('li');
                li.id = list.id + '-' + i;
                li.setAttribute('role', 'option');
                li.setAttribute('aria-selected', 'false');
                li.textContent = label(p);
                if (p.busy) {
                    // Greyed out, not pickable, saying where they are (owner, 2026-12-03).
                    li.className = 'busy';
                    li.setAttribute('aria-disabled', 'true');
                    var where = document.createElement('span');
                    where.className = 'picker-busy';
                    where.textContent = p.busy;
                    li.appendChild(where);
                } else if (p.also) {
                    // On another line's roster (owner, 2026-12-04): still pickable, a note only.
                    var also = document.createElement('span');
                    also.className = 'picker-also';
                    also.textContent = p.also;
                    li.appendChild(also);
                }
                // mousedown (not click) so the box does not lose focus first.
                li.addEventListener('mousedown', function (e) {
                    e.preventDefault();
                    choose(i);
                });
                list.appendChild(li);
            });
            list.hidden = false;
            input.setAttribute('aria-expanded', 'true');
        }

        function search(text) {
            var mine = ++asked;
            fetch(url + (url.indexOf('?') < 0 ? '?' : '&') + 'q=' + encodeURIComponent(text), {
                credentials: 'same-origin',
                headers: { 'Accept': 'application/json' }
            }).then(function (r) {
                return r.ok ? r.json() : [];
            }).then(function (found) {
                if (mine === asked && input.value.trim() === text) {
                    show(found);
                }
            }).catch(close);
        }

        input.addEventListener('input', function () {
            pick.value = ''; // typing again forgets an earlier pick
            input.classList.remove('retry');
            saveDraft();
            showAddAll();
            clearTimeout(timer);
            var text = input.value.trim();
            if (!text) {
                close();
                return;
            }
            timer = setTimeout(function () {
                search(text);
            }, WAIT_MS);
        });

        input.addEventListener('keydown', function (e) {
            if (list.hidden) {
                return;
            }
            if (e.key === 'ArrowDown') {
                e.preventDefault();
                highlight(1);
            } else if (e.key === 'ArrowUp') {
                e.preventDefault();
                highlight(-1);
            } else if (e.key === 'Enter' && active >= 0) {
                e.preventDefault(); // pick, do not send the form yet
                choose(active);
            } else if (e.key === 'Escape') {
                close();
            }
        });

        // Critical sections (owner, 2026-12-03): the box lists the certified people as soon
        // as it is tapped, before anything is typed (data-show-pool).
        if (input.hasAttribute('data-show-pool')) {
            input.addEventListener('focus', function () {
                if (!input.value.trim()) {
                    search('');
                }
            });
        }

        input.addEventListener('blur', function () {
            setTimeout(close, 150);
        });
    });

    // ---- the roster's one "Add all" button: only while there is someone to add ----

    /**
     * Shows the "Add all" bar only when at least one add box has something typed or
     * picked (owner, 2026-12-01). The page shows it by default, so without this script
     * it is always there.
     */
    function showAddAll() {
        var bar = document.querySelector('.add-all-bar');
        if (!bar) {
            return;
        }
        var any = false;
        document.querySelectorAll('input[data-picker-url]:not([data-standalone])').forEach(function (input) {
            any = any || input.value.trim() !== '';
        });
        // Since 2026-12-03 (owner's design) the bar stays (it also holds "Confirm roster"):
        // "Add all" is greyed out with a hint until a name is entered.
        var addButtons = bar.querySelectorAll('[data-add-all]');
        if (addButtons.length) {
            addButtons.forEach(function (b) { b.disabled = !any; });
            bar.querySelectorAll('[data-add-all-hint]').forEach(function (h) { h.hidden = any; });
            return;
        }
        bar.hidden = !any;
    }

    // ---- keeping what is typed while other buttons reload the page (roster page) ----

    var draftForm = document.querySelector('form[data-keep-draft]');
    var draftKey = draftForm ? 'aspire-draft-' + draftForm.getAttribute('data-keep-draft') : null;

    /** The boxes of the add form: box -> its hidden "picked" field. */
    function draftBoxes() {
        var out = [];
        if (!draftForm) {
            return out;
        }
        document.querySelectorAll('input[data-picker-url][form="' + draftForm.id + '"]').forEach(function (input) {
            var pick = document.getElementById(input.getAttribute('data-pick-field'));
            if (pick) {
                out.push({ input: input, pick: pick });
            }
        });
        return out;
    }

    function saveDraft() {
        if (!draftKey) {
            return;
        }
        var draft = {};
        draftBoxes().forEach(function (b) {
            if (b.input.value.trim()) {
                draft[b.input.id] = { text: b.input.value, pick: b.pick.value };
            }
        });
        try {
            sessionStorage.setItem(draftKey, JSON.stringify(draft));
        } catch (e) {
            // storage blocked (private window...): the boxes still work, just not kept
        }
    }

    // At start (boxes may come back filled in): show or hide "Add all". Done again
    // below once a kept draft has been put back.
    showAddAll();

    if (draftKey) {
        // Put back what was typed before the page reloaded; a box the server filled
        // in again (failed add) keeps the server's value.
        var draft = {};
        try {
            draft = JSON.parse(sessionStorage.getItem(draftKey) || '{}') || {};
        } catch (e) {
            draft = {};
        }
        draftBoxes().forEach(function (b) {
            var d = draft[b.input.id];
            if (d && !b.input.value) {
                b.input.value = d.text || '';
                b.pick.value = d.pick || '';
            }
        });
        saveDraft();
        showAddAll();
        // Pressing Add sends every box: forget the draft (failed boxes come back from the server).
        draftForm.addEventListener('submit', function () {
            try {
                sessionStorage.removeItem(draftKey);
            } catch (e) {
                // nothing to forget
            }
        });
    }
})();
