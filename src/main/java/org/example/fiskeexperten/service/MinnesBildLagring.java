package org.example.fiskeexperten.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Håller bilderna i minnet – de försvinner när appen startas om.
 * Används bara med fiskeexperten.bilder.lagring=minne (t.ex. om man kör utan Docker).
 */
@Service
@ConditionalOnProperty(name = "fiskeexperten.bilder.lagring", havingValue = "minne")
public class MinnesBildLagring implements BildLagring {

    private final Map<String, Bild> bilder = new ConcurrentHashMap<>();

    @Override
    public String spara(byte[] data, String contentType) {
        String nyckel = UUID.randomUUID().toString();
        bilder.put(nyckel, new Bild(data, contentType));
        return nyckel;
    }

    @Override
    public Optional<Bild> hamta(String nyckel) {
        return Optional.ofNullable(bilder.get(nyckel));
    }

    @Override
    public void radera(String nyckel) {
        if (nyckel != null) {
            bilder.remove(nyckel);
        }
    }
}
