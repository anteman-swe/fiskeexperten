package org.example.fiskeexperten.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Inställningar för S3 (fiskeexperten.s3.* i application.properties).
 * Lokalt pekar de på Floci i Docker. I en riktig driftsättning sätts de med miljövariabler
 * (S3_ENDPOINT, S3_ACCESS_KEY, S3_SECRET_KEY …) så att inga hemliga nycklar hamnar i koden.
 *
 * @param endpoint      adressen till S3-tjänsten, t.ex. http://localhost:4566 för Floci
 * @param region        AWS-region (Floci accepterar vilken som helst)
 * @param accessKey     åtkomstnyckel
 * @param secretKey     hemlig nyckel
 * @param bucket        bucketen där fångstbilderna sparas (privat – ingen publik åtkomst)
 * @param lankGiltighet hur länge en presignerad visningslänk fungerar
 * @param direktaLankar true = webbläsaren hämtar bilden direkt från S3 med en presignerad länk.
 *                      false = appen hämtar bilden och skickar den vidare (behövs när S3-servern
 *                      inte tillåter att bilderna visas på andra webbplatser, t.ex. Garage-servern)
 */
@ConfigurationProperties("fiskeexperten.s3")
public record S3Egenskaper(
        String endpoint,
        String region,
        String accessKey,
        String secretKey,
        String bucket,
        Duration lankGiltighet,
        boolean direktaLankar) {
}
