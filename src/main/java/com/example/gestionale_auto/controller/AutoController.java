// ============================================
// 4. Controller - AutoController.java
// ============================================

package com.example.gestionale_auto.controller;


import com.example.gestionale_auto.model.Auto;
//import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.service.AutoService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/auto")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:4200")
public class AutoController {

    private final AutoService autoService;

    // CREATE
    @PostMapping
    public ResponseEntity<Auto> createAuto(@RequestBody Auto auto) {
        Auto createdAuto = autoService.createAuto(auto);
        return ResponseEntity.status(HttpStatus.CREATED).body(createdAuto);
    }

    // READ - Get all
    @GetMapping
    public ResponseEntity<List<Auto>> getAllAuto() {
        return ResponseEntity.ok(autoService.getAllAuto());
    }

    // READ - Get by ID
    @GetMapping("/{id}")
    public ResponseEntity<Auto> getAutoById(@PathVariable Long id) {
        return ResponseEntity.ok(autoService.getAutoById(id));
    }

    // READ - Get by targa
    @GetMapping("/targa/{targa}")
    public ResponseEntity<Auto> getAutoByTarga(@PathVariable String targa) {
        return ResponseEntity.ok(autoService.getAutoByTarga(targa));
    }

    // READ - Get by stato
    @GetMapping("/stato/{stato}")
    public ResponseEntity<List<Auto>> getAutoByStato(@PathVariable String stato) {
        return ResponseEntity.ok(autoService.getAutoByStato(stato));
    }

    // READ - Get by date range
    @GetMapping("/date-range")
    public ResponseEntity<List<Auto>> getAutoByDateRange(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        return ResponseEntity.ok(autoService.getAutoByDateRange(start, end));
    }

    // UPDATE
    @PutMapping("/{id}")
    public ResponseEntity<Auto> updateAuto(@PathVariable Long id, @RequestBody Auto auto) {
        Auto updatedAuto = autoService.updateAuto(id, auto);
        return ResponseEntity.ok(updatedAuto);
    }

    // DELETE
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteAuto(@PathVariable Long id) {
        autoService.deleteAuto(id);
        return ResponseEntity.noContent().build();
    }

    // UTILITY ENDPOINTS
    @GetMapping("/statistiche")
    public ResponseEntity<Map<String, Object>> getStatistiche() {
        return ResponseEntity.ok(Map.of(
                "disponibili", autoService.countByStato("Disponibile"),
                "vendute", autoService.countByStato("Venduta")
        ));
    }

    @GetMapping("/ferme")
    public ResponseEntity<List<Auto>> getAutoFerme() {
        return ResponseEntity.ok(autoService.getAutoFerme());
    }
}
