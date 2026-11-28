/* warMod (heredado de Skipnight): widget de estación, fecha y hora, replacing Dynmap's clock ("largeclock").
 *
 * Three separate boxes in a row - season (icon+name) / date / time - all built and
 * laid out by this script in one go (no waiting on Dynmap's own clock component, no
 * cross-element measuring), so there's no race that could leave anything stuck in
 * the wrong spot. Dynmap's native clock (and its sun/moon) is hidden outright.
 *
 * The sun and moon are two separate icons that both travel across all three boxes:
 * rise (t=0) is centered exactly on the season box's OUTER left edge - so only its
 * inner half ever renders, the rest clipped away - through the date box's center at
 * midnight/noon, out to set (t=1) centered on the time box's outer right edge (same
 * half-clipped look going out). Each exists only inside the three boxes: every box
 * has its own clone of each icon, clipped by that box's own overflow:hidden, so the
 * icon is cut off cleanly at whichever box edge it's currently crossing (only the
 * sliver still inside a box ever renders) instead of the whole icon blinking on/off.
 * Both pass BEHIND their boxes' text (z-index between the box's own background and
 * its text).
 *
 * Near each rise/set boundary the two icons' active windows deliberately overlap by
 * a short RAMP: the setting one keeps sliding down towards its exit corner while the
 * rising one is already emerging from the opposite bottom corner, instead of one
 * instantly swapping for the other. Anchoring rise/set to the group's outer edges
 * (rather than well inside the boxes) means that overlap naturally keeps the two
 * icons apart, near opposite ends, instead of bunching them together mid-box.
 *
 * Time comes from the same 'worldupdated' event Dynmap's own clock components
 * listen to, and getMinecraftTime() (js/minecraft.js) is Dynmap's own helper for
 * the HH:MM digits. The text's day/night color and the sun/moon rise/set window
 * both use the SAME isDaySky test (servertime>23100||<12900, matching
 * timeofdayclock.js), not getMinecraftTime's own [0,13700)=day split - those two
 * don't line up, and using the mismatched one for color left a stretch where the
 * sun was already up but the text still showed night's colour. The moon icon is
 * cropped from Dynmap's own images/moon.png. The sun icon is the real vanilla
 * Minecraft sun.png (environment/sun.png), cropped tight around its small bright
 * square - that file has no alpha channel at all (it's meant for additive
 * blending in-game), so everywhere outside the sun rendered as an opaque black
 * frame here; its "brightness becomes opacity" instead, so the black background
 * turns properly transparent and only the sun square itself shows.
 *
 * The very first time day/night is known (right after the widget is created) is
 * applied instantly, bypassing the 8s-delay/8s-fade transition below - that fade is
 * only meant for the twice-a-day day<->night switch, not for the page's initial
 * load, otherwise the text would sit white for up to 16 seconds after opening the
 * map.
 *
 * Every image this script references is suffixed with ?v=WARMOD_ASSET_VERSION
 * (substituted by the mod when it installs this file) - none of them are otherwise
 * versioned, so without this a browser that already cached e.g. arc_sun.png from a
 * previous install would keep serving that old file forever, no matter how many
 * times the source image changes on the server.
 *
 * Note for warmod: its war.js reads .largeclock's bounding rect to position the war
 * banner below it, but already guards for rect.height === 0 (falls back to a fixed
 * top:10px) - which is exactly what a hidden, display:none .largeclock produces, so
 * hiding it here doesn't break that banner, it just uses that built-in fallback.
 *
 * The CSS is injected here as a <style> tag (instead of living in css/override.css)
 * so it can never end up stuck behind a stale browser cache - that file is linked
 * without a cache-busting query string. Installed and kept up to date by
 * Skipnight — do not edit. */
(function () {
    'use strict';

    var ASSET_VERSION = 'WARMOD_ASSET_VERSION';
    var BOX_HEIGHT = 84;
    var ARC_ICON_SIZE = 44;
    var ARC_MARGIN = 4;
    var ARC_TOP_MIN = ARC_MARGIN;
    var ARC_TOP_MAX = BOX_HEIGHT - ARC_ICON_SIZE - ARC_MARGIN;
    var GAP = 8;

    // Same day/night boundaries as Dynmap's own timeofdayclock.js.
    var CYCLE = 24000;
    var DAY_START = 23100;
    var DAY_DURATION = 13800;
    var NIGHT_START = 12900;
    var NIGHT_DURATION = 10200;
    var RAMP = 400; // ticks of overlap at each rise/set boundary

    var STYLE = '#warmod-widget{position:absolute;top:0;left:50%;transform:translateX(-50%);' +
        'display:flex;gap:' + GAP + 'px;z-index:50;pointer-events:none}' +
        '#warmod-season,#warmod-date,#warmod-time{position:relative;overflow:hidden;' +
        'background:rgba(0,0,0,.6);border-style:solid;border-width:0 1px 1px 1px;' +
        'border-color:rgba(0,0,0,.5);box-shadow:0px 2px 4px rgba(0,0,0,.4);' +
        'border-radius:0 0 3px 3px;box-sizing:border-box;height:' + BOX_HEIGHT + 'px;' +
        'display:flex;align-items:flex-end;justify-content:center;padding:0 14px 16px}' +
        '#warmod-time{min-width:140px}' +
        '#warmod-season .warmod-textrow,#warmod-time .warmod-textrow,#warmod-date-row{' +
        'position:relative;z-index:2;display:flex;align-items:center;justify-content:center;' +
        'color:#fff;font-size:20px;font-weight:bold;white-space:nowrap;transition:color 8s 8s linear}' +
        '#warmod-widget.no-transition .warmod-textrow,#warmod-widget.no-transition #warmod-date-row{' +
        'transition:none!important}' +
        '#warmod-widget.day .warmod-textrow,#warmod-widget.day #warmod-date-row{color:#fd3}' +
        '#warmod-widget.night .warmod-textrow,#warmod-widget.night #warmod-date-row{color:#dff}' +
        '.warmod-season-icon{height:32px;width:32px;margin-right:8px;image-rendering:pixelated}' +
        '.warmod-arc-icon{position:absolute;top:0;width:' + ARC_ICON_SIZE + 'px;height:' + ARC_ICON_SIZE + 'px;' +
        'z-index:1;display:none;image-rendering:pixelated}' +
        '#warmod-date{min-width:220px}' +
        '.largeclock{display:none!important}';

    var ICONS = {
        spring: 'warmod/flower.png',
        summer: 'warmod/sun.png',
        autumn: 'warmod/leaf.png',
        winter: 'warmod/snowflake.png'
    };

    var widget = null;
    var seasonBox = null;
    var dateBox = null;
    var timeBox = null;
    var boxes = null;
    var sunClones = null;
    var moonClones = null;
    var seasonIcon = null;
    var seasonLabel = null;
    var dateLabel = null;
    var timeLabel = null;
    var dayNightKnown = false;

    function withVersion(url) {
        return url + '?v=' + ASSET_VERSION;
    }

    function ensureStyle() {
        if (document.getElementById('warmod-style')) {
            return;
        }
        var style = document.createElement('style');
        style.id = 'warmod-style';
        style.textContent = STYLE;
        document.head.appendChild(style);
    }

    function textRow() {
        var row = document.createElement('div');
        row.className = 'warmod-textrow';
        return row;
    }

    function arcIconEl() {
        var img = document.createElement('img');
        img.className = 'warmod-arc-icon';
        return img;
    }

    function ensureWidget() {
        if (widget && document.body.contains(widget)) {
            return true;
        }

        var mapDiv = document.getElementById('mcmap');
        if (!mapDiv) {
            return false;
        }

        ensureStyle();

        widget = document.createElement('div');
        widget.id = 'warmod-widget';

        seasonBox = document.createElement('div');
        seasonBox.id = 'warmod-season';
        var seasonRow = textRow();
        seasonIcon = document.createElement('img');
        seasonIcon.className = 'warmod-season-icon';
        seasonLabel = document.createElement('span');
        seasonRow.appendChild(seasonIcon);
        seasonRow.appendChild(seasonLabel);
        seasonBox.appendChild(seasonRow);

        dateBox = document.createElement('div');
        dateBox.id = 'warmod-date';
        var dateRow = document.createElement('div');
        dateRow.id = 'warmod-date-row';
        dateLabel = document.createElement('span');
        dateRow.appendChild(dateLabel);
        dateBox.appendChild(dateRow);

        timeBox = document.createElement('div');
        timeBox.id = 'warmod-time';
        var timeRow = textRow();
        timeLabel = document.createElement('span');
        timeRow.appendChild(timeLabel);
        timeBox.appendChild(timeRow);

        boxes = [seasonBox, dateBox, timeBox];
        sunClones = boxes.map(arcIconEl);
        moonClones = boxes.map(arcIconEl);
        boxes.forEach(function (box, i) {
            box.appendChild(sunClones[i]);
            box.appendChild(moonClones[i]);
        });

        widget.appendChild(seasonBox);
        widget.appendChild(dateBox);
        widget.appendChild(timeBox);
        mapDiv.appendChild(widget);
        return true;
    }

    function apply(data) {
        if (!ensureWidget()) {
            return;
        }

        var icon = withVersion(ICONS[data.season] || 'markers/default.png');
        if (seasonIcon.getAttribute('src') !== icon) {
            seasonIcon.setAttribute('src', icon);
        }

        seasonLabel.textContent = data.label || '';
        dateLabel.textContent = data.date || '';
    }

    function poll() {
        var req = new XMLHttpRequest();
        req.open('GET', 'warmod/season.json?ts=' + Date.now(), true);
        req.onload = function () {
            if (req.status !== 200) {
                return;
            }
            var data;
            try {
                data = JSON.parse(req.responseText);
            } catch (e) {
                return;
            }
            apply(data);
        };
        req.onerror = function () {};
        req.send();
    }

    function formatDigits(n, digits) {
        var s = String(n);
        while (s.length < digits) {
            s = '0' + s;
        }
        return s;
    }

    // Progress (0..1) of `servertime` within [windowStart, windowStart+windowDuration]
    // (mod CYCLE), or null if servertime falls outside that window entirely.
    function windowProgress(servertime, windowStart, windowDuration) {
        var rel = servertime - windowStart;
        rel = ((rel % CYCLE) + CYCLE) % CYCLE;
        if (rel <= windowDuration) {
            return rel / windowDuration;
        }
        return null;
    }

    /* Moves one icon's three per-box clones to progress t (0 = rise, 0.5 = zenith/
     * midnight, 1 = set), bobbing from the bottom of the boxes up to the top like a
     * rainbow. The horizontal path is two straight segments rather than one: rise
     * (t=0) sits with its CENTER exactly on the season box's left edge - so only
     * its inner half ever renders, the rest clipped away by that box's own
     * overflow:hidden, looking like it's still half-emerging - through the date
     * box's center at t=0.5, out to set (t=1) with its center on the time box's
     * right edge (same half-clipped look on the way out). Each clone is positioned
     * in ITS OWN box's local coordinates; whichever clone(s) currently fall outside
     * their box just don't render, so the icon looks like it exists only inside
     * the boxes. */
    function positionClones(clones, t) {
        var dateCenterX = dateBox.offsetLeft + dateBox.offsetWidth / 2;
        var riseX = seasonBox.offsetLeft;
        var setX = timeBox.offsetLeft + timeBox.offsetWidth;
        var centerX = t <= 0.5
            ? riseX + (dateCenterX - riseX) * (t / 0.5)
            : dateCenterX + (setX - dateCenterX) * ((t - 0.5) / 0.5);
        var globalLeft = centerX - ARC_ICON_SIZE / 2;
        var y = ARC_TOP_MAX - (ARC_TOP_MAX - ARC_TOP_MIN) * Math.sin(Math.max(0, Math.min(1, t)) * Math.PI);

        boxes.forEach(function (box, i) {
            clones[i].style.left = (globalLeft - box.offsetLeft) + 'px';
            clones[i].style.top = y + 'px';
        });
    }

    /* Mirrors Dynmap's own timeofdayclock.js rise/set window, extended by RAMP
     * ticks on each side so the outgoing and incoming icons overlap briefly at
     * every boundary instead of one instantly replacing the other. */
    function updateSky(servertime) {
        var sunT = windowProgress(servertime, DAY_START - RAMP, DAY_DURATION + 2 * RAMP);
        var moonT = windowProgress(servertime, NIGHT_START - RAMP, NIGHT_DURATION + 2 * RAMP);

        if (sunT === null) {
            sunClones.forEach(function (c) {
                c.style.display = 'none';
            });
        } else {
            sunClones.forEach(function (c) {
                if (!c.getAttribute('src')) {
                    c.src = withVersion('warmod/arc_sun.png');
                }
                c.style.display = 'block';
            });
            positionClones(sunClones, sunT);
        }

        if (moonT === null) {
            moonClones.forEach(function (c) {
                c.style.display = 'none';
            });
        } else {
            moonClones.forEach(function (c) {
                if (!c.getAttribute('src')) {
                    c.src = withVersion('warmod/arc_moon.png');
                }
                c.style.display = 'block';
            });
            positionClones(moonClones, moonT);
        }
    }

    /* getMinecraftTime() is Dynmap's own helper (js/minecraft.js, loaded before
     * this script) - reused as-is for the HH:MM digits. Its own day/night split
     * ([0,13700) = day) is NOT used for the text color though: it doesn't line up
     * with the sun/moon rise/set window above ([23100,24000)+[0,12900) = day), so
     * using it here left a ~900-tick stretch where the sun was already up but the
     * text still showed the night colour. Using the same isDaySky test as
     * updateSky for the color keeps the two perfectly in sync. */
    function updateClock(servertime) {
        if (!ensureWidget()) {
            return;
        }

        if (servertime < 0) {
            timeLabel.textContent = '';
            return;
        }

        var time = window.getMinecraftTime(servertime);
        timeLabel.textContent = formatDigits(time.hours, 2) + ':' + formatDigits(time.minutes, 2);

        var isDay = servertime > 23100 || servertime < 12900;

        if (!dayNightKnown) {
            // First-ever assignment: apply the color instantly, skipping the
            // 8s-delay/8s-fade transition meant for later day<->night switches.
            dayNightKnown = true;
            widget.classList.add('no-transition');
            widget.classList.toggle('day', isDay);
            widget.classList.toggle('night', !isDay);
            void widget.offsetWidth; // force layout so the class above is definitely in effect
            widget.classList.remove('no-transition');
        } else {
            widget.classList.toggle('day', isDay);
            widget.classList.toggle('night', !isDay);
        }
    }

    function waitForDynmap(callback) {
        if (window.jQuery && window.dynmap) {
            callback();
        } else {
            setTimeout(function () {
                waitForDynmap(callback);
            }, 200);
        }
    }

    function hookWorldUpdated() {
        window.jQuery(window.dynmap).bind('worldupdated', function (event, update) {
            if (!ensureWidget()) {
                return;
            }
            updateClock(update.servertime);
            updateSky(update.servertime);
        });
    }

    function start() {
        poll();
        setInterval(poll, 15000);
        waitForDynmap(hookWorldUpdated);
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', start);
    } else {
        start();
    }
})();
