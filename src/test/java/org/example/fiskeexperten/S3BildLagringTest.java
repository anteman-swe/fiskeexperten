package org.example.fiskeexperten;

import org.example.fiskeexperten.config.S3Egenskaper;
import org.example.fiskeexperten.config.S3Konfig;
import org.example.fiskeexperten.service.BildLagring;
import org.example.fiskeexperten.service.S3BildLagring;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Testar S3BildLagring mot en riktig Floci i Docker (samma image som i compose.yaml).
 * Kräver att Docker körs. Startar ingen Spring-kontext, så testet går snabbt.
 */
class S3BildLagringTest {

    private static final byte[] BILD = {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3, 4};

    private static GenericContainer<?> floci;
    private static S3Client s3;
    private static S3Presigner presigner;
    private static BildLagring lagring;
    private static String endpoint;

    @BeforeAll
    static void startaFloci() {
        floci = new GenericContainer<>(DockerImageName.parse("floci/floci:latest"))
                .withExposedPorts(4566)
                .withEnv("FLOCI_SERVICES_S3_ENFORCE_AUTH", "true") // samma som i compose.yaml
                .waitingFor(Wait.forListeningPort());
        floci.start();

        S3Egenskaper egenskaper = new S3Egenskaper(
                "http://" + floci.getHost() + ":" + floci.getMappedPort(4566),
                "us-east-1", "test", "test", "test-bilder", Duration.ofMinutes(5), true);
        S3Konfig konfig = new S3Konfig();
        s3 = konfig.s3Client(egenskaper);
        presigner = konfig.s3Presigner(egenskaper);
        lagring = new S3BildLagring(s3, presigner, egenskaper);
        endpoint = egenskaper.endpoint();
    }

    @AfterAll
    static void stoppaFloci() {
        if (s3 != null) s3.close();
        if (presigner != null) presigner.close();
        if (floci != null) floci.stop();
    }

    @Test
    void bildenSparasOchKanHamtasIgen() throws Exception {
        String nyckel = lagring.spara(BILD, "image/png");

        assertThat(nyckel).startsWith("fangster/");
        BildLagring.Bild hamtad = lagring.hamta(nyckel).orElseThrow();
        assertThat(hamtad.data()).isEqualTo(BILD);
        assertThat(hamtad.contentType()).isEqualTo("image/png");
    }

    @Test
    void tvaBilderFarOlikaNycklar() throws Exception {
        assertThat(lagring.spara(BILD, "image/png")).isNotEqualTo(lagring.spara(BILD, "image/png"));
    }

    @Test
    void presigneradLankGerBildenUtanAttAppenBehovs() throws Exception {
        String nyckel = lagring.spara(BILD, "image/png");

        URI lank = lagring.visningsLank(nyckel).orElseThrow();
        assertThat(lank.getQuery()).contains("X-Amz-Signature");
        assertThat(lank.getQuery()).contains("X-Amz-Expires=300");

        HttpResponse<byte[]> svar = HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(lank).build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(svar.statusCode()).isEqualTo(200);
        assertThat(svar.body()).isEqualTo(BILD);
    }

    @Test
    void raderadBildFinnsInteKvar() throws Exception {
        String nyckel = lagring.spara(BILD, "image/png");

        lagring.radera(nyckel);

        assertThat(lagring.hamta(nyckel)).isEmpty();
    }

    @Test
    void bildenKanInteLasasUtanSignatur() throws Exception {
        String nyckel = lagring.spara(BILD, "image/png");

        // Samma adress som den presignerade länken, men utan signatur → ska nekas
        HttpResponse<String> svar = hamta(URI.create(endpoint + "/test-bilder/" + nyckel));
        assertThat(svar.statusCode()).isIn(401, 403); // nekad
    }

    @Test
    void bucketenKanInteListasUtanSignatur() throws Exception {
        lagring.spara(BILD, "image/png");

        HttpResponse<String> svar = hamta(URI.create(endpoint + "/test-bilder"));
        assertThat(svar.statusCode()).isIn(401, 403); // nekad
    }

    private static HttpResponse<String> hamta(URI uri) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void okandNyckelGerTomtSvar() {
        assertThat(lagring.hamta("fangster/finns-inte")).isEmpty();
    }
}
