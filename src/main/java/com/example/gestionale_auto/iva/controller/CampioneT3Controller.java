package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.service.CampioneT3Service;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;
import java.util.List;
import org.springframework.security.core.context.SecurityContextHolder;

@RestController
@RequestMapping("/api/iva/campione-t3")
@RequiredArgsConstructor
public class CampioneT3Controller {
    private final CampioneT3Service service;

    @GetMapping("/documenti")
    public Map<String,Object> documenti(@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate dal,
            @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate al) {
        return service.seleziona(dal,al);
    }

    @GetMapping("/documenti/{id}")
    public Map<String,Object> dettaglio(@PathVariable Long id) { return service.dettaglio(id); }

    @GetMapping("/documenti/{id}/anteprima")
    public Map<String,Object> anteprima(@PathVariable Long id,
            @RequestParam(required=false) Long veicoloId,
            @RequestParam(required=false) String ruoloPratica,
            @RequestParam(defaultValue="false") boolean provenienzaVerificata,
            @RequestParam(defaultValue="false") boolean mancataDetrazioneDocumentata) {
        return service.anteprima(id,veicoloId,ruoloPratica,provenienzaVerificata,mancataDetrazioneDocumentata);
    }

    @PostMapping("/anteprima-aggregata")
    public Map<String,Object> anteprimaAggregata(@RequestBody Map<String,List<Long>> body) {
        return service.anteprimaAggregata(body.get("documentoIds"));
    }

    @PostMapping("/documenti/{id}/conferma-campione")
    public Map<String,Object> confermaCampione(@PathVariable Long id, @RequestBody Map<String,Object> body) {
        String reviewer=SecurityContextHolder.getContext().getAuthentication()==null?null:
            SecurityContextHolder.getContext().getAuthentication().getName();
        return service.conferma(id,body,reviewer);
    }

}
