/* warMod: map view switcher (Normal / Regions / Factions).
 *
 * Reads warmod/views.json (written by the mod): the marker sets holding the
 * normal zone markers, plus one label per faction and world. "Regions" swaps
 * the zones for the warmod_regions layer (each region in its zone's colors);
 * "Factions" swaps them for warmod_factions (one color per faction) and
 * paints HOI4-style faction names stretched across their territory.
 * Installed and kept up to date by warMod — do not edit. */
(function () {
    'use strict';

    var current = 'normal';
    var data = { zoneSets: [], factionLabels: [] };
    var labelMarkers = [];
    var appliedWorld = null;
    var buttons = {};

    function dynmapReady() {
        return window.dynmap && window.dynmap.map && window.dynmapmarkersets;
    }

    function ensureControl() {
        if (document.getElementById('warmod-views')) return;
        var box = document.createElement('div');
        box.id = 'warmod-views';
        box.style.cssText =
            'position:fixed;bottom:12px;left:50%;transform:translateX(-50%);z-index:1200;' +
            'display:flex;gap:4px;padding:4px;border-radius:4px;background:rgba(0,0,0,0.6);' +
            'font-family:monocraft,monospace;font-size:13px;user-select:none;';
        [['normal', 'Normal'], ['regions', 'Regiones'], ['factions', 'Facciones']]
            .forEach(function (pair) {
                var btn = document.createElement('div');
                btn.textContent = pair[1];
                btn.style.cssText = 'padding:4px 10px;border-radius:3px;cursor:pointer;color:#ddd;';
                btn.onclick = function () { switchView(pair[0]); };
                buttons[pair[0]] = btn;
                box.appendChild(btn);
            });
        document.body.appendChild(box);
        highlight();
    }

    function highlight() {
        for (var key in buttons) {
            buttons[key].style.background = key === current ? '#2a6db5' : 'transparent';
            buttons[key].style.color = key === current ? '#fff' : '#ddd';
        }
    }

    function switchView(view) {
        current = view;
        highlight();
        apply();
    }

    function setVisible(setId, visible) {
        var set = window.dynmapmarkersets && window.dynmapmarkersets[setId];
        if (!set || !set.layergroup) return;
        try {
            if (visible) window.dynmap.map.addLayer(set.layergroup);
            else window.dynmap.map.removeLayer(set.layergroup);
        } catch (e) { }
    }

    function clearLabels() {
        labelMarkers.forEach(function (marker) {
            try { window.dynmap.map.removeLayer(marker); } catch (e) { }
        });
        labelMarkers = [];
    }

    function apply() {
        if (!dynmapReady()) return;
        var zonesVisible = current === 'normal';
        data.zoneSets.forEach(function (id) { setVisible(id, zonesVisible); });
        setVisible('warmod_regions', current === 'regions');
        setVisible('warmod_factions', current === 'factions');
        clearLabels();
        appliedWorld = window.dynmap.world && window.dynmap.world.name;
        if (current === 'factions') addLabels();
    }

    function escapeHtml(text) {
        return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    }

    function addLabels() {
        var world = window.dynmap.world && window.dynmap.world.name;
        data.factionLabels.forEach(function (label) {
            if (label.world !== world) return;
            try {
                var latlng = window.dynmap.getProjection()
                    .fromLocationToLatLng({ x: label.x, y: 64, z: label.z });
                var marker = L.marker(latlng, {
                    interactive: false,
                    icon: L.divIcon({
                        className: 'warmod-fname-icon',
                        iconSize: null,
                        html: '<div class="warmod-fname" data-width="' + label.width + '" ' +
                            'style="transform:translate(-50%,-50%);white-space:nowrap;' +
                            'font-family:monocraft,monospace;font-weight:bold;text-align:center;' +
                            'color:' + label.color + ';opacity:0.9;pointer-events:none;' +
                            'text-shadow:0 0 3px #000,0 0 6px #000,0 0 10px #000">' +
                            escapeHtml(label.name.toUpperCase()) + '</div>'
                    })
                });
                window.dynmap.map.addLayer(marker);
                labelMarkers.push(marker);
            } catch (e) { }
        });
        scaleLabels();
    }

    /* HOI4 feel: the name spans ~70% of the faction's territory width at the
     * current zoom, clamped to stay legible. Re-run on every zoom. */
    function scaleLabels() {
        if (!dynmapReady()) return;
        var pxPerBlock;
        try {
            var projection = window.dynmap.getProjection();
            var a = window.dynmap.map.latLngToLayerPoint(
                projection.fromLocationToLatLng({ x: 0, y: 64, z: 0 }));
            var b = window.dynmap.map.latLngToLayerPoint(
                projection.fromLocationToLatLng({ x: 100, y: 64, z: 0 }));
            pxPerBlock = Math.abs(b.x - a.x) / 100;
        } catch (e) { return; }
        var els = document.getElementsByClassName('warmod-fname');
        for (var i = 0; i < els.length; i++) {
            var el = els[i];
            var widthBlocks = parseFloat(el.getAttribute('data-width')) || 128;
            var chars = Math.max(1, (el.textContent || '').length);
            var target = widthBlocks * pxPerBlock * 0.7;
            var font = Math.max(12, Math.min(90, target / (chars * 0.75)));
            el.style.fontSize = font + 'px';
            el.style.letterSpacing = (font * 0.3) + 'px';
        }
    }

    function poll() {
        var req = new XMLHttpRequest();
        req.open('GET', 'warmod/views.json?ts=' + Date.now(), true);
        req.onload = function () {
            if (req.status !== 200) return;
            try { data = JSON.parse(req.responseText); } catch (e) { return; }
            if (current !== 'normal') apply(); // refresh labels/sets with new data
        };
        req.onerror = function () { };
        req.send();
    }

    function tick() {
        if (!dynmapReady()) return;
        ensureControl();
        // Follow world/map switches while in a non-default view.
        var world = window.dynmap.world && window.dynmap.world.name;
        if (current !== 'normal' && world !== appliedWorld) apply();
        if (!tick.zoomHooked && window.dynmap.map) {
            tick.zoomHooked = true;
            window.dynmap.map.on('zoomend', scaleLabels);
        }
    }

    function start() {
        poll();
        setInterval(poll, 30000);
        setInterval(tick, 1000);
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', start);
    } else {
        start();
    }
})();
