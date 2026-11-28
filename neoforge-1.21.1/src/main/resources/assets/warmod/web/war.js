/* warMod: "WE'RE AT WAR" notice on the Dynmap web page.
 *
 * Polls warmod/battles.json (written by the mod while battles run). When a
 * battle is active a red banner shows at the top of the map; clicking it (or
 * loading the page mid-battle) pans the map to a contested zone and opens its
 * battle popup. Installed and kept up to date by warMod — do not edit. */
(function () {
    'use strict';

    var battles = [];
    var autoNavigated = false;
    var retryPending = false;
    var banner = null;

    function ensureBanner() {
        if (banner) return banner;
        banner = document.createElement('div');
        banner.id = 'warmod-war-banner';
        banner.textContent = "WE'RE AT WAR";
        banner.title = 'Click to view the battle';
        banner.style.cssText =
            'position:fixed;top:10px;left:50%;transform:translateX(-50%);z-index:1200;' +
            'display:none;cursor:pointer;padding:6px 20px;border:2px solid #ff2a2a;' +
            'border-radius:4px;background:rgba(90,0,0,0.85);color:#ff2a2a;' +
            'font-size:22px;font-weight:bold;letter-spacing:3px;' +
            'text-shadow:0 0 8px #ff0000;user-select:none;';
        banner.onclick = function () { navigateToBattle(); };
        document.body.appendChild(banner);
        return banner;
    }

    /* Sits right below Dynmap's top-center clock when one is shown. */
    function positionBanner(el) {
        var top = 10;
        var clock = document.querySelector('.largeclock');
        if (clock) {
            var rect = clock.getBoundingClientRect();
            if (rect.height > 0) top = Math.round(rect.bottom) + 8;
        }
        el.style.top = top + 'px';
    }

    function dynmapReady() {
        return window.dynmap && window.dynmap.maptype && window.dynmap.map;
    }

    function navigateToBattle() {
        if (!dynmapReady() || !battles.length) return;
        var battle = battles[Math.floor(Math.random() * battles.length)];
        try {
            window.dynmap.panToLocation({ world: battle.world, x: battle.x, y: 64, z: battle.z }, function () {
                setTimeout(function () { openBattlePopup(battle); }, 700);
            });
        } catch (e) { /* older/newer dynmap internals; the notice still shows */ }
    }

    function openBattlePopup(battle) {
        try {
            var sets = window.dynmapmarkersets;
            var set = sets && sets['warmod_battles'];
            var area = set && set.areas && set.areas[battle.markerId];
            if (area && area.our_layer) area.our_layer.openPopup();
        } catch (e) { /* popup is best-effort */ }
    }

    /* Leaflet draws vectors in add order, and zone-marker updates keep
     * re-adding zones on top: force the battle polygons back to the front. */
    function bringBattlesToFront() {
        if (!battles.length) return;
        try {
            var set = window.dynmapmarkersets && window.dynmapmarkersets['warmod_battles'];
            if (!set || !set.areas) return;
            for (var id in set.areas) {
                var area = set.areas[id];
                if (area && area.our_layer && area.our_layer.bringToFront) {
                    area.our_layer.bringToFront();
                }
            }
        } catch (e) { }
    }

    function tryAutoNavigate() {
        if (autoNavigated || !battles.length) { retryPending = false; return; }
        if (dynmapReady() && window.dynmapmarkersets && window.dynmapmarkersets['warmod_battles']) {
            autoNavigated = true;
            retryPending = false;
            navigateToBattle();
        } else {
            setTimeout(tryAutoNavigate, 1000);
        }
    }

    function poll() {
        var req = new XMLHttpRequest();
        req.open('GET', 'warmod/battles.json?ts=' + Date.now(), true);
        req.onload = function () {
            var list = [];
            if (req.status === 200) {
                try { list = JSON.parse(req.responseText).battles || []; } catch (e) { }
            }
            battles = list;
            var el = ensureBanner();
            el.style.display = list.length ? 'block' : 'none';
            if (list.length) positionBanner(el);
            if (!list.length) {
                autoNavigated = false;
            } else if (!autoNavigated && !retryPending) {
                retryPending = true;
                tryAutoNavigate();
            }
        };
        req.onerror = function () { };
        req.send();
    }

    /* Battle popups embed the battle-end timestamp in an invisible marker
     * span ("[wmclock:<millis>]") — tick every visible clock in real time. */
    function tickClocks() {
        if (!battles.length) return;
        var spans = document.getElementsByTagName('span');
        for (var i = 0; i < spans.length; i++) {
            var match = /^\[wmclock:(\d+)\]$/.exec(spans[i].textContent);
            if (!match) continue;
            // The sanitizer unwraps the attribute-less display span, leaving
            // a bare text node after the marker: handle both shapes.
            var display = spans[i].nextSibling;
            if (!display) continue;
            var remaining = Math.max(0, parseInt(match[1], 10) - Date.now());
            var mm = Math.floor(remaining / 60000);
            var ss = Math.floor(remaining / 1000) % 60;
            display.textContent = mm + ':' + (ss < 10 ? '0' : '') + ss;
        }
    }

    function start() {
        poll();
        setInterval(poll, 10000);
        setInterval(bringBattlesToFront, 2000);
        setInterval(tickClocks, 1000);
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', start);
    } else {
        start();
    }
})();
