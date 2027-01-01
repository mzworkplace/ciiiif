(function () {
  'use strict';

  var map = L.map('map', { zoomControl: false }).setView([35.6892, 51.389], 12);
  L.control.zoom({ position: 'bottomright' }).addTo(map);

  var defaultTile = 'https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}{r}.png';
  var tiles = null;
  function setTiles(url) {
    if (tiles) map.removeLayer(tiles);
    var sub = url.indexOf('{s}') >= 0 ? 'abcd' : 'abc';
    tiles = L.tileLayer(url, {
      subdomains: sub,
      maxZoom: 20,
      attribution: '&copy; OpenStreetMap contributors'
    }).addTo(map);
  }

  var me = null, dest = null, meMarker = null, destMarker = null, routeLine = null, watchId = null;
  var info = document.getElementById('info');
  var steps = document.getElementById('steps');
  var q = document.getElementById('q');
  var suggest = document.getElementById('suggest');
  var btnGo = document.getElementById('btnGo');
  var btnVpn = document.getElementById('btnVpn');
  var vpnDot = document.getElementById('vpnDot');
  var vpnText = document.getElementById('vpnText');
  var engineText = document.getElementById('engineText');

  function icon(color) {
    return L.divIcon({
      className: 'azad-pin',
      html: '<div style="width:18px;height:18px;border-radius:50%;background:' + color +
            ';border:3px solid #fff;box-shadow:0 2px 8px rgba(0,0,0,.4)"></div>',
      iconSize: [18, 18], iconAnchor: [9, 9]
    });
  }

  function setMe(lat, lon, follow) {
    me = [lat, lon];
    if (!meMarker) meMarker = L.marker(me, { icon: icon('#2563eb') }).addTo(map);
    else meMarker.setLatLng(me);
    if (follow) map.setView(me, Math.max(map.getZoom(), 15));
    if (dest) drawRoute(false);
  }

  function startLocation() {
    if (!navigator.geolocation) { info.textContent = 'دستگاه از GPS پشتیبانی نمی‌کند.'; return; }
    if (watchId !== null) return;
    watchId = navigator.geolocation.watchPosition(
      function (p) { setMe(p.coords.latitude, p.coords.longitude, me === null); },
      function (e) { info.textContent = 'دسترسی به موقعیت ممکن نشد: ' + e.message; },
      { enableHighAccuracy: true, maximumAge: 3000, timeout: 15000 }
    );
  }
  startLocation();

  document.getElementById('btnLoc').onclick = function () {
    if (me) map.setView(me, 16);
    else startLocation();
  };

  document.getElementById('btnCfg').onclick = function () {
    if (window.AzadBridge) AzadBridge.openConfig();
  };

  function refreshVpnUi() {
    var on = window.AzadBridge && AzadBridge.getVpnState() === 'on';
    vpnDot.className = on ? 'on' : '';
    vpnText.textContent = on ? 'VPN متصل' : 'VPN خاموش';
    btnVpn.textContent = on ? 'خاموش کردن VPN' : 'روشن کردن VPN';
    btnVpn.style.background = on ? '#dc2626' : '#2563eb';
    engineText.textContent = (window.AzadBridge && AzadBridge.getEngineName()) || 'بدون کانفیگ';
    return on;
  }
  window.refreshVpnUi = refreshVpnUi;

  btnVpn.onclick = function () {
    if (window.AzadBridge) AzadBridge.toggleVpn();
    setTimeout(refreshVpnUi, 800);
  };

  var searchTimer = null;
  q.addEventListener('input', function () {
    clearTimeout(searchTimer);
    var term = q.value.trim();
    if (term.length < 2) { suggest.style.display = 'none'; return; }
    searchTimer = setTimeout(function () {
      fetch('https://nominatim.openstreetmap.org/search?format=json&limit=5&accept-language=fa&q=' +
            encodeURIComponent(term))
        .then(function (r) { return r.json(); })
        .then(function (arr) {
          suggest.innerHTML = '';
          if (!arr || !arr.length) { suggest.style.display = 'none'; return; }
          arr.forEach(function (item) {
            var d = document.createElement('div');
            d.textContent = item.display_name;
            d.onclick = function () {
              selectDest(parseFloat(item.lat), parseFloat(item.lon), item.display_name);
              suggest.style.display = 'none';
              q.value = item.display_name.split(',').slice(0, 2).join(',');
            };
            suggest.appendChild(d);
          });
          suggest.style.display = 'block';
        })
        .catch(function () { suggest.style.display = 'none'; });
    }, 350);
  });

  function selectDest(lat, lon, name) {
    dest = [lat, lon];
    if (!destMarker) destMarker = L.marker(dest, { icon: icon('#ef4444') }).addTo(map);
    else destMarker.setLatLng(dest);
    map.setView(dest, 14);
    info.textContent = 'مقصد: ' + (name || lat.toFixed(4) + ',' + lon.toFixed(4));
    drawRoute(true);
  }

  function drawRoute(announce) {
    if (routeLine) { map.removeLayer(routeLine); routeLine = null; }
    if (!me || !dest) return;
    var url = 'https://router.project-osrm.org/route/v1/driving/' +
      me[1] + ',' + me[0] + ';' + dest[1] + ',' + dest[0] +
      '?overview=full&geometries=geojson&steps=true&language=fa';
    fetch(url).then(function (r) { return r.json(); }).then(function (data) {
      if (!data.routes || !data.routes.length) throw new Error('no route');
      var rt = data.routes[0];
      var latlngs = rt.geometry.coordinates.map(function (c) { return [c[1], c[0]]; });
      routeLine = L.polyline(latlngs, { color: '#2563eb', weight: 5, opacity: 0.85 }).addTo(map);
      if (announce) map.fitBounds(routeLine.getBounds(), { padding: [40, 40] });
      var km = (rt.distance / 1000).toFixed(1);
      var min = Math.round(rt.duration / 60);
      info.textContent = 'مسافت ' + km + ' کیلومتر · حدود ' + min + ' دقیقه';
      steps.innerHTML = '';
      (rt.legs[0].steps || []).forEach(function (s) {
        var div = document.createElement('div');
        var dist = s.distance >= 1000 ? (s.distance / 1000).toFixed(1) + ' کیلومتر' : Math.round(s.distance) + ' متر';
        div.textContent = (s.maneuver && s.maneuver.instruction ? s.maneuver.instruction : 'ادامه مسیر') + ' — ' + dist;
        steps.appendChild(div);
      });
    }).catch(function () {
      routeLine = L.polyline([me, dest], { color: '#2563eb', weight: 4, dashArray: '6,8' }).addTo(map);
      if (announce) info.textContent = 'مسیر مستقیم نمایش داده شد (سرویس مسیریابی در دسترس نیست)';
    });
  }

  btnGo.onclick = function () {
    if (!dest) {
      info.textContent = 'ابتدا مقصد را جستجو و انتخاب کنید.';
      q.focus();
      return;
    }
    if (!me) {
      startLocation();
      info.textContent = 'در انتظار دریافت موقعیت GPS...';
      return;
    }
    drawRoute(true);
  };

  window.AzadMap = {
    setTileUrl: function (u) { if (u) setTiles(u); },
    onVpnChanged: function (msg) { refreshVpnUi(); if (msg) info.textContent = msg; },
    selectDest: selectDest
  };

  setTiles((window.AzadBridge && AzadBridge.getTileUrl()) || defaultTile);
  refreshVpnUi();
})();
