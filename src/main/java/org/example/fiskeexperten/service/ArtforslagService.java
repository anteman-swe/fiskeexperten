package org.example.fiskeexperten.service;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

@Service
public class ArtforslagService {
    private static final long MAX_BILD = 10 * 1024 * 1024;
    private final ObjectProvider<ChatClient.Builder> chatClientBuilder;

    public ArtforslagService(ObjectProvider<ChatClient.Builder> chatClientBuilder) {
        this.chatClientBuilder = chatClientBuilder;
    }


    public String foresla(MultipartFile bild) {
        if (bild == null || bild.isEmpty() || bild.getSize() > MAX_BILD) {
            throw new IllegalArgumentException("Välj en bild på högst 10 MB.");
        }
        byte[] data;
        String typ;
        try {
            data = bild.getBytes();
            try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
                Iterator<ImageReader> lasare = ImageIO.getImageReaders(in);
                if (!lasare.hasNext()) {
                    throw new IllegalArgumentException("Filen är inte en giltig bild (JPEG eller PNG).");
                }
                ImageReader reader = lasare.next();
                try {
                    String format = reader.getFormatName().toLowerCase();
                    typ = switch (format) {
                        case "jpeg", "jpg" -> "image/jpeg";
                        case "png" -> "image/png";
                        // Gemini tar inte emot GIF, så bara JPEG och PNG skickas vidare.
                        default -> throw new IllegalArgumentException("Bilden måste vara JPEG eller PNG.");
                    };
                    reader.setInput(in);
                    if ((long) reader.getWidth(0) * reader.getHeight(0) > 40_000_000) {
                        throw new IllegalArgumentException("Bilden har för hög upplösning.");
                    }
                    if (reader.read(0) == null) {
                        throw new IllegalArgumentException("Filen är inte en giltig bild.");
                    }
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Filen är inte en giltig bild.", e);
        }

        ChatClient.Builder builder = chatClientBuilder.getIfAvailable();
        if (builder == null) {
            throw new IllegalStateException("Bildanalysen är inte aktiverad.");
        }

        String art;
        try {
            art = builder.build()
                    .prompt()
                    .user(user -> user
                            .text("Föreslå fiskarten på bilden. Svara endast med artens svenska namn. "
                                    + "Om arten inte kan avgöras, svara Okänd.")
                            .media(MimeTypeUtils.parseMimeType(typ), new ByteArrayResource(data)))
                    .call()
                    .content();
        } catch (RuntimeException e) {
            throw new ArtforslagException("Kunde inte hämta artförslag från Gemini.", e);
        }

        if (art == null || art.isBlank()) {
            throw new ArtforslagException("Gemini returnerade inget artförslag.");
        }

        return art.trim();
    }
        public static class ArtforslagException extends RuntimeException {
            public ArtforslagException(String message) {
                super(message);
            }

            public ArtforslagException(String message, Throwable cause) {
                super(message, cause);
            }
        }
    }
