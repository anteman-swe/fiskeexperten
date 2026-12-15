package org.example.fiskeexperten;

import org.example.fiskeexperten.controller.FangstForm;
import org.example.fiskeexperten.model.Fangst;
import org.example.fiskeexperten.service.AnvandarService;
import org.example.fiskeexperten.service.BildLagring;
import org.example.fiskeexperten.service.FangstService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Andras fångster på kartan: alla andras fångster syns, men aldrig vem som fångade dem,
 * och bara inom det område som kartan frågar efter.
 * Varje test lägger sina fångster på en egen plats i Norrland, så att testerna inte ser varandras.
 */
@SpringBootTest(properties = "fiskeexperten.bilder.lagring=minne") // bilder i minnet, ingen S3 behövs
@AutoConfigureMockMvc
@Import(PostGisTestConfig.class)
class AndrasFangsterTest {

    private static final AtomicInteger RAKNARE = new AtomicInteger();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FangstService fangstService;

    @Autowired
    private AnvandarService anvandarService;

    @Autowired
    private BildLagring bildLagring;

    private String nyEpost(String namn) {
        return namn + "-" + RAKNARE.incrementAndGet() + "@andra.se";
    }

    private Long nyAnvandare(String epost) {
        return anvandarService.skapa(epost, "{noop}hemligt").getId();
    }

    private FangstForm form(String art, double lat, double lng) {
        FangstForm form = FangstForm.ny();
        form.setArt(art);
        form.setPlats("Storsjön");
        form.setVikt(3.5);
        form.setLangd(70);
        form.setDatum(LocalDate.of(2026, 11, 10));
        form.setLat(lat);
        form.setLng(lng);
        return form;
    }

    /** id:n för andras fångster i rutan runt (lat, lng) som användaren ser. */
    private List<Long> andrasRunt(Long jag, double lat, double lng) {
        return fangstService.andrasInom(jag, lat - 0.5, lng - 0.5, lat + 0.5, lng + 0.5)
                .stream().map(Fangst::getId).toList();
    }

    @Test
    void andrasFangsterInomOmradetSynsMenInteEgna() {
        Long anna = nyAnvandare(nyEpost("anna"));
        Long bertil = nyAnvandare(nyEpost("bertil"));
        double lat = 64.2, lng = 19.8;

        Fangst bertils = fangstService.spara(bertil, form("Gädda", lat, lng), null);
        Fangst langtBort = fangstService.spara(bertil, form("Öring", lat + 3, lng), null);
        Fangst annas = fangstService.spara(anna, form("Abborre", lat, lng), null);

        assertThat(andrasRunt(anna, lat, lng)).contains(bertils.getId())
                .doesNotContain(langtBort.getId(), annas.getId());

        // Bertil ser Annas fångst, men inte sina egna
        assertThat(andrasRunt(bertil, lat, lng)).contains(annas.getId())
                .doesNotContain(bertils.getId());
    }

    @Test
    void raderadFangstForsvinnerFranAndrasKarta() {
        Long anna = nyAnvandare(nyEpost("anna"));
        Long bertil = nyAnvandare(nyEpost("bertil"));
        double lat = 65.0, lng = 21.0;
        Fangst f = fangstService.spara(bertil, form("Gädda", lat, lng), null);
        assertThat(andrasRunt(anna, lat, lng)).contains(f.getId());

        fangstService.radera(bertil, f.getId());

        assertThat(andrasRunt(anna, lat, lng)).doesNotContain(f.getId());
    }

    @Test
    void apiVisarDatumMattOchPlatsMenIngetOmAgaren() throws Exception {
        String annaEpost = nyEpost("anna");
        String bertilEpost = nyEpost("bertil");
        nyAnvandare(annaEpost);
        Long bertil = nyAnvandare(bertilEpost);
        double lat = 66.1, lng = 17.5;
        Fangst f = fangstService.spara(bertil, form("Gädda", lat, lng), "bild-andra-1");

        mockMvc.perform(get("/api/andras-fangster")
                        .param("syd", String.valueOf(lat - 0.1)).param("vast", String.valueOf(lng - 0.1))
                        .param("nord", String.valueOf(lat + 0.1)).param("ost", String.valueOf(lng + 0.1))
                        .with(user(annaEpost)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + f.getId() + ")].art").value("Gädda"))
                .andExpect(jsonPath("$[?(@.id == " + f.getId() + ")].datumText").value("10 nov 2026"))
                .andExpect(jsonPath("$[?(@.id == " + f.getId() + ")].viktKg").value(3.5))
                .andExpect(jsonPath("$[?(@.id == " + f.getId() + ")].langdCm").value(70))
                .andExpect(jsonPath("$[?(@.id == " + f.getId() + ")].plats").value("Storsjön"))
                .andExpect(jsonPath("$[?(@.id == " + f.getId() + ")].bildUrl")
                        .value("/andras-fangster/" + f.getId() + "/bild"))
                // Anonymt: varken ägarens id, e-post eller bildens nyckel skickas
                .andExpect(content().string(not(containsString("agare"))))
                .andExpect(content().string(not(containsString(bertilEpost))))
                .andExpect(content().string(not(containsString("bild-andra-1"))));
    }

    @Test
    void forStortEllerOgiltigtOmradeNekas() throws Exception {
        String epost = nyEpost("stor");
        nyAnvandare(epost);

        mockMvc.perform(get("/api/andras-fangster")
                        .param("syd", "50").param("vast", "0").param("nord", "70").param("ost", "30")
                        .with(user(epost)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fel").value("Området är för stort – zooma in på kartan"));

        mockMvc.perform(get("/api/andras-fangster")
                        .param("syd", "60").param("vast", "15").param("nord", "59").param("ost", "16")
                        .with(user(epost)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void apiKraverInloggning() throws Exception {
        mockMvc.perform(get("/api/andras-fangster")
                        .param("syd", "59").param("vast", "15").param("nord", "60").param("ost", "16"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void andraFarBildenRensadAvenOmDenSparadesOrensad() throws Exception {
        String annaEpost = nyEpost("anna");
        nyAnvandare(annaEpost);
        Long bertil = nyAnvandare(nyEpost("bertil"));
        // En gammal bild som laddades upp innan rensningen fanns: GPS och namn ligger kvar i filen
        String nyckel = bildLagring.spara(BildRensareTest.jpegFranMobil(BildRensareTest.skriv("jpg")), "image/jpeg");
        Fangst medBild = fangstService.spara(bertil, form("Gädda", 67.0, 20.0), nyckel);
        Fangst utanBild = fangstService.spara(bertil, form("Gös", 67.0, 20.0), null);

        byte[] svar = mockMvc.perform(get("/andras-fangster/{id}/bild", medBild.getId()).with(user(annaEpost)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(BildRensareTest.innehaller(svar, "GPSLAT")).isFalse();
        assertThat(BildRensareTest.innehaller(svar, "Pauli")).isFalse();

        mockMvc.perform(get("/andras-fangster/{id}/bild", utanBild.getId()).with(user(annaEpost)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/andras-fangster/{id}/bild", 999_999_999L).with(user(annaEpost)))
                .andExpect(status().isNotFound());
        // En session vars konto inte längre finns får inga bilder
        mockMvc.perform(get("/andras-fangster/{id}/bild", medBild.getId()).with(user(nyEpost("borttagen"))))
                .andExpect(status().isForbidden());
        // Den vanliga bildadressen (och redigering) är fortfarande bara för ägaren
        mockMvc.perform(get("/fangster/{id}/bild", medBild.getId()).with(user(annaEpost)))
                .andExpect(status().isNotFound());
    }
}
