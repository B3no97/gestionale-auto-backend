package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.VectoBuildInfo;
import com.example.gestionale_auto.iva.service.CampioneT3Service;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;
import java.util.List;
import java.util.Objects;
import org.springframework.security.core.context.SecurityContextHolder;

@RestController
@RequestMapping("/api/iva/campione-t3")
@RequiredArgsConstructor
public class CampioneT3Controller {
    private final CampioneT3Service service;

    @GetMapping("/contratto")
    public Map<String,Object> contratto() {
        return Map.of("versioneEndpoint",VectoBuildInfo.VERSION,"versioneContratto",VectoBuildInfo.VERSION,"versioneGate",VectoBuildInfo.VERSION,
            "anteprimaAggregata","/api/iva/campione-t3/anteprima-aggregata",
            "periodoCanonico","PERIODO_FISCALE_CONDIVISO","esempioPeriodo","2026-T3",
            "solaLettura",true,"nessunaValidazioneFiscale",true,"nessunaLiquidazione",true);
    }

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
    public Map<String,Object> anteprimaAggregata(@RequestBody Map<String,Object> body) {
        Object rawIds=body.get("documentoIds");
        if(!(rawIds instanceof List<?> values))
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST,"documentoIds deve essere una lista di 8 ID.");
        List<Long> ids=new java.util.ArrayList<>();
        try { for(Object value:values) ids.add(value==null?null:Long.valueOf(value.toString())); }
        catch(Exception ex) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST,"Gli ID documento devono essere interi.");
        }
        LocalDate dal,al;
        try { dal=LocalDate.parse(Objects.toString(body.get("dal"),"")); al=LocalDate.parse(Objects.toString(body.get("al"),"")); }
        catch(Exception ex) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST,"Periodo dal/al obbligatorio in formato ISO.");
        }
        return service.anteprimaAggregata(ids,dal,al);
    }

    @PostMapping("/documenti/{id}/conferma-campione")
    public Map<String,Object> confermaCampione(@PathVariable Long id, @RequestBody Map<String,Object> body) {
        String reviewer=SecurityContextHolder.getContext().getAuthentication()==null?null:
            SecurityContextHolder.getContext().getAuthentication().getName();
        return service.conferma(id,body,reviewer);
    }

}
