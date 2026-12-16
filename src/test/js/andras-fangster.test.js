// Tester för src/main/resources/static/js/andras-fangster.js
// Körs med:  node --test "src/test/js/**/*.test.js"
// Leaflet, kartan och fetch ersätts av enkla låtsasobjekt, så inget behöver installeras.
const { readFileSync } = require("node:fs");
const { runInNewContext } = require("node:vm");
const { test } = require("node:test");
const assert = require("node:assert/strict");

const GADDA = {
    id: 7, art: "Gädda", viktKg: 6.1, langdCm: 95, datumText: "10 nov 2026",
    plats: "Mälaren, Kungsör", lat: 59.42, lng: 16.1, bildUrl: "/andras-fangster/7/bild"
};
const ABBORRE = {
    id: 8, art: "Abborre", viktKg: null, langdCm: 41, datumText: "5 nov 2026",
    plats: "Mälaren, Köping", lat: 59.51, lng: 15.99, bildUrl: null
};

/** Startar skriptet med en låtsaskarta. svar = det som fetch ska returnera. */
function setup({ zoom = 10, svar = { ok: true, data: [] } } = {}) {
    const markorer = [];
    const lager = {
        lagt: new Set(),
        addTo() { return this; },
        removeLayer(m) { this.lagt.delete(m); }
    };
    const L = {
        divIcon: (o) => o,
        layerGroup: () => lager,
        marker(latlng, options) {
            const m = {
                latlng, options, popup: null,
                bindPopup(html) { this.popup = html; return this; },
                setPopupContent(html) { this.popup = html; return this; },
                setLatLng(ll) { this.latlng = ll; return this; },
                addTo(l) { l.lagt.add(this); return this; },
                on() { return this; }
            };
            markorer.push(m);
            return m;
        }
    };
    const karta = {
        zoom, listeners: {},
        getZoom() { return this.zoom; },
        getBounds: () => ({ getSouth: () => 59.1, getWest: () => 15.9, getNorth: () => 59.9, getEast: () => 17.2 }),
        on(typ, fn) { this.listeners[typ] = fn; }
    };
    const info = { dataset: { url: "/api/andras-fangster" } };
    const infoText = { textContent: "" };
    const document = { getElementById: (id) => ({ "andra-info": info, "andra-info-text": infoText })[id] };
    const anrop = [];
    let nastaSvar = svar;
    const fetch = async (url) => {
        anrop.push(url);
        const s = nastaSvar;
        return { ok: s.ok, json: async () => s.data };
    };
    runInNewContext(readFileSync("src/main/resources/static/js/andras-fangster.js", "utf8"), {
        window: { fiskeKarta: karta }, document, L, fetch, URLSearchParams
    });
    return { karta, lager, markorer, infoText, anrop, sattSvar(s) { nastaSvar = s; } };
}

const vanta = () => new Promise((r) => setImmediate(r));

test("hämtar andras fångster inom det område som syns", async () => {
    const ui = setup({ svar: { ok: true, data: [GADDA, ABBORRE] } });
    await vanta();
    assert.equal(ui.anrop.length, 1);
    const url = new URL(ui.anrop[0], "http://x");
    assert.equal(url.pathname, "/api/andras-fangster");
    assert.equal(url.searchParams.get("syd"), "59.10000");
    assert.equal(url.searchParams.get("ost"), "17.20000");
    assert.equal(ui.lager.lagt.size, 2);
    assert.deepEqual(Array.from(ui.markorer[0].latlng), [59.42, 16.1]);
    assert.equal(ui.infoText.textContent, "2 fångster från andra här");
});

test("popupen visar datum, bild, vikt, längd och plats", async () => {
    const ui = setup({ svar: { ok: true, data: [GADDA] } });
    await vanta();
    const html = ui.markorer[0].popup;
    assert.match(html, /Gädda/);
    assert.match(html, /10 nov 2026/);
    assert.match(html, /src="\/andras-fangster\/7\/bild"/);
    assert.match(html, /6,1 kg/);
    assert.match(html, /95 cm/);
    assert.match(html, /Mälaren, Kungsör/);
    assert.match(html, /59\.4200, 16\.1000/);
});

test("saknad bild och vikt ger ingen trasig bild eller 'null'", async () => {
    const ui = setup({ svar: { ok: true, data: [ABBORRE] } });
    await vanta();
    const html = ui.markorer[0].popup;
    assert.doesNotMatch(html, /<img/);
    assert.doesNotMatch(html, /null/);
    assert.match(html, /41 cm/);
});

test("text från andra tolkas inte som HTML", async () => {
    const ui = setup({ svar: { ok: true, data: [{ ...GADDA, art: "<img src=x onerror=alert(1)>" }] } });
    await vanta();
    assert.doesNotMatch(ui.markorer[0].popup, /<img src=x/);
    assert.match(ui.markorer[0].popup, /&lt;img src=x/);
});

test("utzoomat hämtas inget och gamla nålar tas bort", async () => {
    const ui = setup({ svar: { ok: true, data: [GADDA] } });
    await vanta();
    assert.equal(ui.lager.lagt.size, 1);
    ui.karta.zoom = 5;
    ui.karta.listeners.moveend();
    await vanta();
    assert.equal(ui.anrop.length, 1);
    assert.equal(ui.lager.lagt.size, 0);
    assert.match(ui.infoText.textContent, /Zooma in/);
});

test("när kartan flyttas behålls nålar som finns kvar och nya läggs till", async () => {
    const ui = setup({ svar: { ok: true, data: [GADDA] } });
    await vanta();
    const forsta = ui.markorer[0];
    ui.sattSvar({ ok: true, data: [GADDA, ABBORRE] });
    ui.karta.listeners.moveend();
    await vanta();
    assert.equal(ui.markorer.length, 2); // Gäddan ritades inte om
    assert.ok(ui.lager.lagt.has(forsta));
    assert.equal(ui.lager.lagt.size, 2);
});

test("en ändrad fångst får ny position och popup på samma nål", async () => {
    const ui = setup({ svar: { ok: true, data: [GADDA] } });
    await vanta();
    const nal = ui.markorer[0];
    ui.sattSvar({ ok: true, data: [{ ...GADDA, art: "Gös", lat: 59.6, lng: 16.3, viktKg: 2.5 }] });
    ui.karta.listeners.moveend();
    await vanta();
    assert.equal(ui.markorer.length, 1); // ingen ny nål
    assert.deepEqual(Array.from(nal.latlng), [59.6, 16.3]);
    assert.match(nal.popup, /Gös/);
    assert.match(nal.popup, /2,5 kg/);
    assert.ok(ui.lager.lagt.has(nal));
});

test("felmeddelande från servern visas", async () => {
    const ui = setup({ svar: { ok: false, data: { fel: "Området är för stort – zooma in på kartan" } } });
    await vanta();
    assert.equal(ui.infoText.textContent, "Området är för stort – zooma in på kartan");
    assert.equal(ui.lager.lagt.size, 0);
});
