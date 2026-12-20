package com.example.gestionale_auto.controller;

import com.example.gestionale_auto.model.Movimento;
import com.example.gestionale_auto.service.MovimentoService;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/movimenti")
public class MovimentoController {

    @Autowired
    private MovimentoService movimentoService;

    @GetMapping
    public ResponseEntity<List<Movimento>> getAllMovimenti() {
        return ResponseEntity.ok(movimentoService.getAllMovimenti());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Movimento> getMovimentoById(@PathVariable Long id) {
        return movimentoService.getMovimentoById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/veicolo/{veicoloId}")
    public ResponseEntity<List<Movimento>> getMovimentiByVeicoloId(@PathVariable Long veicoloId) {
        return ResponseEntity.ok(movimentoService.getMovimentiByVeicoloId(veicoloId));
    }

    @PostMapping
    public ResponseEntity<Movimento> createMovimento(@Valid @RequestBody Movimento movimento) {
        // Un id inviato dal client sovrascriverebbe un movimento esistente invece di crearne uno nuovo
        movimento.setId(null);
        Movimento nuovo = movimentoService.saveMovimento(movimento);
        return ResponseEntity.status(HttpStatus.CREATED).body(nuovo);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Movimento> updateMovimento(
            @PathVariable Long id,
            @Valid @RequestBody Movimento movimento) {
        return movimentoService.getMovimentoById(id)
                .map(existing -> {
                    movimento.setId(id);
                    Movimento updated = movimentoService.saveMovimento(movimento);
                    return ResponseEntity.ok(updated);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteMovimento(@PathVariable Long id) {
        return movimentoService.getMovimentoById(id)
                .map(m -> {
                    movimentoService.deleteMovimento(id);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/veicolo/{veicoloId}/costi")
    public ResponseEntity<BigDecimal> getTotaleCostiByVeicolo(@PathVariable Long veicoloId) {
        return ResponseEntity.ok(movimentoService.getTotaleCostiByVeicoloId(veicoloId));
    }

    @GetMapping("/veicolo/{veicoloId}/ricavi")
    public ResponseEntity<BigDecimal> getTotaleRicaviByVeicolo(@PathVariable Long veicoloId) {
        return ResponseEntity.ok(movimentoService.getTotaleRicaviByVeicoloId(veicoloId));
    }
}
