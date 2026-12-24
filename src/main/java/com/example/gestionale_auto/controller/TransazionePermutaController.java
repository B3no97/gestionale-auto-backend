package com.example.gestionale_auto.controller;

import com.example.gestionale_auto.dto.*;
import com.example.gestionale_auto.service.TransazionePermutaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Gli errori (404 per risorse inesistenti, 400 per dati non validi) sono gestiti da
 * GlobalExceptionHandler. Prima un handler locale su Exception.class trasformava in 500
 * anche gli errori di validazione e restituiva i messaggi interni delle eccezioni.
 */
@RestController
@RequestMapping("/api/permute")
@RequiredArgsConstructor
public class TransazionePermutaController {

    private final TransazionePermutaService permutaService;

    @GetMapping
    public ResponseEntity<List<TransazionePermutaCompletaResponse>> getAllTransazioni() {
        return ResponseEntity.ok(permutaService.getAllTransazioni());
    }

    @GetMapping("/{id}")
    public ResponseEntity<TransazionePermutaCompletaResponse> getTransazioneById(@PathVariable Long id) {
        return ResponseEntity.ok(permutaService.getTransazioneById(id));
    }

    @GetMapping("/auto-venduta/{autoId}")
    public ResponseEntity<TransazionePermutaCompletaResponse> getTransazioneByAutoVenduta(
            @PathVariable Long autoId) {
        return ResponseEntity.ok(permutaService.getTransazioneByAutoVenduta(autoId));
    }

    @GetMapping("/auto-ricevuta/{autoId}")
    public ResponseEntity<TransazionePermutaCompletaResponse> getTransazioneByAutoRicevuta(
            @PathVariable Long autoId) {
        return ResponseEntity.ok(permutaService.getTransazioneByAutoRicevuta(autoId));
    }

    @GetMapping("/check/{autoId}")
    public ResponseEntity<Map<String, Boolean>> checkAutoInPermuta(@PathVariable Long autoId) {
        return ResponseEntity.ok(Map.of("isInPermuta", permutaService.isAutoInPermuta(autoId)));
    }

    @PostMapping("/completa")
    public ResponseEntity<?> createPermutaCompleta(
            @Valid @RequestBody PermutaCompletaRequest request) {
        try {
            TransazionePermutaResponse created = permutaService.createPermutaCompleta(request);
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<?> createTransazione(@Valid @RequestBody TransazionePermutaRequest request) {
        try {
            TransazionePermutaResponse created = permutaService.createTransazione(request);
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        } catch (IllegalStateException e) {
            // Auto già coinvolta in un'altra permuta
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteTransazione(@PathVariable Long id) {
        permutaService.deleteTransazione(id);
        return ResponseEntity.ok(Map.of("message", "Transazione eliminata con successo"));
    }
}
