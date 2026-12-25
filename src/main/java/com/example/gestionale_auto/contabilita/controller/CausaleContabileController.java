package com.example.gestionale_auto.contabilita.controller;

import com.example.gestionale_auto.contabilita.dto.CausaleContabileRequest;
import com.example.gestionale_auto.contabilita.dto.CausaleContabileResponse;
import com.example.gestionale_auto.contabilita.dto.PrimaNotaResponse;
import com.example.gestionale_auto.contabilita.dto.PropostaContabileRequest;
import com.example.gestionale_auto.contabilita.dto.PropostaContabileAutomaticaResponse;
import com.example.gestionale_auto.contabilita.service.CausaleContabileService;
import com.example.gestionale_auto.contabilita.service.PropostaContabileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/contabilita")
@RequiredArgsConstructor
public class CausaleContabileController {
    private final CausaleContabileService causali;
    private final PropostaContabileService proposte;

    @GetMapping("/causali")
    public List<CausaleContabileResponse> causali() {
        return causali.elenco();
    }

    @GetMapping("/causali/{id}")
    public CausaleContabileResponse dettaglioCausale(@PathVariable Long id) {
        return causali.dettaglio(id);
    }

    @PostMapping("/causali")
    @ResponseStatus(HttpStatus.CREATED)
    public CausaleContabileResponse creaCausale(@Valid @RequestBody CausaleContabileRequest request) {
        return causali.crea(request);
    }

    @PutMapping("/causali/{id}")
    public CausaleContabileResponse aggiornaCausale(
            @PathVariable Long id, @Valid @RequestBody CausaleContabileRequest request) {
        return causali.aggiorna(id, request);
    }

    @PostMapping("/documenti/{documentoId}/proposte-contabili")
    @ResponseStatus(HttpStatus.CREATED)
    public PrimaNotaResponse generaProposta(
            @PathVariable Long documentoId,
            @Valid @RequestBody PropostaContabileRequest request) {
        return proposte.generaBozza(documentoId, request.causaleId());
    }

    @PostMapping("/documenti/{documentoId}/proposte-contabili/automatica")
    @ResponseStatus(HttpStatus.CREATED)
    public PropostaContabileAutomaticaResponse generaPropostaAutomatica(@PathVariable Long documentoId) {
        return proposte.generaBozzaAutomatica(documentoId);
    }
}
