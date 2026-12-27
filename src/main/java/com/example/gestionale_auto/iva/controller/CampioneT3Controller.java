package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.service.CampioneT3Service;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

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
}
