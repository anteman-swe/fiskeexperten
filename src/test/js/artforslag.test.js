const { readFileSync } = require('node:fs');
const { runInNewContext } = require('node:vm');
const { test } = require('node:test');
const assert = require('node:assert/strict');

function setup(fetch) {
    const knapp = {
        dataset: {
            url: '/api/artforslag',
            csrfHeader: 'X-CSRF-TOKEN',
            csrfToken: 'token'
        },
        addEventListener(_, fn) { this.click = fn; }
    };
    const bild = { files: [] };
    const art = { value: '' };
    const status = { textContent: '' };
    const elements = { 'foresla-art': knapp, bild, art, 'artforslag-status': status };
    class FormData { constructor() { this.fields = {}; } append(name, value) { this.fields[name] = value; } }
    runInNewContext(readFileSync('src/main/resources/static/js/artforslag.js', 'utf8'), {
        document: { getElementById: id => elements[id] }, FormData, fetch
    });
    return { knapp, bild, art, status };
}

test('skickar den valda bilden och fyller i arten utan att spara formuläret', async () => {
    const fil = { name: 'fisk.jpg' };
    let request;
    const ui = setup(async (url, options) => { request = { url, options }; return { ok: true, json: async () => ({ art: 'Abborre' }) }; });
    ui.bild.files = [fil];
    await ui.knapp.click();
    assert.equal(request.url, '/api/artforslag');
    assert.equal(request.options.body.fields.bild, fil);

    assert.equal(request.options.headers['X-CSRF-TOKEN'], 'token');
    assert.equal(request.options.headers.skip_zrok_interstitial, '1');
    assert.equal(ui.art.value, 'Abborre');
    assert.equal(ui.knapp.disabled, false);
});

test('kräver en nyvald bild och visar serverfel', async () => {
    const ui = setup(async () => ({ ok: false, json: async () => ({ fel: 'Tjänsten är inte konfigurerad.' }) }));
    await ui.knapp.click();
    assert.equal(ui.status.textContent, 'Välj en bild först.');
    ui.bild.files = [{}];
    await ui.knapp.click();
    assert.equal(ui.status.textContent, 'Tjänsten är inte konfigurerad.');
    assert.equal(ui.art.value, '');
});

test('skriver inte över användarens ändringar medan analysen pågår', async () => {
    let finish;
    const ui = setup(() => new Promise(resolve => { finish = resolve; }));
    ui.bild.files = [{}];
    const pending = ui.knapp.click();
    ui.art.value = 'Gädda';
    finish({ ok: true, json: async () => ({ art: 'Abborre' }) });
    await pending;
    assert.equal(ui.art.value, 'Gädda');
    assert.match(ui.status.textContent, /ändrades/);
});
