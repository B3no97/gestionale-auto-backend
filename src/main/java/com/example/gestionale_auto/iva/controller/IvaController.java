package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.service.GestioneIvaService;
import com.example.gestionale_auto.iva.service.RegistrazioneIvaService;
import com.example.gestionale_auto.iva.dto.MotivoIvaRequest;
import com.example.gestionale_auto.iva.dto.RegistrazioneIvaResponse;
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
    private final RegistrazioneIvaService registrazioneService;


    @PutMapping("/registrazioni/{id}")
    public RegistrazioneIvaResponse aggiornaRegistrazione(
            @PathVariable Long id,
            @Valid @RequestBody AggiornaRegistrazioneIvaRequest request) {
        return registrazioneService.aggiorna(id, request);
    }

    @PostMapping("/registrazioni/{id}/valida")
    public RegistrazioneIvaResponse validaRegistrazione(
            @PathVariable Long id,
            @Valid @RequestBody MotivoIvaRequest request) {
        return registrazioneService.valida(id, request.motivo());
    }

    @PostMapping("/registrazioni/{id}/riapri")
    public RegistrazioneIvaResponse riapriRegistrazione(
            @PathVariable Long id,
            @Valid @RequestBody MotivoIvaRequest request) {
        return registrazioneService.riapri(id, request.motivo());
    }

    @GetMapping("/registrazioni/{id}/eventi")
    public List<EventoRegistrazioneIvaResponse> eventiRegistrazione(@PathVariable Long id) {
        return registrazioneService.eventi(id);
    }

    @GetMapping("/registrazioni")
    public List<RegistrazioneIvaResponse> registrazioni() {
        return registrazioneService.elenco();
    }

    @GetMapping("/documenti/{documentoId}/registrazione")
    public RegistrazioneIvaResponse registrazioneDocumento(@PathVariable Long documentoId) {
        return registrazioneService.perDocumento(documentoId);
    }

    @PostMapping("/documenti/{documentoId}/registrazione/bozza")
    public RegistrazioneIvaResponse creaBozzaRegistrazione(@PathVariable Long documentoId) {
        return registrazioneService.creaBozzaDaDocumento(documentoId);
    }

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
