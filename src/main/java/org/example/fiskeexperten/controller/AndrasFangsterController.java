package org.example.fiskeexperten.controller;

import org.example.fiskeexperten.model.Fangst;
import org.example.fiskeexperten.service.AnvandarService;
import org.example.fiskeexperten.service.BildLagring;
import org.example.fiskeexperten.service.FangstService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.Map;

/**
 * Andras fångster i närheten. Kräver inloggning (SecurityConfig) och visar aldrig vem som fångade dem.
 */
@RestController
public class AndrasFangsterController {

    private final FangstService fangstService;
    private final AnvandarService anvandarService;
    private final BildLagring bildLagring;

    public AndrasFangsterController(FangstService fangstService, AnvandarService anvandarService,
                                    BildLagring bildLagring) {
        this.fangstService = fangstService;
        this.anvandarService = anvandarService;
        this.bildLagring = bildLagring;
    }

    /**
     * Andras fångster inom det område som syns på kartan.
     * Exempel: GET /api/andras-fangster?syd=59.1&vast=15.9&nord=59.9&ost=17.2
     */
    @GetMapping("/api/andras-fangster")
    public List<AndrasFangstSvar> inom(@RequestParam double syd, @RequestParam double vast,
                                      @RequestParam double nord, @RequestParam double ost,
                                      Principal principal) {
        Long jag = anvandarService.idFor(principal.getName());
        return fangstService.andrasInom(jag, syd, vast, nord, ost).stream()
                .map(AndrasFangstSvar::fran)
                .toList();
    }

    /** Bilden till en fångst på kartan. 404 om fångsten inte finns eller saknar bild. */
    @GetMapping("/andras-fangster/{id}/bild")
    public ResponseEntity<byte[]> bild(@PathVariable Long id) {
        return BildSvar.skicka(bildLagring, fangstService.hittaForKartan(id).map(Fangst::getBildNyckel));
    }

    /** För stort eller ogiltigt område → 400 med ett meddelande som kartan kan visa. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> ogiltigtOmrade(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("fel", e.getMessage()));
    }
}
