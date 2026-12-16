/*
 * FiskeExperten – andras fångster i närheten
 * - Hämtar andra användares fångster inom det område som syns på kartan
 *   (/api/andras-fangster) när man har zoomat in tillräckligt.
 * - Visar dem som grå nålar. Klick på en nål visar datum, bild, vikt, längd och plats.
 * - Fångsterna är anonyma: servern skickar aldrig vem som fångade dem.
 * Kräver att karta.js har körts först (window.fiskeKarta).
 */
(function () {
  'use strict';

  const karta = window.fiskeKarta;
  const info = document.getElementById('andra-info');
  const infoText = document.getElementById('andra-info-text');
  if (!karta || !info || !infoText) return;

  /** Lägre zoom än så här ger för stort område (servern nekar då). */
  const MIN_ZOOM = 8;
  // Nålarna är grå (se .fisk-marker--andra i app.css), så att de skiljer sig från de egna, färgade

  const FISK_SVG = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" class="icon icon-xl"><path d="M6.5 12c.94-3.46 4.94-6 8.5-6 3.56 0 6.06 2.54 7 6-.94 3.47-3.44 6-7 6s-7.56-2.53-8.5-6Z"/><path d="M18 12v.5"/><path d="M16 17.93a9.77 9.77 0 0 1 0-11.86"/><path d="M7 10.67C7 8 5.58 5.97 2.73 5.5c-1 1.5-1 5 .23 6.5-1.24 1.5-1.24 5-.23 6.5C5.58 18.03 7 16 7 13.33"/></svg>';

  const ikon = L.divIcon({
    className: 'fisk-marker fisk-marker--andra',
    html: '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 10c0 4.993-5.539 10.193-7.399 11.799a1 1 0 0 1-1.202 0C9.539 20.193 4 14.993 4 10a8 8 0 0 1 16 0"/><circle cx="12" cy="10" r="3"/></svg>',
    iconSize: [32, 32],
    iconAnchor: [16, 32],
    popupAnchor: [0, -30]
  });

  /** Skyddar mot att andras text tolkas som HTML. */
  function esc(text) {
    return String(text == null ? '' : text).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  function rad(etikett, varde) {
    return '<tr><th>' + etikett + '</th><td>' + esc(varde) + '</td></tr>';
  }

  /** All info om fångsten: bild, art, datum, vikt, längd och plats. */
  function popupHtml(f) {
    const bild = f.bildUrl
        ? '<div class="fisk-bild popup-bild"><img class="fisk-foto" src="' + esc(f.bildUrl) + '" alt="' + esc(f.art) + '"></div>'
        : '<div class="fisk-bild popup-bild grad-3">' + FISK_SVG + '</div>';
    const vikt = f.viktKg == null ? '–' : String(f.viktKg).replace('.', ',') + ' kg';
    const langd = f.langdCm == null ? '–' : f.langdCm + ' cm';
    const position = Number(f.lat).toFixed(4) + ', ' + Number(f.lng).toFixed(4);
    return bild +
        '<div class="popup-body">' +
        '<h3>' + esc(f.art) + '</h3>' +
        '<p class="small muted">Fångad av en annan fiskare</p>' +
        '<table class="popup-tabell">' +
        rad('Datum', f.datumText) +
        rad('Vikt', vikt) +
        rad('Längd', langd) +
        rad('Plats', f.plats) +
        rad('Position', position) +
        '</table>' +
        '</div>';
  }

  const lager = L.layerGroup().addTo(karta);
  const visade = {}; // id -> { markor, data }, så att öppna popupper inte stängs när kartan flyttas
  let senasteFraga = 0;

  function visa(text) {
    infoText.textContent = text;
  }

  function rensa() {
    Object.keys(visade).forEach(function (id) {
      lager.removeLayer(visade[id].markor);
      delete visade[id];
    });
  }

  function begransa(varde, min, max) {
    return Math.min(max, Math.max(min, varde));
  }

  /** Byter ut nålarna mot de fångster som finns i området nu. */
  function rita(lista) {
    const nya = {};
    lista.forEach(function (f) { nya[f.id] = f; });

    Object.keys(visade).forEach(function (id) {
      if (!nya[id]) {
        lager.removeLayer(visade[id].markor);
        delete visade[id];
      }
    });
    lista.forEach(function (f) {
      const data = JSON.stringify(f);
      const befintlig = visade[f.id];
      if (befintlig) {
        // Samma nål ligger kvar (så att en öppen popup inte stängs), men får nya uppgifter
        // om ägaren har ändrat fångsten sedan sist.
        if (befintlig.data !== data) {
          befintlig.markor.setLatLng([f.lat, f.lng]);
          befintlig.markor.setPopupContent(popupHtml(f));
          const el = befintlig.markor.getElement && befintlig.markor.getElement();
          if (el) el.title = f.art + ' (annan fiskare)';
          befintlig.data = data;
        }
        return;
      }
      const markor = L.marker([f.lat, f.lng], { icon: ikon, title: f.art + ' (annan fiskare)' })
          .bindPopup(popupHtml(f), { className: 'fisk-popup', minWidth: 240, maxWidth: 260 })
          .addTo(lager);

      // Klick på andras pin ska också fylla i positionen i registreringsformuläret när panelen är öppen.
      // Popupen öppnas som vanligt av Leaflet oavsett panelen.
      markor.on('click', function () {
        const drawer = document.getElementById('drawer');
        if (drawer && drawer.classList.contains('is-open') && window.fiskeSattPosition) {
          window.fiskeSattPosition(f.lat, f.lng);
        }
      });

      visade[f.id] = { markor: markor, data: data };
    });

    visa(lista.length === 0
        ? 'Inga andra fångster här'
        : lista.length + (lista.length === 1 ? ' fångst' : ' fångster') + ' från andra här');
  }

  async function hamta() {
    const fraga = ++senasteFraga;
    if (karta.getZoom() < MIN_ZOOM) {
      rensa();
      visa('Zooma in för att se andras fångster i närheten');
      return;
    }

    const b = karta.getBounds();
    const params = new URLSearchParams({
      syd: begransa(b.getSouth(), -90, 90).toFixed(5),
      vast: begransa(b.getWest(), -180, 180).toFixed(5),
      nord: begransa(b.getNorth(), -90, 90).toFixed(5),
      ost: begransa(b.getEast(), -180, 180).toFixed(5)
    });

    try {
      const svar = await fetch(info.dataset.url + '?' + params, { headers: { Accept: 'application/json' } });
      const data = await svar.json();
      if (fraga !== senasteFraga) return; // kartan har flyttats igen, ett nyare svar är på väg
      if (!svar.ok) {
        visa(data && data.fel ? data.fel : 'Kunde inte hämta andras fångster');
        return;
      }
      rita(data);
    } catch (fel) {
      if (fraga !== senasteFraga) return;
      visa('Kunde inte hämta andras fångster');
    }
  }

  karta.on('moveend', hamta);
  hamta();
})();
