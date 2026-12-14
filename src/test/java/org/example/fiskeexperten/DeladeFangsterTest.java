package org.example.fiskeexperten;

import org.example.fiskeexperten.controller.FangstForm;
import org.example.fiskeexperten.model.Fangst;
import org.example.fiskeexperten.service.AnvandarService;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Andras fångster på kartan: bara delade fångster syns, aldrig vem som fångade dem,
 * och bara inom det område som kartan frågar efter.
 * Varje test lägger sina fångster på en egen plats i Norrland, så att testerna inte ser varandras.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostGisTestConfig.class)
class DeladeFangsterTest {

    private static final AtomicInteger RAKNARE = new AtomicInteger();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FangstService fangstService;

    @Autowired
    private AnvandarService anvandarService;

    private String nyEpost(String namn) {
        return namn + "-" + RAKNARE.incrementAndGet() + "@delat.se";
    }

    private Long nyAnvandare(String epost) {
        return anvandarService.skapa(epost, "{noop}hemligt").getId();
    }

    private FangstForm form(String art, double lat, double lng, boolean delad) {
        FangstForm form = FangstForm.ny();
        form.setArt(art);
        form.setPlats("Storsjön");
        form.setVikt(3.5);
        form.setLangd(70);
        form.setDatum(LocalDate.of(2026, 11, 10));
        form.setLat(lat);
        form.setLng(lng);
        form.setDelad(delad);
        return form;
    }

    /** Hämtar id:n för delade fångster i rutan runt (lat, lng) som användaren ser. */
    private List<Long> deladeRunt(Long jag, double lat, double lng) {
        return fangstService.deladeInom(jag, lat - 0.5, lng - 0.5, lat + 0.5, lng + 0.5)
                .stream().map(Fangst::getId).toList();
    }

    @Test
    void nyFangstDelasSomStandardOchKanKryssasUr() {
        assertThat(FangstForm.ny().isDelad()).isTrue();

        Long agare = nyAnvandare(nyEpost("standard"));
        Fangst delad = fangstService.spara(agare, form("Gädda", 63.1, 14.6, true), null);
        Fangst privat = fangstService.spara(agare, form("Gös", 63.1, 14.6, false), null);

        assertThat(fangstService.hitta(agare, delad.getId()).orElseThrow().isDelad()).isTrue();
        assertThat(fangstService.hitta(agare, privat.getId()).orElseThrow().isDelad()).isFalse();
        assertThat(FangstForm.fran(privat).isDelad()).isFalse();
    }

    @Test
    void baraAndrasDeladeFangsterInomOmradetSyns() {
        Long anna = nyAnvandare(nyEpost("anna"));
        Long bertil = nyAnvandare(nyEpost("bertil"));
        double lat = 64.2, lng = 19.8;

        Fangst bertilsDelade = fangstService.spara(bertil, form("Gädda", lat, lng, true), null);
        Fangst bertilsPrivata = fangstService.spara(bertil, form("Lax", lat, lng, false), null);
        Fangst langtBort = fangstService.spara(bertil, form("Öring", lat + 3, lng, true), null);
        Fangst annasEgna = fangstService.spara(anna, form("Abborre", lat, lng, true), null);

        List<Long> annaSer = deladeRunt(anna, lat, lng);
        assertThat(annaSer).contains(bertilsDelade.getId())
                .doesNotContain(bertilsPrivata.getId(), langtBort.getId(), annasEgna.getId());

        // Bertil ser Annas delade, men inte sina egna
        assertThat(deladeRunt(bertil, lat, lng)).contains(annasEgna.getId())
                .doesNotContain(bertilsDelade.getId());
    }

    @Test
    void attSlutaDelaTarBortFangstenFranAndrasKarta() {
        Long anna = nyAnvandare(nyEpost("anna"));
        Long bertil = nyAnvandare(nyEpost("bertil"));
        double lat = 65.0, lng = 21.0;
        Fangst f = fangstService.spara(bertil, form("Gädda", lat, lng, true), null);
        assertThat(deladeRunt(anna, lat, lng)).contains(f.getId());

        fangstService.uppdatera(bertil, f.getId(), form("Gädda", lat, lng, false), null);

        assertThat(deladeRunt(anna, lat, lng)).doesNotContain(f.getId());
    }

    @Test
    void apiVisarDatumMattOchPlatsMenIngetOmAgaren() throws Exception {
        String annaEpost = nyEpost("anna");
        String bertilEpost = nyEpost("bertil");
        nyAnvandare(annaEpost);
        Long bertil = nyAnvandare(bertilEpost);
        double lat = 66.1, lng = 17.5;
        Fangst f = fangstService.spara(bertil, form("Gädda", lat, lng, true), "bild-delad-1");

        mockMvc.perform(get("/api/delade-fangster")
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
                        .value("/delade-fangster/" + f.getId() + "/bild"))
                // Anonymt: varken ägarens id, e-post eller bildens nyckel skickas
                .andExpect(content().string(not(containsString("agare"))))
                .andExpect(content().string(not(containsString(bertilEpost))))
                .andExpect(content().string(not(containsString("bild-delad-1"))));
    }

    @Test
    void forStortEllerOgiltigtOmradeNekas() throws Exception {
        String epost = nyEpost("stor");
        nyAnvandare(epost);

        mockMvc.perform(get("/api/delade-fangster")
                        .param("syd", "50").param("vast", "0").param("nord", "70").param("ost", "30")
                        .with(user(epost)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fel").value("Området är för stort – zooma in på kartan"));

        mockMvc.perform(get("/api/delade-fangster")
                        .param("syd", "60").param("vast", "15").param("nord", "59").param("ost", "16")
                        .with(user(epost)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void apiKraverInloggning() throws Exception {
        mockMvc.perform(get("/api/delade-fangster")
                        .param("syd", "59").param("vast", "15").param("nord", "60").param("ost", "16"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void bildVisasBaraForDeladeFangster() throws Exception {
        String annaEpost = nyEpost("anna");
        nyAnvandare(annaEpost);
        Long bertil = nyAnvandare(nyEpost("bertil"));
        Fangst delad = fangstService.spara(bertil, form("Gädda", 67.0, 20.0, true), "fangster/delad-bild");
        Fangst privat = fangstService.spara(bertil, form("Lax", 67.0, 20.0, false), "fangster/privat-bild");
        Fangst utanBild = fangstService.spara(bertil, form("Gös", 67.0, 20.0, true), null);

        // Delad med bild: skickas vidare till en signerad S3-länk
        mockMvc.perform(get("/delade-fangster/{id}/bild", delad.getId()).with(user(annaEpost)))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", containsString("fangster/delad-bild")));

        mockMvc.perform(get("/delade-fangster/{id}/bild", privat.getId()).with(user(annaEpost)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/delade-fangster/{id}/bild", utanBild.getId()).with(user(annaEpost)))
                .andExpect(status().isNotFound());
        // Den vanliga bildadressen är fortfarande bara för ägaren
        mockMvc.perform(get("/fangster/{id}/bild", delad.getId()).with(user(annaEpost)))
                .andExpect(status().isNotFound());
    }
}
