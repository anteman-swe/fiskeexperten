(function () {
  const knapp = document.getElementById('foresla-art');
  const bild = document.getElementById('bild');
  const art = document.getElementById('art');
  const status = document.getElementById('artforslag-status');

  knapp.addEventListener('click', async function () {
    const fil = bild.files[0];
    if (!fil) {
      status.textContent = 'Välj en bild först.';
      return;
    }

    const ursprungligArt = art.value;
    const data = new FormData();
    data.append('bild', fil);
    const headers = { [knapp.dataset.csrfHeader]: knapp.dataset.csrfToken, skip_zrok_interstitial: '1' };
    knapp.disabled = true;
    status.textContent = 'Analyserar bilden…';
    try {
      const svar = await fetch(knapp.dataset.url, { method: 'POST', headers, body: data });
      const resultat = await svar.json();
      if (!svar.ok) throw new Error(resultat.fel || 'Kunde inte föreslå en art.');
      if (bild.files[0] !== fil || art.value !== ursprungligArt) {
        status.textContent = 'Bilden eller arten ändrades under analysen. Försök igen.';
        return;
      }
      if (!resultat.art) throw new Error('Kunde inte föreslå en art.');
      art.value = resultat.art;
      status.textContent = 'Kontrollera förslaget innan du sparar.';
    } catch (fel) {
      status.textContent = fel.message || 'Kunde inte föreslå en art.';
    } finally {
      knapp.disabled = false;
    }
  });
})();
