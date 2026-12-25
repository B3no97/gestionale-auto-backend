package com.example.gestionale_auto.contabilita.controller;

import com.example.gestionale_auto.contabilita.dto.*;
import com.example.gestionale_auto.contabilita.service.ContabilitaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/contabilita")
@RequiredArgsConstructor
public class ContabilitaController {
    private final ContabilitaService service;

    @GetMapping("/conti")
    public List<ContoContabileResponse> conti() {
        return service.conti();
    }

    @PostMapping("/conti")
    @ResponseStatus(HttpStatus.CREATED)
    public ContoContabileResponse creaConto(@Valid @RequestBody ContoContabileRequest request) {
        return service.creaConto(request);
    }

    @PutMapping("/conti/{id}")
    public ContoContabileResponse aggiornaConto(
            @PathVariable Long id,
            @Valid @RequestBody ContoContabileRequest request) {
        return service.aggiornaConto(id, request);
    }

    @GetMapping("/prima-nota")
    public List<PrimaNotaResponse> primaNota() {
        return service.elencoPrimaNota();
    }

    @GetMapping("/prima-nota/{id}")
    public PrimaNotaResponse dettaglio(@PathVariable Long id) {
        return service.dettaglioPrimaNota(id);
    }

    @PostMapping("/prima-nota/bozze")
    @ResponseStatus(HttpStatus.CREATED)
    public PrimaNotaResponse creaBozza(@Valid @RequestBody PrimaNotaRequest request) {
        return service.creaBozza(request);
    }

    @PutMapping("/prima-nota/{id}")
    public PrimaNotaResponse aggiornaBozza(@PathVariable Long id, @Valid @RequestBody PrimaNotaRequest request) {
        return service.aggiornaBozza(id, request);
    }

    @PostMapping("/prima-nota/{id}/contabilizza")
    public PrimaNotaResponse contabilizza(@PathVariable Long id) {
        return service.contabilizza(id);
    }
}
