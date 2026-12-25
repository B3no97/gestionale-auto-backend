package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.service.GestioneIvaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/iva")
@RequiredArgsConstructor
public class IvaController {
    private final GestioneIvaService service;

    @GetMapping("/configurazione")
    public ConfigurazioneIvaResponse configurazione() {
        return service.configurazione();
    }

    @PutMapping("/configurazione")
    public ConfigurazioneIvaResponse salvaConfigurazione(@Valid @RequestBody ConfigurazioneIvaRequest request) {
        return service.salvaConfigurazione(request);
    }

    @GetMapping("/veicoli")
    public List<RegimeIvaVeicoloResponse> regimiVeicoli() {
        return service.regimiVeicoli();
    }

    @GetMapping("/veicoli/{autoId}/regime")
    public RegimeIvaVeicoloResponse regimeVeicolo(@PathVariable Long autoId) {
        return service.regimeVeicolo(autoId);
    }

    @PutMapping("/veicoli/{autoId}/regime")
    @ResponseStatus(HttpStatus.OK)
    public RegimeIvaVeicoloResponse salvaRegimeVeicolo(
            @PathVariable Long autoId,
            @Valid @RequestBody RegimeIvaVeicoloRequest request) {
        return service.salvaRegimeVeicolo(autoId, request);
    }
}
