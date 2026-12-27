package com.example.gestionale_auto.contabilita.controller;

import com.example.gestionale_auto.contabilita.dto.*;
import com.example.gestionale_auto.contabilita.service.ContabilitaService;
import com.example.gestionale_auto.contabilita.service.PeriodiContabiliService;
import com.example.gestionale_auto.contabilita.service.PartitarioContabileService;
import com.example.gestionale_auto.contabilita.service.ScadenziarioDocumentaleService;
import com.example.gestionale_auto.contabilita.model.TipoPartitarioConto;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/contabilita")
@RequiredArgsConstructor
public class ContabilitaController {
    private final ContabilitaService service;
    private final PeriodiContabiliService periodiService;
    private final PartitarioContabileService partitarioService;
    private final ScadenziarioDocumentaleService scadenziarioDocumentaleService;

    @GetMapping("/periodi")
    public List<PeriodoContabileResponse> periodi() {
        return periodiService.periodi();
    }

    @PostMapping("/periodi")
    @ResponseStatus(HttpStatus.CREATED)
    public PeriodoContabileResponse creaPeriodo(@Valid @RequestBody PeriodoContabileRequest request) {
        return periodiService.crea(request);
    }

    @PostMapping("/periodi/{id}/chiudi")
    public PeriodoContabileResponse chiudiPeriodo(
            @PathVariable Long id,
            @Valid @RequestBody MotivoContabilitaRequest request) {
        return periodiService.chiudi(id, request.motivo());
    }

    @PostMapping("/periodi/{id}/riapri")
    public PeriodoContabileResponse riapriPeriodo(
            @PathVariable Long id,
            @Valid @RequestBody MotivoContabilitaRequest request) {
        return periodiService.riapri(id, request.motivo());
    }

    @GetMapping("/periodi/{id}/eventi")
    public List<EventoPeriodoContabileResponse> eventiPeriodo(@PathVariable Long id) {
        return periodiService.eventi(id);
    }

    @GetMapping("/bilancio-verifica")
    public List<BilancioVerificaRigaResponse> bilancioVerifica(
            @RequestParam LocalDate dal, @RequestParam LocalDate al) {
        return periodiService.bilancioVerifica(dal, al);
    }

    @GetMapping("/bilancio-verifica/completo")
    public List<BilancioVerificaCompletoRigaResponse> bilancioVerificaCompleto(
            @RequestParam LocalDate dal, @RequestParam LocalDate al) {
        return periodiService.bilancioVerificaCompleto(dal, al);
    }

    @GetMapping("/mastri/{contoId}")
    public List<MastroContabileRigaResponse> mastro(
            @PathVariable Long contoId, @RequestParam LocalDate dal, @RequestParam LocalDate al) {
        return periodiService.mastro(contoId, dal, al);
    }

    @GetMapping("/partitari/{tipo}/{anagraficaId}")
    public List<PartitarioContabileRigaResponse> partitario(
            @PathVariable TipoPartitarioConto tipo,
            @PathVariable Long anagraficaId,
            @RequestParam LocalDate dal,
            @RequestParam LocalDate al) {
        return partitarioService.partitario(tipo, anagraficaId, dal, al);
    }

    @GetMapping("/scadenziario-documentale")
    public List<ScadenzaDocumentaleResponse> scadenziarioDocumentale() {
        return scadenziarioDocumentaleService.elenco();
    }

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

    @PostMapping("/prima-nota/{id}/annulla")
    public PrimaNotaResponse annullaBozza(
            @PathVariable Long id,
            @Valid @RequestBody AnnullaBozzaPrimaNotaRequest request) {
        return service.annullaBozza(id, request.motivo());
    }

    @PostMapping("/prima-nota/{id}/storna")
    public PrimaNotaResponse storna(
            @PathVariable Long id,
            @Valid @RequestBody StornoPrimaNotaRequest request) {
        return service.storna(id, request);
    }
}
