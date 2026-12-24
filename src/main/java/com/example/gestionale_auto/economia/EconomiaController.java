package com.example.gestionale_auto.economia;

import com.example.gestionale_auto.economia.Modello.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/economia")
@RequiredArgsConstructor
public class EconomiaController {
    private final EconomiaService service;

    @GetMapping
    public Riepilogo riepilogo() {
        return service.riepilogo();
    }

    @PostMapping("/simulazione")
    public Simulazione simulazione(@RequestBody SimulazioneRequest request) {
        return service.simula(request);
    }

    @GetMapping("/permute/{id}")
    public Combinato permuta(@PathVariable Long id) {
        return service.permuta(id);
    }

    @PostMapping("/veicoli/{id}/vendita")
    public ResponseEntity<Void> vendita(@PathVariable Long id, @RequestBody VenditaRequest request) {
        service.vendi(id, request);
        return ResponseEntity.noContent().build();
    }
}
