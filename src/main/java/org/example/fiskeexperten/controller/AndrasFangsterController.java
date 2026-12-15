package org.example.fiskeexperten.controller;

import org.example.fiskeexperten.model.Fangst;
import org.example.fiskeexperten.service.AnvandarService;
import org.example.fiskeexperten.service.BildLagring;
import org.example.fiskeexperten.service.BildRensare;
import org.example.fiskeexperten.service.FangstService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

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

    /**
     * Bilden till en fångst på kartan, alltid rensad från dold information (GPS, namn, kamera).
     * Servern skickar bilden själv i stället för en S3-länk, så att även bilder som laddades upp
     * innan rensningen fanns rensas innan någon annan ser dem.
     * 403 om den inloggades konto inte längre finns (t.ex. borttaget medan sessionen levde).
     * 404 om fångsten inte finns, saknar bild eller bilden inte går att rensa.
     */
    @GetMapping("/andras-fangster/{id}/bild")
    public ResponseEntity<byte[]> bild(@PathVariable Long id, Principal principal) {
        if (!anvandarService.finns(principal.getName())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return fangstService.hittaForKartan(id)
                .map(Fangst::getBildNyckel)
                .flatMap(bildLagring::hamta)
                .flatMap(bild -> {
                    try {
                        return java.util.Optional.of(BildRensare.rensa(bild.data()));
                    } catch (IllegalArgumentException e) {
                        return java.util.Optional.empty(); // t.ex. en gammal HEIC – visas inte för andra
                    }
                })
                .map(ren -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(ren.contentType()))
                        .cacheControl(CacheControl.maxAge(10, TimeUnit.MINUTES).cachePrivate())
                        .body(ren.data()))
                .orElse(ResponseEntity.notFound().build());
    }

    /** För stort eller ogiltigt område → 400 med ett meddelande som kartan kan visa. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> ogiltigtOmrade(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("fel", e.getMessage()));
    }
}
