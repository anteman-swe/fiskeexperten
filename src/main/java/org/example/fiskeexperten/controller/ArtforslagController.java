package org.example.fiskeexperten.controller;

import org.example.fiskeexperten.service.ArtforslagService;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
public class ArtforslagController {
    private final ArtforslagService artforslagService;

    public ArtforslagController(ArtforslagService artforslagService) {
        this.artforslagService = artforslagService;
    }

    @PostMapping(value = "/api/artforslag", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, String> artforslag(@RequestParam(value = "bild", required = false) MultipartFile bild) {
        return Map.of("art", artforslagService.foresla(bild));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> ogiltigBild(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("fel", e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> saknadKonfiguration(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("fel", e.getMessage()));
    }

    @ExceptionHandler(ArtforslagService.ArtforslagException.class)
    public ResponseEntity<Map<String, String>> tjanstfel(ArtforslagService.ArtforslagException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("fel", e.getMessage()));
    }
}
