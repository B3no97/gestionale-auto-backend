package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest;
import com.example.gestionale_auto.iva.dto.RevisioneIvaMassivaRequest;
import com.example.gestionale_auto.iva.dto.MotivoIvaRequest;
import com.example.gestionale_auto.iva.dto.PrevalidazioneMargineN5Request;
import com.example.gestionale_auto.iva.service.RevisioneIvaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.beans.factory.annotation.Value;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/iva/revisione")
@RequiredArgsConstructor
public class RevisioneIvaController {
    private final RevisioneIvaService service;
    private final com.example.gestionale_auto.iva.service.ConfermaIvaSingolaService confermaIvaSingola;
    @Value("${vecto.iva.conferma-massiva.enabled:false}")
    private boolean confermaMassivaAbilitata;

    @GetMapping("/documenti")
    public Map<String, Object> elenco(@RequestParam LocalDate dal, @RequestParam LocalDate al) {
        return service.elenco(dal, al);
    }

    @GetMapping("/documenti/{id}")
    public Map<String, Object> dettaglio(@PathVariable Long id) {
        return service.dettaglio(id);
    }

    @PutMapping("/documenti/{id}/conferma")
    public Map<String, Object> conferma(@PathVariable Long id, @Valid @RequestBody RevisioneIvaDocumentoRequest request) {
        return confermaIvaSingola.conferma(id, request);
    }

    @PostMapping("/documenti/{id}/riapri")
    public Map<String, Object> riapri(@PathVariable Long id, @Valid @RequestBody MotivoIvaRequest request) {
        return service.riapri(id, request.motivo());
    }

    @PostMapping("/documenti/{id}/storna")
    public Map<String, Object> storna(@PathVariable Long id, @Valid @RequestBody MotivoIvaRequest request) {
        return service.storna(id, request.motivo());
    }

    @PostMapping("/documenti/{documentoId}/prevalidazione-n5")
    public Map<String, Object> prevalidaN5(@PathVariable Long documentoId,
            @Valid @RequestBody PrevalidazioneMargineN5Request request) {
        return service.prevalidaN5(documentoId, request);
    }

    @PostMapping("/conferma-massiva/anteprima")
    public Map<String, Object> anteprimaConfermaMassiva(@Valid @RequestBody RevisioneIvaMassivaRequest request) {
        return service.anteprimaConfermaMassiva(request);
    }

    @PostMapping("/conferma-massiva")
    public Map<String, Object> confermaMassiva(@Valid @RequestBody RevisioneIvaMassivaRequest request) {
        if (!confermaMassivaAbilitata) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                "Conferma IVA massiva disabilitata: ogni fattura deve essere verificata e confermata singolarmente.");
        }
        return service.confermaMassiva(request);
    }

    @GetMapping("/rianalizza-snapshot/anteprima")
    public Map<String, Object> anteprimaRianalizzaSnapshot(@RequestParam LocalDate dal, @RequestParam LocalDate al) {
        return service.anteprimaRianalisiSnapshot(dal, al);
    }

    @PostMapping("/rianalizza-snapshot")
    public Map<String, Object> rianalizzaSnapshot(@RequestParam LocalDate dal, @RequestParam LocalDate al) {
        return service.rianalizzaSnapshot(dal, al);
    }

    @GetMapping("/anteprima-aggregata")
    public Map<String, Object> anteprimaAggregata(
            @RequestParam LocalDate dal, @RequestParam LocalDate al,
            @RequestParam(required = false) BigDecimal riportoNegativoIniziale,
            @RequestParam(required = false) BigDecimal creditoIvaPrecedente) {
        return service.anteprimaAggregata(dal, al, riportoNegativoIniziale, creditoIvaPrecedente);
    }
}
