package com.example.gestionale_auto.amministrazione.controller;

import com.example.gestionale_auto.amministrazione.dto.VeicoloImportazioneView;
import com.example.gestionale_auto.amministrazione.service.VeicoloImportazioneService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/amministrazione/importazioni")
@PreAuthorize("hasRole('USER')")
public class VeicoloImportazioneController {
    private final VeicoloImportazioneService service;

    public VeicoloImportazioneController(VeicoloImportazioneService service) {
        this.service = service;
    }

    @GetMapping("/veicoli/ricerca")
    public List<VeicoloImportazioneView> ricerca(@RequestParam String targa,
            @RequestParam(required = false) Integer riga) {
        return service.cercaPerTarga(targa, riga);
    }

    @GetMapping("/{importazioneId}/veicolo-proposto")
    public VeicoloImportazioneView proposta(@PathVariable Long importazioneId) {
        return service.proposta(importazioneId);
    }

    @GetMapping("/{importazioneId}/veicoli/{veicoloId}/verifica")
    public VeicoloImportazioneView verifica(@PathVariable Long importazioneId,
            @PathVariable Long veicoloId, @RequestParam(required = false) Integer riga) {
        return service.validaSelezione(importazioneId, veicoloId, riga);
    }
}
