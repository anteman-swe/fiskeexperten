package org.example.fiskeexperten;

import org.example.fiskeexperten.service.ArtforslagService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import java.nio.charset.StandardCharsets;
import java.util.List;


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.springframework.ai.chat.prompt.ChatOptions;

class ArtforslagTest {
    private MockMultipartFile bild() throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return new MockMultipartFile("bild", "fisk.png", "image/png", bytes.toByteArray());

    }

    @Test
    void validerarBildOchKonfiguration() throws Exception {
        var service = new ArtforslagService(
                new StaticListableBeanFactory().getBeanProvider(ChatClient.Builder.class)
        );
        assertThatThrownBy(() -> service.foresla(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.foresla(new MockMultipartFile("bild", "x.png", "image/png", "inte en bild".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> service.foresla(bild()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Bildanalysen är inte aktiverad.");

    }

    @Test
    void nekarGifEftersomGeminiInteStoderDet() throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "gif", bytes);
        var gif = new MockMultipartFile("bild", "fisk.gif", "image/gif", bytes.toByteArray());
        var service = new ArtforslagService(
                new StaticListableBeanFactory().getBeanProvider(ChatClient.Builder.class)
        );

        assertThatThrownBy(() -> service.foresla(gif))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Bilden måste vara JPEG eller PNG.");
    }

    @Test
    void skickarBildOchLaserSvar() throws Exception {
        var fiskbild = bild();
        var modell = mock(ChatModel.class);
        when(modell.getOptions()).thenReturn(ChatOptions.builder().build());
        when(modell.call(any(Prompt.class))).thenReturn(
                new ChatResponse(List.of(new Generation(new AssistantMessage(" Abborre "))))
        );

        var beanFactory = new StaticListableBeanFactory();
        beanFactory.addBean("chatClientBuilder", ChatClient.builder(modell));
        var service = new ArtforslagService(
                beanFactory.getBeanProvider(ChatClient.Builder.class)
        );

        assertThat(service.foresla(fiskbild)).isEqualTo("Abborre");

        var prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(modell).call(prompt.capture());
        assertThat(prompt.getValue().getUserMessage().getMedia()).hasSize(1);
    }
}
