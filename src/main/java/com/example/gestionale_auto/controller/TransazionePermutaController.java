/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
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

@RestController
@RequestMapping("/api/permute")
@RequiredArgsConstructor
public class TransazionePermutaController {

    private final TransazionePermutaService permutaService;

    // ========================================
    // GET ALL TRANSAZIONI
    // ========================================
    
    @GetMapping
    public ResponseEntity<List<TransazionePermutaCompletaResponse>> getAllTransazioni() {
        List<TransazionePermutaCompletaResponse> transazioni = permutaService.getAllTransazioni();
        return ResponseEntity.ok(transazioni);
    }

    // ========================================
    // GET TRANSAZIONE BY ID
    // ========================================
    
    @GetMapping("/{id}")
    public ResponseEntity<TransazionePermutaCompletaResponse> getTransazioneById(
            @PathVariable Long id) {
        try {
            TransazionePermutaCompletaResponse transazione = permutaService.getTransazioneById(id);
            return ResponseEntity.ok(transazione);
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    // ========================================
    // GET TRANSAZIONE BY AUTO VENDUTA
    // ========================================
    
    @GetMapping("/auto-venduta/{autoId}")
    public ResponseEntity<TransazionePermutaCompletaResponse> getTransazioneByAutoVenduta(
            @PathVariable Long autoId) {
        try {
            TransazionePermutaCompletaResponse transazione = 
                permutaService.getTransazioneByAutoVenduta(autoId);
            return ResponseEntity.ok(transazione);
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    // ========================================
    // GET TRANSAZIONE BY AUTO RICEVUTA
    // ========================================
    
    @GetMapping("/auto-ricevuta/{autoId}")
    public ResponseEntity<TransazionePermutaCompletaResponse> getTransazioneByAutoRicevuta(
            @PathVariable Long autoId) {
        try {
            TransazionePermutaCompletaResponse transazione = 
                permutaService.getTransazioneByAutoRicevuta(autoId);
            return ResponseEntity.ok(transazione);
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    // ========================================
    // CHECK IF AUTO IN PERMUTA
    // ========================================
    
    @GetMapping("/check/{autoId}")
    public ResponseEntity<Map<String, Boolean>> checkAutoInPermuta(
            @PathVariable Long autoId) {
        boolean isInPermuta = permutaService.isAutoInPermuta(autoId);
        return ResponseEntity.ok(Map.of("isInPermuta", isInPermuta));
    }

    // ========================================
    // CREATE TRANSAZIONE
    // ========================================
    
    @PostMapping
    public ResponseEntity<?> createTransazione(
            @Valid @RequestBody TransazionePermutaRequest request) {
        try {
            TransazionePermutaResponse created = permutaService.createTransazione(request);
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest()
                .body(Map.of("error", e.getMessage()));
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "Errore durante la creazione della transazione"));
        }
    }

    // ========================================
    // DELETE TRANSAZIONE
    // ========================================
    
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteTransazione(@PathVariable Long id) {
        try {
            permutaService.deleteTransazione(id);
            return ResponseEntity.ok(Map.of(
                "message", "Transazione eliminata con successo"
            ));
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", e.getMessage()));
        }
    }

    // ========================================
    // EXCEPTION HANDLER (opzionale)
    // ========================================
    
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleException(Exception e) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(Map.of("error", e.getMessage()));
    }
}