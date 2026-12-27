package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.service.GestioneIvaService;
import com.example.gestionale_auto.iva.service.RegistrazioneIvaService;
import com.example.gestionale_auto.iva.service.OperazioniMargineIvaService;
import com.example.gestionale_auto.iva.service.RegistroIvaService;
import com.example.gestionale_auto.iva.service.MargineGlobaleService;
import com.example.gestionale_auto.iva.service.LiquidazioneMargineGlobaleService;
import com.example.gestionale_auto.iva.service.LiquidazionePeriodicaIvaService;
import com.example.gestionale_auto.iva.service.MovimentoF24Service;
import com.example.gestionale_auto.iva.service.TestDocumentCleanupService;
import com.example.gestionale_auto.iva.dto.MotivoIvaRequest;
import com.example.gestionale_auto.iva.dto.RegistrazioneIvaResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/iva")
@RequiredArgsConstructor
public class IvaController {
    private final GestioneIvaService service;
    private final RegistrazioneIvaService registrazioneService;
    private final OperazioniMargineIvaService operazioniMargineService;
    private final RegistroIvaService registroIvaService;
    private final MargineGlobaleService margineGlobaleService;
    private final LiquidazioneMargineGlobaleService liquidazioneMargineGlobaleService;
    private final LiquidazionePeriodicaIvaService liquidazionePeriodicaIvaService;
    private final MovimentoF24Service movimentoF24Service;
    private final TestDocumentCleanupService testDocumentCleanupService;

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

    @PostMapping("/registrazioni/{id}/annulla")
    @PreAuthorize("hasRole('USER')")
    public RegistrazioneIvaResponse annullaRegistrazione(
            @PathVariable Long id, @Valid @RequestBody MotivoIvaRequest request) {
        return registrazioneService.annulla(id, request.motivo());
    }

    @PostMapping("/registrazioni/{id}/storna")
    @PreAuthorize("hasRole('USER')")
    public RegistrazioneIvaResponse stornaRegistrazione(
            @PathVariable Long id, @Valid @RequestBody MotivoIvaRequest request) {
        return registrazioneService.storna(id, request.motivo());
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

    @GetMapping("/f24")
    public List<MovimentoF24Response> movimentiF24() {
        return movimentoF24Service.elenco();
    }

    @GetMapping("/f24/liquidazione/{liquidazioneId}")
    public List<MovimentoF24Response> movimentiF24Liquidazione(@PathVariable Long liquidazioneId) {
        return movimentoF24Service.perLiquidazione(liquidazioneId);
    }

    @PostMapping("/f24")
    @ResponseStatus(HttpStatus.CREATED)
    public MovimentoF24Response creaMovimentoF24(@Valid @RequestBody CreaMovimentoF24Request request) {
        return movimentoF24Service.crea(request);
    }

    @PostMapping("/f24/{id}/valida")
    public MovimentoF24Response validaMovimentoF24(@PathVariable Long id) {
        return movimentoF24Service.valida(id);
    }

    @PostMapping("/f24/{id}/annulla")
    public MovimentoF24Response annullaMovimentoF24(
            @PathVariable Long id, @Valid @RequestBody MotivoIvaRequest request) {
        return movimentoF24Service.annulla(id, request.motivo());
    }

    @PostMapping("/f24/{id}/annulla-test")
    public MovimentoF24Response annullaMovimentoF24Test(
            @PathVariable Long id, @Valid @RequestBody MotivoIvaRequest request) {
        return movimentoF24Service.annullaSoloTest(id, request.motivo());
    }

    @GetMapping("/liquidazioni-periodiche")
    public List<LiquidazionePeriodicaIvaSalvataResponse> liquidazioniPeriodiche() {
        return liquidazionePeriodicaIvaService.elenco();
    }

    @PostMapping("/liquidazioni-periodiche/bozza")
    @ResponseStatus(HttpStatus.CREATED)
    public LiquidazionePeriodicaIvaSalvataResponse creaBozzaLiquidazionePeriodica(
            @Valid @RequestBody CreaLiquidazionePeriodicaIvaRequest request) {
        return liquidazionePeriodicaIvaService.creaBozza(request);
    }

    @PostMapping("/liquidazioni-periodiche/{id}/conferma")
    public LiquidazionePeriodicaIvaSalvataResponse confermaLiquidazionePeriodica(@PathVariable Long id) {
        return liquidazionePeriodicaIvaService.conferma(id);
    }

    @PostMapping("/liquidazioni-periodiche/{id}/annulla")
    public LiquidazionePeriodicaIvaSalvataResponse annullaLiquidazionePeriodica(
            @PathVariable Long id, @Valid @RequestBody MotivoIvaRequest request) {
        return liquidazionePeriodicaIvaService.annulla(id, request.motivo());
    }

    @GetMapping("/registro")
    public RegistroIvaRiepilogoResponse registro(
            @RequestParam java.time.LocalDate dal,
            @RequestParam java.time.LocalDate al) {
        return registroIvaService.registro(dal, al);
    }

    @GetMapping("/margine/operazioni")
    public List<OperazioneMargineIvaResponse> operazioniMargine() {
        return operazioniMargineService.elenco();
    }

    @GetMapping("/margine/liquidazioni")
    public List<LiquidazioneMargineGlobaleSalvataResponse> liquidazioniMargineGlobale() {
        return liquidazioneMargineGlobaleService.elenco();
    }

    @PostMapping("/margine/liquidazioni/bozza")
    @ResponseStatus(HttpStatus.CREATED)
    public LiquidazioneMargineGlobaleSalvataResponse creaBozzaLiquidazioneMargine(
            @Valid @RequestBody CreaLiquidazioneMargineGlobaleRequest request) {
        return liquidazioneMargineGlobaleService.creaBozza(request);
    }

    @PostMapping("/margine/liquidazioni/{id}/conferma")
    public LiquidazioneMargineGlobaleSalvataResponse confermaLiquidazioneMargine(@PathVariable Long id) {
        return liquidazioneMargineGlobaleService.conferma(id);
    }

    @PostMapping("/margine/liquidazioni/{id}/annulla")
    public LiquidazioneMargineGlobaleSalvataResponse annullaLiquidazioneMargine(
            @PathVariable Long id, @Valid @RequestBody MotivoIvaRequest request) {
        return liquidazioneMargineGlobaleService.annulla(id, request.motivo());
    }

    @GetMapping("/margine/liquidazione")
    public LiquidazioneMargineGlobaleResponse liquidazioneMargineGlobale(
            @RequestParam java.time.LocalDate dal,
            @RequestParam java.time.LocalDate al) {
        return margineGlobaleService.calcola(dal, al);
    }

    @GetMapping("/veicoli/{autoId}/margine")
    public List<OperazioneMargineIvaResponse> operazioniMargineVeicolo(@PathVariable Long autoId) {
        return operazioniMargineService.perVeicolo(autoId);
    }

    @PostMapping("/margine/operazioni")
    @ResponseStatus(HttpStatus.CREATED)
    public OperazioneMargineIvaResponse creaOperazioneMargine(
            @Valid @RequestBody OperazioneMargineIvaRequest request) {
        return operazioniMargineService.crea(request);
    }

    @PostMapping("/margine/operazioni/{id}/valida")
    public OperazioneMargineIvaResponse validaOperazioneMargine(
            @PathVariable Long id, @Valid @RequestBody MotivoIvaRequest request) {
        return operazioniMargineService.valida(id, request.motivo());
    }

    @PostMapping("/margine/operazioni/{id}/storna")
    public OperazioneMargineIvaResponse stornaOperazioneMargine(
            @PathVariable Long id, @Valid @RequestBody MotivoIvaRequest request) {
        return operazioniMargineService.storna(id, request.motivo());
    }

    @GetMapping("/margine/operazioni/{id}/eventi")
    public List<EventoOperazioneMargineIvaResponse> eventiOperazioneMargine(@PathVariable Long id) {
        return operazioniMargineService.eventi(id);
    }

    @GetMapping("/registrazioni")
    public List<RegistrazioneIvaResponse> registrazioni() {
        return registrazioneService.elenco();
    }

    @GetMapping("/documenti/{documentoId}/registrazione")
    public RegistrazioneIvaResponse registrazioneDocumento(@PathVariable Long documentoId) {
        return registrazioneService.perDocumento(documentoId);
    }

    @PostMapping("/documenti/{documentoId}/archivia-test")
    @PreAuthorize("hasRole('USER')")
    public java.util.Map<String, Object> archiviaDocumentoTest(
            @PathVariable Long documentoId, @Valid @RequestBody MotivoIvaRequest request) {
        return testDocumentCleanupService.archiviaDocumentoTest(documentoId, request.motivo());
    }

    @GetMapping("/documenti/test/cleanup/anteprima")
    @PreAuthorize("hasRole('USER')")
    public java.util.Map<String, Object> anteprimaCleanupTest() {
        return testDocumentCleanupService.anteprimaCleanup();
    }

    @PostMapping("/documenti/test/cleanup")
    @PreAuthorize("hasRole('USER')")
    public java.util.Map<String, Object> cleanupBatchTest(@RequestBody java.util.Map<String, Object> request) {
        return testDocumentCleanupService.archiviaBatchTest(request);
    }

    @PostMapping("/documenti/{documentoId}/ripristina-test")
    @PreAuthorize("hasRole('USER')")
    public java.util.Map<String, Object> ripristinaDocumentoTest(
            @PathVariable Long documentoId, @Valid @RequestBody MotivoIvaRequest request) {
        return testDocumentCleanupService.ripristinaDocumentoTest(documentoId, request.motivo());
    }

    @PostMapping("/documenti/{documentoId}/registrazione/bozza")
    public RegistrazioneIvaResponse creaBozzaRegistrazione(@PathVariable Long documentoId) {
        return registrazioneService.creaBozzaDaDocumento(documentoId);
    }

    @PostMapping("/documenti/{documentoId}/registrazione/bozza-manuale")
    @ResponseStatus(HttpStatus.CREATED)
    public RegistrazioneIvaResponse creaBozzaRegistrazioneManuale(
            @PathVariable Long documentoId,
            @Valid @RequestBody CreaRegistrazioneIvaManualeRequest request) {
        return registrazioneService.creaBozzaManuale(documentoId, request);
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
