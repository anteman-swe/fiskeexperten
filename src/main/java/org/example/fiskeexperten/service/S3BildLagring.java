package org.example.fiskeexperten.service;

import org.example.fiskeexperten.config.S3Egenskaper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Optional;
import java.util.UUID;

/**
 * Sparar fångstbilder i en S3-bucket (lokalt: Floci i Docker).
 *
 * Säkerhet:
 *  - Bucketen är privat. Ingen kan läsa en bild utan en signerad länk.
 *  - Länken skapas först efter att KartaController kollat att bilden tillhör den inloggade användaren,
 *    och den slutar fungera efter fiskeexperten.s3.lank-giltighet (t.ex. 10 minuter).
 *  - Nyckeln är ett slumpat UUID, så det går inte att gissa sig till andras bilder.
 */
@Service
@ConditionalOnProperty(name = "fiskeexperten.bilder.lagring", havingValue = "s3", matchIfMissing = true)
public class S3BildLagring implements BildLagring {

    private static final String MAPP = "fangster/";

    private final S3Client s3;
    private final S3Presigner presigner;
    private final S3Egenskaper egenskaper;
    private volatile boolean bucketKlar;

    public S3BildLagring(S3Client s3, S3Presigner presigner, S3Egenskaper egenskaper) {
        this.s3 = s3;
        this.presigner = presigner;
        this.egenskaper = egenskaper;
    }

    @Override
    public String spara(byte[] data, String contentType) {
        skapaBucketOmDenSaknas();
        String nyckel = MAPP + UUID.randomUUID();
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(egenskaper.bucket())
                .key(nyckel)
                .contentType(contentType)
                .contentLength((long) data.length)
                .build();
        s3.putObject(request, RequestBody.fromBytes(data));
        return nyckel;
    }

    @Override
    public Optional<Bild> hamta(String nyckel) {
        try {
            ResponseBytes<GetObjectResponse> svar = s3.getObjectAsBytes(GetObjectRequest.builder()
                    .bucket(egenskaper.bucket()).key(nyckel).build());
            return Optional.of(new Bild(svar.asByteArray(), svar.response().contentType()));
        } catch (NoSuchKeyException | NoSuchBucketException e) {
            // Bilden finns inte – eller bucketen har inte skapats än (ingen bild uppladdad ännu)
            return Optional.empty();
        }
    }

    @Override
    public void radera(String nyckel) {
        if (nyckel == null) {
            return;
        }
        try {
            s3.deleteObject(DeleteObjectRequest.builder().bucket(egenskaper.bucket()).key(nyckel).build());
        } catch (NoSuchKeyException | NoSuchBucketException e) {
            // Redan borta – inget att radera
        }
    }

    /** Tillfällig, signerad länk direkt till bilden i S3. */
    @Override
    public Optional<URI> visningsLank(String nyckel) {
        GetObjectPresignRequest request = GetObjectPresignRequest.builder()
                .signatureDuration(egenskaper.lankGiltighet())
                .getObjectRequest(r -> r.bucket(egenskaper.bucket()).key(nyckel))
                .build();
        try {
            return Optional.of(presigner.presignGetObject(request).url().toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Ogiltig länk från S3", e);
        }
    }

    /** Skapar bucketen första gången den behövs (så att appen startar även om S3 inte är igång än). */
    private synchronized void skapaBucketOmDenSaknas() {
        if (bucketKlar) {
            return;
        }
        try {
            s3.headBucket(HeadBucketRequest.builder().bucket(egenskaper.bucket()).build());
        } catch (S3Exception e) {
            if (e.statusCode() != 404) {
                throw e;
            }
            s3.createBucket(CreateBucketRequest.builder().bucket(egenskaper.bucket()).build());
        }
        bucketKlar = true;
    }
}
