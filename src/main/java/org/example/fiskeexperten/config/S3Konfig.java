package org.example.fiskeexperten.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;

/**
 * Skapar S3-klienten och "presignern" (som gör tillfälliga länkar till privata bilder).
 * Används när fiskeexperten.bilder.lagring=s3 (standard).
 */
@Configuration
@EnableConfigurationProperties(S3Egenskaper.class)
@ConditionalOnProperty(name = "fiskeexperten.bilder.lagring", havingValue = "s3", matchIfMissing = true)
public class S3Konfig {

    @Bean
    public S3Client s3Client(S3Egenskaper s3) {
        return S3Client.builder()
                .endpointOverride(URI.create(s3.endpoint()))
                .region(Region.of(s3.region()))
                .credentialsProvider(nycklar(s3))
                // https://server/bucket/nyckel i stället för https://bucket.server/nyckel
                .forcePathStyle(true)
                // Nyare AWS SDK skickar extra kontrollsummor som inte alla S3-kompatibla tjänster förstår
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .build();
    }

    @Bean
    public S3Presigner s3Presigner(S3Egenskaper s3) {
        return S3Presigner.builder()
                .endpointOverride(URI.create(s3.endpoint()))
                .region(Region.of(s3.region()))
                .credentialsProvider(nycklar(s3))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
    }

    private static StaticCredentialsProvider nycklar(S3Egenskaper s3) {
        return StaticCredentialsProvider.create(AwsBasicCredentials.create(s3.accessKey(), s3.secretKey()));
    }
}
