package org.example.fiskeexperten;

import org.example.fiskeexperten.controller.ArtforslagController;
import org.example.fiskeexperten.service.ArtforslagService;
import org.example.fiskeexperten.security.SecurityConfig;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ArtforslagController.class)
@Import(SecurityConfig.class)
class ArtforslagControllerTest {
    @Autowired MockMvc mockMvc;
    @MockitoBean ArtforslagService service;

    @Test
    void kravPaInloggningOchCsrf() throws Exception {
        mockMvc.perform(multipart("/api/artforslag").with(csrf())).andExpect(status().is3xxRedirection());
        mockMvc.perform(multipart("/api/artforslag").with(user("fiskare"))).andExpect(status().isForbidden());
    }

    @Test
    void returnerarArtOchFel() throws Exception {
        var bild = new MockMultipartFile("bild", "fisk.png", "image/png", new byte[]{1});
        when(service.foresla(any())).thenReturn("Abborre");
        mockMvc.perform(multipart("/api/artforslag").file(bild).with(user("fiskare")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.art").value("Abborre"));
        when(service.foresla(any())).thenThrow(new IllegalArgumentException("Ogiltig bild"));
        mockMvc.perform(multipart("/api/artforslag").file(bild).with(user("fiskare")).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fel").value("Ogiltig bild"));
    }
}
