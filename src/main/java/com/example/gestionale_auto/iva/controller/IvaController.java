package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.service.GestioneIvaService;
import com.example.gestionale_auto.iva.service.RegistrazioneIvaService;
import com.example.gestionale_auto.iva.service.OperazioniMargineIvaService;
import com.example.gestionale_auto.iva.service.RegistroIvaService;
import com.example.gestionale_auto.iva.service.CalcoloMargineIvaService;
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
    private final OperazioniMargineIvaService operazioniMargineService;
    private final RegistroIvaService registroIvaService;
    private final CalcoloMargineIvaService calcoloMargineIvaService;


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

    @GetMapping("/registro")
    public RegistroIvaRiepilogoResponse registro(
            @RequestParam java.time.LocalDate dal,
            @RequestParam java.time.LocalDate al) {
        return registroIvaService.registro(dal, al);
    }

    @GetMapping("/margine/calcoli")
    public List<CalcoloMargineIvaResponse> calcoliMargine() {
        return calcoloMargineIvaService.elenco();
    }

    @GetMapping("/margine/calcoli/{id}")
    public CalcoloMargineIvaResponse dettaglioCalcoloMargine(@PathVariable Long id) {
        return calcoloMargineIvaService.dettaglio(id);
    }

    @PostMapping("/margine/calcoli/bozza")
    @ResponseStatus(HttpStatus.CREATED)
    public CalcoloMargineIvaResponse creaBozzaCalcoloMargine(
            @Valid @RequestBody CalcoloMargineIvaRequest request) {
        return calcoloMargineIvaService.creaBozza(request);
    }

    @PostMapping("/margine/calcoli/{id}/conferma")
    public CalcoloMargineIvaResponse confermaCalcoloMargine(@PathVariable Long id) {
        return calcoloMargineIvaService.conferma(id);
    }

    @PostMapping("/margine/calcoli/{id}/storna")
    public CalcoloMargineIvaResponse stornaCalcoloMargine(
            @PathVariable Long id, @Valid @RequestBody MotivoIvaRequest request) {
        return calcoloMargineIvaService.storna(id, request.motivo());
    }

    @GetMapping("/margine/operazioni")
    public List<OperazioneMargineIvaResponse> operazioniMargine() {
        return operazioniMargineService.elenco();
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

    @GetMapping("/configurazione/storico")
    public List<ConfigurazioneIvaResponse> storicoConfigurazioni() {
        return service.storicoConfigurazioni();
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
