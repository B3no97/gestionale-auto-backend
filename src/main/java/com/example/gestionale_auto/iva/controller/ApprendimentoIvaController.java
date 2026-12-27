package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.service.ApprendimentoSupervisionatoIva;
import com.example.gestionale_auto.iva.service.RegoleClassificazioneIvaService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/iva/apprendimento")
@RequiredArgsConstructor
public class ApprendimentoIvaController {
    private final ApprendimentoSupervisionatoIva apprendimento;
    private final RegoleClassificazioneIvaService regole;

    @GetMapping("/metriche") public Map<String,Object> metriche(){apprendimento.richiediUtenteAutorizzato(); return apprendimento.metriche();}
    @GetMapping("/candidati") public Object candidati(){apprendimento.richiediUtenteAutorizzato(); return apprendimento.candidati();}
    @PostMapping("/candidati/{patternKey}/promuovi")
    public Object promuovi(@PathVariable String patternKey,@RequestBody Map<String,String> body){
        var candidate=apprendimento.candidatoRegola(patternKey,body.get("versioneCandidata"),body.get("conferma"));
        return regole.creaCandidataSupervisionata(candidate.regola(),candidate.versione(),candidate.esempi(),candidate.coerenza());
    }
}
