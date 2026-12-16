package org.example.fiskeexperten.service;

import java.net.URI;
import java.util.Optional;

/**
 * Sparar och hämtar fångstbilder. Två varianter, styrs av fiskeexperten.bilder.lagring:
 *  - s3 (standard): S3BildLagring – bilderna i en privat S3-bucket (Garage-servern)
 *  - minne: MinnesBildLagring – bilderna i minnet, t.ex. för tester utan Docker
 */
public interface BildLagring {

    /**
     * Sparar bilden och returnerar en nyckel som används för att hämta den igen.
     * data ska redan vara rensad från metadata (BildRensare), och contentType är bildens
     * verkliga typ – inte det webbläsaren påstod.
     */
    String spara(byte[] data, String contentType);

    Optional<Bild> hamta(String nyckel);

    void radera(String nyckel);

    /**
     * En tillfällig länk som webbläsaren kan hämta bilden från direkt (presignerad S3-länk).
     * Tom om lagringen inte har sådana länkar – då skickar servern bilden själv.
     */
    default Optional<URI> visningsLank(String nyckel) {
        return Optional.empty();
    }

    record Bild(byte[] data, String contentType) {
    }
}
