package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.dto.RegolaClassificazioneIvaRequest;
import com.example.gestionale_auto.iva.service.RegoleClassificazioneIvaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController @RequestMapping("/api/iva/regole-classificazione") @RequiredArgsConstructor
public class RegoleClassificazioneIvaController {
    private final RegoleClassificazioneIvaService service;
    @GetMapping public Object elenco(){return service.elenco();}
    @PostMapping public Object crea(@Valid @RequestBody RegolaClassificazioneIvaRequest r){return service.crea(r);}
    @PutMapping("/{id}") public Object aggiorna(@PathVariable Long id,@Valid @RequestBody RegolaClassificazioneIvaRequest r){return service.aggiorna(id,r);}
    @PostMapping("/{id}/nuova-versione") public Object nuovaVersione(@PathVariable Long id,@Valid @RequestBody RegolaClassificazioneIvaRequest r){return service.nuovaVersione(id,r);}
    @GetMapping("/{id}/anteprima-impatto") public Map<String,Object> anteprima(@PathVariable Long id){return service.anteprima(id);}
    @PostMapping("/{id}/approva") public Object approva(@PathVariable Long id,@RequestBody Map<String,String> body){return service.approva(id,body.get("conferma"));}
    @PostMapping("/{id}/attiva") public Object attiva(@PathVariable Long id,@RequestBody Map<String,String> body){return service.attiva(id,body.get("fingerprint"));}
    @PostMapping("/{id}/disattiva") public Object disattiva(@PathVariable Long id){return service.disattiva(id);}
}
