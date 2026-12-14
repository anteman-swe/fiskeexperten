package org.example.fiskeexperten.controller;

import org.example.fiskeexperten.service.BildLagring;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.net.URI;
import java.util.Optional;

/**
 * Svar för ägarens egna fångstbilder (andras bilder skickas rensade av AndrasFangsterController).
 * Med S3 skickas webbläsaren vidare (302) till en tillfällig, signerad länk direkt till bilden i bucketen.
 * Utan sådana länkar (minneslagring) skickar servern bilden själv.
 */
final class BildSvar {

    private BildSvar() {
    }

    /** nyckel = bildens nyckel i BildLagring, eller tom om fångsten saknas/inte får visas. */
    static ResponseEntity<byte[]> skicka(BildLagring bildLagring, Optional<String> nyckel) {
        if (nyckel.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        Optional<URI> lank = bildLagring.visningsLank(nyckel.get());
        if (lank.isPresent()) {
            // no-store: be om en ny signerad länk varje gång, så att en gammal (utgången) inte återanvänds
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(lank.get())
                    .cacheControl(CacheControl.noStore())
                    .build();
        }

        return bildLagring.hamta(nyckel.get())
                .map(b -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(b.contentType()))
                        .cacheControl(CacheControl.noCache())
                        .body(b.data()))
                .orElse(ResponseEntity.notFound().build());
    }
}
